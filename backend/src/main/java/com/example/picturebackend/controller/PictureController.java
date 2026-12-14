package com.example.picturebackend.controller;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.picturebackend.common.BaseResponse;
import com.example.picturebackend.common.DeleteRequest;
import com.example.picturebackend.common.ResultUtils;
import com.example.picturebackend.constant.UserConstant;
import com.example.picturebackend.domain.space.SpaceDomainService;
import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.exception.ThrowUtils;
import com.example.picturebackend.manager.FileManager;
import com.example.picturebackend.model.entity.Picture;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.model.enums.PictureReviewStatusEnum;
import com.example.picturebackend.model.tdo.file.UploadPictureResult;
import com.example.picturebackend.model.tdo.picture.PictureQueryRequest;
import com.example.picturebackend.model.tdo.picture.PictureReviewRequest;
import com.example.picturebackend.model.tdo.picture.PictureUploadRequest;
import com.example.picturebackend.model.vo.PictureVO;
import com.example.picturebackend.model.vo.ExternalImageSearchResult;
import com.example.picturebackend.service.PictureService;
import com.example.picturebackend.service.PublicGalleryCache;
import com.example.picturebackend.service.UserService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 图片相关接口：上传/替换、列表（公共 / 我的 / 管理端 / 空间内）、详情、编辑、审核、
 * 删除、批量编辑、分享与撤销、旋转翻转、外部以图搜图。
 *
 * <p>权限模型：公共图片的属主或管理员可编辑；空间图片按成员角色（viewer/editor/admin）授权；
 * 管理端接口额外要求 admin 角色。返回给前端的统一是 PictureVO，不直接暴露实体。</p>
 */
@RestController
@RequestMapping("/picture")
public class PictureController {
    /** 分享码使用加密安全随机数，避免被枚举。 */
    private static final java.security.SecureRandom SHARE_RANDOM=new java.security.SecureRandom();

    /** 分页上限，防止一次请求拉取过多数据。 */
    private static final int MAX_PAGE_SIZE = 50;

    @Resource private PictureService pictureService;
    @Resource private UserService userService;
    @Resource private FileManager fileManager;
    @Resource private SpaceDomainService spaceService;
    /** 单张图片的读/写权限判断，包含分享码校验。 */
    @Resource private com.example.picturebackend.domain.space.PictureAccess access;
    /** 团队空间协作锁：同一时刻只允许一位成员编辑同一张图。 */
    @Resource private com.example.picturebackend.domain.space.CollaborationLocks locks;
    @Resource private PublicGalleryCache publicGalleryCache;
    @Resource private com.example.picturebackend.service.ExternalImageSearchService externalImageSearch;

