package com.example.picturebackend.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.mapper.PictureMapper;
import com.example.picturebackend.model.entity.Picture;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.model.tdo.picture.PictureQueryRequest;
import com.example.picturebackend.model.tdo.picture.PictureReviewRequest;
import com.example.picturebackend.model.enums.PictureReviewStatusEnum;
import com.example.picturebackend.model.vo.PictureVO;
import com.example.picturebackend.model.vo.UserVO;
import com.example.picturebackend.service.PictureService;
import com.example.picturebackend.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Date;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * PictureService 的实现：条件构造、VO 转换与审核流程。
 */
@Service
public class PictureServiceImpl extends ServiceImpl<PictureMapper, Picture>
        implements PictureService {

    /** 允许排序的字段白名单，防止前端传入任意列名造成 SQL 注入。 */
    private static final List<String> ALLOWED_SORT_FIELDS = Arrays.asList(
            "createTime", "updateTime", "editTime", "name", "picSize");

    @Resource
    private UserService userService;

    @Override
    public QueryWrapper<Picture> getQueryWrapper(PictureQueryRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "查询参数不能为空");
        }
        QueryWrapper<Picture> queryWrapper = new QueryWrapper<>();
        // 关键字同时匹配名称和简介，需要整体加括号，否则 OR 会破坏其他 AND 条件
        String searchText = StrUtil.trim(request.getSearchText());
        if (StrUtil.isNotBlank(searchText)) {
            queryWrapper.and(wrapper -> wrapper.like("name", searchText)
                    .or().like("introduction", searchText));
        }
        queryWrapper.eq(StrUtil.isNotBlank(request.getCategory()), "category", request.getCategory());
        queryWrapper.like(StrUtil.isNotBlank(request.getName()), "name", request.getName());
        queryWrapper.like(StrUtil.isNotBlank(request.getIntroduction()), "introduction", request.getIntroduction());
        queryWrapper.ge(request.getMinWidth()!=null,"picWidth",request.getMinWidth());
        queryWrapper.ge(request.getMinHeight()!=null,"picHeight",request.getMinHeight());
        queryWrapper.le(request.getMaxWidth()!=null,"picWidth",request.getMaxWidth());
        queryWrapper.le(request.getMaxHeight()!=null,"picHeight",request.getMaxHeight());
        queryWrapper.ge(request.getMinSize()!=null,"picSize",request.getMinSize());
        queryWrapper.le(request.getMaxSize()!=null,"picSize",request.getMaxSize());
        queryWrapper.eq(StrUtil.isNotBlank(request.getPicFormat()),"picFormat",request.getPicFormat());
        queryWrapper.ge(request.getStartEditTime()!=null,"editTime",request.getStartEditTime());
        queryWrapper.le(request.getEndEditTime()!=null,"editTime",request.getEndEditTime());
        queryWrapper.like(StrUtil.isNotBlank(request.getTag()), "tags", request.getTag());
        queryWrapper.eq(request.getUserId() != null, "userId", request.getUserId());
        // 空间过滤：默认「只查指定空间，未指定则只查公共图库」；管理端可传 includeAllSpaces 跨空间查询
        if (!Boolean.TRUE.equals(request.getIncludeAllSpaces())) {
            if (request.getSpaceId() == null) queryWrapper.isNull("spaceId");
            else queryWrapper.eq("spaceId", request.getSpaceId());
        } else {
            queryWrapper.eq(request.getSpaceId() != null, "spaceId", request.getSpaceId());
        }
        queryWrapper.eq(request.getReviewStatus() != null, "reviewStatus", request.getReviewStatus());
        queryWrapper.like(StrUtil.isNotBlank(request.getReviewMessage()), "reviewMessage", request.getReviewMessage());
        queryWrapper.eq(request.getReviewerId()!=null, "reviewerId", request.getReviewerId());
        // 排序字段不在白名单内时回退到按创建时间倒序
        String sortField = request.getSortField();
        if (ALLOWED_SORT_FIELDS.contains(sortField)) {
            queryWrapper.orderBy(true, "ascend".equals(request.getSortOrder()), sortField);
        } else {
            queryWrapper.orderByDesc("createTime");
        }
        return queryWrapper;
    }

    @Override
    public PictureVO getPictureVO(Picture picture) {
        if (picture == null) {
            return null;
        }
        PictureVO pictureVO = PictureVO.objToVo(picture);
        if (picture.getUserId() != null) {
            User user = userService.getById(picture.getUserId());
            pictureVO.setUser(userService.getUserVO(user));
            // 返回给所有访问者的 VO 中不包含账号名，减少账号泄露面
            if(pictureVO.getUser()!=null)pictureVO.getUser().setUserAccount(null);
        }
        return pictureVO;
    }

    @Override
    public List<PictureVO> getPictureVOList(List<Picture> pictureList) {
        if (pictureList == null || pictureList.isEmpty()) {
            return Collections.emptyList();
        }
        // 一次查出所有上传者，避免每张图片单独查一次用户表（N+1）
        List<Long> userIds = pictureList.stream().map(Picture::getUserId).filter(id -> id != null).distinct().collect(Collectors.toList());
        Map<Long, UserVO> users = userService.listByIds(userIds).stream()
                .map(userService::getUserVO).collect(Collectors.toMap(UserVO::getId, Function.identity(), (left, right) -> left));
        return pictureList.stream().map(picture -> {
            PictureVO vo = PictureVO.objToVo(picture);
            vo.setUser(users.get(picture.getUserId()));
            if(vo.getUser()!=null)vo.getUser().setUserAccount(null);
            return vo;
        }).collect(Collectors.toList());
    }

    @Override
    public void fillReviewParams(Picture picture, User user) {
        // 空间内图片不经过公共审核；管理员操作一律直接通过
        if (userService.isAdmin(user) || picture.getSpaceId()!=null) {
            picture.setReviewStatus(PictureReviewStatusEnum.PASS.getValue());
            picture.setReviewerId(user.getId());
            picture.setReviewMessage(picture.getSpaceId()!=null?"空间内部图片":"管理员自动过审");
            picture.setReviewTime(new Date());
        } else {
            picture.setReviewStatus(PictureReviewStatusEnum.REVIEWING.getValue());
            picture.setReviewerId(null);
            picture.setReviewMessage(null);
            picture.setReviewTime(null);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void doPictureReview(PictureReviewRequest request, User user) {
        if (!userService.isAdmin(user)) throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        // 只允许「通过 / 拒绝」，不允许把状态改回待审核
        PictureReviewStatusEnum status = request == null ? null : PictureReviewStatusEnum.getEnumByValue(request.getReviewStatus());
        if (request == null || request.getId() == null || request.getId() <= 0 || status == null
                || status == PictureReviewStatusEnum.REVIEWING) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "审核参数不合法");
        }
        if (request.getReviewMessage() != null && request.getReviewMessage().length() > 512) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "审核说明不能超过 512 字");
        }
        Picture oldPicture = getById(request.getId());
        if (oldPicture == null) throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 状态未变化时直接拒绝，避免重复审核覆盖原审核人与时间
        if (status.getValue() == (oldPicture.getReviewStatus() == null ? 0 : oldPicture.getReviewStatus())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请勿重复审核");
        }
        oldPicture.setReviewStatus(status.getValue());
        oldPicture.setReviewMessage(request.getReviewMessage() == null ? "" : request.getReviewMessage().trim());
        oldPicture.setReviewerId(user.getId());
        oldPicture.setReviewTime(new Date());
        if (!updateById(oldPicture)) throw new BusinessException(ErrorCode.OPERATION_ERROR, "审核状态保存失败");
    }

}