    /**
     * 上传新图片，或带 id 时替换已有图片的文件。
     * 替换时不允许改变所属空间；成员对公共图片的修改会重新进入审核队列。
     */
    @PostMapping("/upload")
    @Transactional(rollbackFor = Exception.class)
    public BaseResponse<PictureVO> uploadPicture(
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) Long id,
            @RequestParam(required = false) Long spaceId,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String introduction,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String tags,
            HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        return uploadPictureForUser(file, id, spaceId, name, introduction, category, tags, loginUser);
    }

    /**
     * 上传的实际实现，独立出来便于旋转/翻转接口复用（那时文件已在内存中）。
     * 外层 upload 已开启事务，这里的额度调整与保存同事务提交。
     */
    @Transactional(rollbackFor = Exception.class)
    public BaseResponse<PictureVO> uploadPictureForUser(
            MultipartFile file, Long id, Long spaceId, String name,
            String introduction, String category, String tags, User loginUser) {
        ThrowUtils.throwIf(loginUser == null || loginUser.getId() == null, ErrorCode.NOT_LOGIN_ERROR);
        Picture oldPicture = null;
        // 替换已有图片：行锁防止并发替换导致额度统计错乱
        if (id != null) {
            oldPicture = pictureService.getOne(new QueryWrapper<Picture>().eq("id", id).last("FOR UPDATE"));
            ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
            checkPictureEditPermission(oldPicture, loginUser);
            ThrowUtils.throwIf(spaceId != null && !spaceId.equals(oldPicture.getSpaceId()),
                    ErrorCode.PARAMS_ERROR, "不能在替换图片时更改所属空间");
            spaceId = oldPicture.getSpaceId();
        }
        // 上传前先校验空间写权限；spaceId 为空表示公共图库
        spaceService.check(spaceId, loginUser, "edit");
        // 先按原始文件大小预留额度（替换时只算差值），上传成功后再按处理后的大小修正
        long oldSize = oldPicture == null || oldPicture.getPicSize() == null ? 0 : oldPicture.getPicSize();
        spaceService.adjustUsage(spaceId, oldPicture == null ? 1 : 0, file.getSize() - oldSize);
            // 上传并生成缩略图、内容哈希、感知哈希和主色
            UploadPictureResult uploadResult = fileManager.uploadPicture(file, "picture/" + loginUser.getId());
            long sizeDelta = uploadResult.getPicSize() - file.getSize();
            if (sizeDelta != 0) spaceService.adjustUsage(spaceId, 0, sizeDelta);

            Picture picture = oldPicture == null ? new Picture() : oldPicture;
            picture.setUrl(uploadResult.getUrl());
            picture.setName(StringUtils.hasText(name) ? name.trim() : uploadResult.getPicName());
            picture.setIntroduction(trimToNull(introduction));
            picture.setCategory(trimToNull(category));
            picture.setTags(normalizeTags(tags));
            picture.setPicSize(uploadResult.getPicSize());
            picture.setPicWidth(uploadResult.getPicWidth());
            picture.setPicHeight(uploadResult.getPicHeight());
            picture.setPicScale(uploadResult.getPicScale());
            picture.setPicFormat(uploadResult.getPicFormat());
            picture.setFileHash(uploadResult.getFileHash());
            picture.setPicColor(uploadResult.getPicColor());
            picture.setPerceptualHash(uploadResult.getPerceptualHash());
            picture.setSpaceId(spaceId);
            if (oldPicture == null) {
                picture.setUserId(loginUser.getId());
                picture.setViewCount(0L);
                picture.setDownloadCount(0L);
            } else {
                picture.setEditTime(new Date());
            }
            validateMetadata(picture);
            // 写入审核状态：普通用户上传/修改的公共图片为待审核，管理员直接通过
            pictureService.fillReviewParams(picture, loginUser);
            boolean saved = oldPicture == null ? pictureService.save(picture) : pictureService.updateById(picture);
            ThrowUtils.throwIf(!saved, ErrorCode.OPERATION_ERROR, "图片信息保存失败");
            // 公共图库有缓存，事务提交后再失效，避免回滚时误清缓存
            if (picture.getSpaceId() == null) publicGalleryCache.invalidateAfterCommit();
            return ResultUtils.success(pictureService.getPictureVO(picture));
    }

    /**
     * 公共图库分页：强制 spaceId 为空、只返回审核通过的图片，
     * 并走 Caffeine（可选 Redis）缓存；查询条件组合作为缓存键。
     */
    @PostMapping("/list/page/vo")
    public BaseResponse<Page<PictureVO>> listPictureVOByPage(@RequestBody PictureQueryRequest queryRequest) {
        ThrowUtils.throwIf(queryRequest == null, ErrorCode.PARAMS_ERROR, "查询参数不能为空");
        queryRequest.setSpaceId(null);
        queryRequest.setIncludeAllSpaces(false);
        queryRequest.setReviewStatus(PictureReviewStatusEnum.PASS.getValue());
        return ResultUtils.success(publicGalleryCache.get(queryRequest, () -> pageData(queryRequest)));
    }


    /**
     * 当前用户自己的图片分页，包含待审核和被拒绝的图片；
     * 指定 spaceId 时先校验该空间的读权限。
     */
    @PostMapping("/my/list/page/vo")
    public BaseResponse<Page<PictureVO>> listMyPictureVOByPage(@RequestBody PictureQueryRequest queryRequest,
                                                               HttpServletRequest request) {
        ThrowUtils.throwIf(queryRequest == null, ErrorCode.PARAMS_ERROR);
        User user = userService.getLoginUser(request);
        spaceService.check(queryRequest.getSpaceId(), user, "read");
        queryRequest.setUserId(user.getId());
        queryRequest.setIncludeAllSpaces(false);
        return listPage(queryRequest);
    }

    /**
     * 管理端审核列表：包含空间图片和所有审核状态，仅管理员可访问。
     */
    @PostMapping("/admin/list/page/vo")
    @com.example.picturebackend.annotation.AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Page<PictureVO>> listAllPictureVOByPage(@RequestBody PictureQueryRequest queryRequest) {
        ThrowUtils.throwIf(queryRequest == null, ErrorCode.PARAMS_ERROR);
        queryRequest.setIncludeAllSpaces(true);
        return listPage(queryRequest);
    }

    private BaseResponse<Page<PictureVO>> listPage(PictureQueryRequest queryRequest) {
        return ResultUtils.success(pageData(queryRequest));
    }

    /** 统一的查询执行入口：校正分页参数后，把实体分页转换为 VO 分页。 */
    private Page<PictureVO> pageData(PictureQueryRequest queryRequest) {
        int current = Math.max(1, queryRequest.getCurrent());
        int pageSize = Math.min(MAX_PAGE_SIZE, Math.max(1, queryRequest.getPageSize()));
        queryRequest.setCurrent(current);
        queryRequest.setPageSize(pageSize);
        QueryWrapper<Picture> queryWrapper = pictureService.getQueryWrapper(queryRequest);
        Page<Picture> picturePage = pictureService.page(new Page<>(current, pageSize), queryWrapper);
        Page<PictureVO> resultPage = new Page<>(current, pageSize, picturePage.getTotal());
        resultPage.setRecords(pictureService.getPictureVOList(picturePage.getRecords()));
        return resultPage;
    }

    /**
     * 图片详情：经图片访问权限校验（空间成员、属主、管理员或有效分享码 code），
     * 校验通过后累加浏览量。
     */
    @GetMapping("/get/vo")
    public BaseResponse<PictureVO> getPictureVOById(@RequestParam("id") long id, HttpServletRequest request,
                                                    @RequestParam(required=false) String code) {
        ThrowUtils.throwIf(id <= 0, ErrorCode.PARAMS_ERROR);
        Picture picture = pictureService.getById(id);
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR);
        access.read(picture, request, code);
        pictureService.update(new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Picture>()
                .eq("id", id).setSql("viewCount = viewCount + 1"));
        return ResultUtils.success(pictureService.getPictureVO(picture));
    }

    /**
     * 公共标签与分类（供筛选面板下拉使用）：只读取已审核的公共图片，
     * 最多扫描 5000 行，结果去重后按字典序返回。
     */
    @GetMapping("/tag_category")
    public BaseResponse<java.util.Map<String, java.util.List<String>>> listTagCategory() {
        java.util.List<Picture> pictures = pictureService.list(new QueryWrapper<Picture>()
                .select("category", "tags")
                .isNull("spaceId")
                .eq("reviewStatus", PictureReviewStatusEnum.PASS.getValue())
                .and(query -> query.isNotNull("category").or().isNotNull("tags"))
                .last("LIMIT 5000"));
        java.util.Set<String> categories = new java.util.TreeSet<>();
        java.util.Set<String> tags = new java.util.TreeSet<>();
        for (Picture picture : pictures) {
            if (StringUtils.hasText(picture.getCategory())) categories.add(picture.getCategory().trim());
            if (StringUtils.hasText(picture.getTags())) {
                // 历史上可能存有空串等非法 JSON，解析失败时跳过而不是让整个接口报错
                try { tags.addAll(JSONUtil.toList(picture.getTags(), String.class)); }
                catch (Exception ignored) { }
            }
        }
        java.util.Map<String, java.util.List<String>> result = new java.util.LinkedHashMap<>();
        result.put("categoryList", new java.util.ArrayList<>(categories));
        result.put("tagList", new java.util.ArrayList<>(tags));
        return ResultUtils.success(result);
    }

    /**
     * 编辑图片元信息（名称、简介、分类、标签）。只更新传入了的字段；
     * 修改后重新计算审核状态，公共图片会回到待审核。
     */
    @PostMapping("/edit")
    public BaseResponse<Boolean> editPicture(@RequestBody PictureUploadRequest editRequest,
                                             HttpServletRequest request) {
        ThrowUtils.throwIf(editRequest == null || editRequest.getId() == null || editRequest.getId() <= 0,
                ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        Picture picture = pictureService.getById(editRequest.getId());
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR);
        checkPictureEditPermission(picture, loginUser);
        if (editRequest.getName() != null) picture.setName(trimToNull(editRequest.getName()));
        if (editRequest.getIntroduction() != null) picture.setIntroduction(trimToNull(editRequest.getIntroduction()));
        if (editRequest.getCategory() != null) picture.setCategory(trimToNull(editRequest.getCategory()));
        if (editRequest.getTags() != null) picture.setTags(normalizeTags(editRequest.getTags()));
        picture.setEditTime(new Date());
        validateMetadata(picture);
        pictureService.fillReviewParams(picture, loginUser);
        boolean updated = pictureService.updateById(picture);
        if (updated && picture.getSpaceId() == null) publicGalleryCache.invalidateAfterCommit();
        return ResultUtils.success(updated);
    }

    /**
     * 审核图片（通过 / 拒绝并记录理由），仅管理员。业务逻辑在 PictureService 中，
     * 完成后失效公共图库缓存。
     */
    @PostMapping("/review")
    @com.example.picturebackend.annotation.AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Boolean> reviewPicture(@RequestBody PictureReviewRequest reviewRequest,
                                               HttpServletRequest request) {
        pictureService.doPictureReview(reviewRequest, userService.getLoginUser(request));
        publicGalleryCache.invalidateAfterCommit();
        return ResultUtils.success(true);
    }

    /**
     * 删除图片：逻辑删除记录，同时扣回所属空间的已用容量与数量。
     */
    @PostMapping("/delete")
    @Transactional(rollbackFor = Exception.class)
    public BaseResponse<Boolean> deletePicture(@RequestBody DeleteRequest deleteRequest,
                                               HttpServletRequest request) {
        ThrowUtils.throwIf(deleteRequest == null || deleteRequest.getId() == null || deleteRequest.getId() <= 0,
                ErrorCode.PARAMS_ERROR);
        User user = userService.getLoginUser(request);
        Picture picture = pictureService.getOne(new QueryWrapper<Picture>().eq("id",deleteRequest.getId()).last("FOR UPDATE"));
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR);
        checkPictureEditPermission(picture, user);
        // 扣回空间额度：数量 -1，大小减去原文件大小
        spaceService.adjustUsage(picture.getSpaceId(), -1, -(picture.getPicSize() == null ? 0 : picture.getPicSize()));
        ThrowUtils.throwIf(!pictureService.removeById(picture.getId()), ErrorCode.OPERATION_ERROR);
        if (picture.getSpaceId() == null) publicGalleryCache.invalidateAfterCommit();
        return ResultUtils.success(true);
    }

    /**
     * 批量修改分类、标签或按「{序号}」规则重命名，单次最多 100 张；
     * 每张都单独校验编辑权限，任何一张失败都会整体回滚。
     */
    @PostMapping("/batch/edit")
    @Transactional(rollbackFor = Exception.class)
    public BaseResponse<Integer> batchEdit(@RequestBody PictureBatchEditRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getIds() == null || body.getIds().isEmpty()
                || body.getIds().size() > 100, ErrorCode.PARAMS_ERROR, "一次最多编辑 100 张图片");
        User user = userService.getLoginUser(request);
        int count = 0;
        boolean publicChanged = false;
        for (Long id : body.getIds()) {
            Picture picture = pictureService.getById(id);
            ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR);
            checkPictureEditPermission(picture, user);
            if (body.getCategory() != null) picture.setCategory(trimToNull(body.getCategory()));
            if (body.getTags() != null) picture.setTags(normalizeTags(body.getTags()));
            // 名称规则里的 {序号} 按本批次内序号依次替换
            if (StringUtils.hasText(body.getNameRule())) {
                picture.setName(body.getNameRule().trim().replace("{序号}", String.valueOf(count + 1)));
            }
            validateMetadata(picture);
            pictureService.fillReviewParams(picture, user);
            ThrowUtils.throwIf(!pictureService.updateById(picture), ErrorCode.OPERATION_ERROR);
            publicChanged |= picture.getSpaceId() == null;
            count++;
        }
        if (publicChanged) publicGalleryCache.invalidateAfterCommit();
        return ResultUtils.success(count);
    }


    /**
     * 生成 7 天有效的分享码，返回给前端拼成 /share/{code} 链接。
     * 公共图片必须审核通过才能分享，避免把待审核内容外泄。
     */
    @PostMapping("/share")
    public BaseResponse<String> createShare(@RequestBody DeleteRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getId() == null, ErrorCode.PARAMS_ERROR);
        User user = userService.getLoginUser(request);
        Picture picture = pictureService.getById(body.getId());
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR);
        checkPictureEditPermission(picture, user);
        ThrowUtils.throwIf(picture.getSpaceId()==null && !Integer.valueOf(1).equals(picture.getReviewStatus()),
                ErrorCode.OPERATION_ERROR, "公共图片审核通过后才可分享");
        picture.setShareCode(newShareToken());
        picture.setShareExpireTime(new Date(System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000));
        pictureService.update(new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Picture>()
                .eq("id",picture.getId()).set("shareCode",picture.getShareCode()).set("shareExpireTime",picture.getShareExpireTime()));
        return ResultUtils.success(picture.getShareCode());
    }

    /**
     * 通过分享码读取图片（分享页使用）：校验码存在且未过期，然后累加浏览量。
     */
    @GetMapping("/share/get")
    public BaseResponse<PictureVO> getSharedPicture(@RequestParam String code) {
        Picture picture = pictureService.getOne(new QueryWrapper<Picture>().eq("shareCode", code));
        ThrowUtils.throwIf(picture == null || picture.getShareExpireTime() == null
                || !access.shared(picture,code), ErrorCode.NOT_FOUND_ERROR, "分享链接已失效");
        pictureService.update(new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Picture>().eq("id",picture.getId()).setSql("viewCount=viewCount+1"));
        return ResultUtils.success(pictureService.getPictureVO(picture));
    }

    // ---- 供媒体接口（MediaController）复用的辅助方法：鉴权、转 VO、下载计数、按存储路径反查 ----
    private void ensureReadable(Picture picture, HttpServletRequest request) {
        access.read(picture,request,null);
    }
    public void assertCanRead(Picture picture,HttpServletRequest request,String shareCode){access.read(picture,request,shareCode);}
    public PictureVO toPictureVO(Picture picture){return pictureService.getPictureVO(picture);}
    public void incrementDownload(Long id){pictureService.update(new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Picture>().eq("id",id).setSql("downloadCount=downloadCount+1"));}
    public Picture findByStorageKey(String key){return pictureService.getOne(new QueryWrapper<Picture>().eq("url","/api/media/"+key).last("LIMIT 1"));}

    /**
     * 外部以图搜图：只有已审核的公共图片才允许发送给第三方服务，私有/空间图片一律拒绝。
     */
    @PostMapping("/search/external")
    public BaseResponse<List<ExternalImageSearchResult>> searchExternal(
            @RequestBody com.example.picturebackend.model.tdo.picture.PictureSimilarSearchRequest body,
            HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getPictureId() == null,
                ErrorCode.PARAMS_ERROR, "图片不能为空");
        Picture picture = pictureService.getById(body.getPictureId());
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR);
        access.read(picture, request, null);
        ThrowUtils.throwIf(picture.getSpaceId() != null
                        || !Integer.valueOf(PictureReviewStatusEnum.PASS.getValue()).equals(picture.getReviewStatus()),
                ErrorCode.NO_AUTH_ERROR, "外部以图搜图仅支持已审核公开图片");
        return ResultUtils.success(externalImageSearch.search(picture.getUrl()));
    }

    /**
     * 旋转 / 水平翻转：读原文件、在内存中变换，然后作为新文件重新上传替换，
     * 因此同样会重新进入审核并更新空间额度。
     */
    @PostMapping("/transform")
    @Transactional(rollbackFor=Exception.class)
    public BaseResponse<PictureVO> transform(@RequestBody TransformRequest body,HttpServletRequest request)throws java.io.IOException{
        ThrowUtils.throwIf(body==null||body.getId()==null,ErrorCode.PARAMS_ERROR);
        User user=userService.getLoginUser(request);Picture p=pictureService.getOne(new QueryWrapper<Picture>().eq("id",body.getId()).last("FOR UPDATE"));
        checkPictureEditPermission(p,user);
        // URL 形如 /api/media/{key}，取最后一段作为存储键，交给 FileManager 读字节
        String key=p.getUrl().substring(p.getUrl().lastIndexOf('/')+1);byte[] original=fileManager.read(key);
        byte[] modified=fileManager.transform(original,body.getRotation()==null?90:body.getRotation(),Boolean.TRUE.equals(body.getFlip()),p.getPicFormat());
        return uploadPicture(new com.example.picturebackend.manager.ByteArrayMultipartFile(modified,p.getName()+"."+p.getPicFormat()),p.getId(),p.getSpaceId(),p.getName(),p.getIntroduction(),p.getCategory(),p.getTags(),request);
    }

    // 旋转/翻转请求体：rotation 为角度（默认 90），flip 表示水平翻转
    @lombok.Data public static class TransformRequest{private Long id;private Integer rotation;private Boolean flip;}

    /**
     * 编辑权限：先确认当前用户持有该图片的协作锁，再按空间角色或公共图片属主/管理员判断。
     */
    private void checkPictureEditPermission(Picture picture, User user) {
        locks.check(picture.getId(),user.getId());
        if (picture.getSpaceId() != null) {
            spaceService.check(picture.getSpaceId(), user, "edit");
            return;
        }
        if (!user.getId().equals(picture.getUserId()) && !userService.isAdmin(user)) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
    }

    /** 把前端传来的 JSON 标签数组规范化：去空白、去重、最多 10 个。 */
    private String normalizeTags(String tags) {
        if (!StringUtils.hasText(tags)) return "[]";
        try {
            List<String> normalized = JSONUtil.toList(tags, String.class).stream()
                    .filter(StringUtils::hasText).map(String::trim).distinct().limit(10).collect(Collectors.toList());
            return JSONUtil.toJsonStr(normalized);
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "标签必须是 JSON 字符串数组");
        }
    }

    /** 同上，但输入已是列表：额外限制单个标签不超过 32 字。 */
    private String normalizeTags(List<String> tags){
        ThrowUtils.throwIf(tags.size()>10,ErrorCode.PARAMS_ERROR,"最多添加 10 个标签");
        List<String> values=tags.stream().filter(StringUtils::hasText).map(String::trim).distinct().collect(Collectors.toList());
        ThrowUtils.throwIf(values.stream().anyMatch(tag->tag.length()>32),ErrorCode.PARAMS_ERROR,"单个标签不能超过 32 字");
        return JSONUtil.toJsonStr(values);
    }

    /** 空串转 null，避免库里出现长度为 0 的字段。 */
    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
    /** 生成 64 位十六进制的随机分享码（32 字节 SecureRandom）。 */
    private String newShareToken(){byte[] bytes=new byte[32];SHARE_RANDOM.nextBytes(bytes);StringBuilder out=new StringBuilder(64);for(byte b:bytes)out.append(String.format("%02x",b&255));return out.toString();}

    /** 校验名称/简介/分类/标签的长度上限，与数据库列宽一致。 */
    private void validateMetadata(Picture p) {
        ThrowUtils.throwIf(!StringUtils.hasText(p.getName()) || p.getName().length()>128
            || (p.getIntroduction()!=null && p.getIntroduction().length()>800)
            || (p.getCategory()!=null && p.getCategory().length()>64)
            || (p.getTags()!=null && p.getTags().length()>1024),ErrorCode.PARAMS_ERROR,"图片名称或说明、标签过长");
    }

    /**
     * 空间内图片分页：先校验空间读权限；空间内的图片不按审核状态过滤。
     */
    @PostMapping("/space/list/page/vo")
    public BaseResponse<Page<PictureVO>> spacePictures(@RequestBody PictureQueryRequest body,HttpServletRequest request){
        ThrowUtils.throwIf(body==null,ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(body.getSpaceId()==null,ErrorCode.PARAMS_ERROR);
        spaceService.check(body.getSpaceId(),userService.getLoginUser(request),"read");
        body.setIncludeAllSpaces(false);body.setReviewStatus(null);return listPage(body);
    }

    /**
     * 撤销分享链接：清空 shareCode 与过期时间，旧链接立即失效。
     */
    @PostMapping("/share/revoke")
    public BaseResponse<Boolean> revoke(@RequestBody DeleteRequest body,HttpServletRequest request){
        ThrowUtils.throwIf(body==null||body.getId()==null,ErrorCode.PARAMS_ERROR);
        Picture p=pictureService.getById(body.getId());access.edit(p,userService.getLoginUser(request));
        return ResultUtils.success(pictureService.update(new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Picture>()
            .eq("id",p.getId()).set("shareCode",null).set("shareExpireTime",null)));
    }

    // 批量编辑请求体：ids 必填，其余字段为要修改的内容
    @lombok.Data
    public static class PictureBatchEditRequest {
        private List<Long> ids;
        private String category;
        private List<String> tags;
        private String nameRule;
    }
}
