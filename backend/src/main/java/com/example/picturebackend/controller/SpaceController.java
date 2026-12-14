package com.example.picturebackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.picturebackend.common.*;
import com.example.picturebackend.domain.space.SpaceDomainService;
import com.example.picturebackend.exception.*;
import com.example.picturebackend.mapper.SpaceMapper;
import com.example.picturebackend.mapper.SpaceUserMapper;
import com.example.picturebackend.model.entity.*;
import com.example.picturebackend.model.vo.SpaceMemberVO;
import com.example.picturebackend.service.UserService;
import lombok.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import javax.servlet.http.HttpServletRequest;
import java.util.*;

/**
 * 空间接口：创建、查看、编辑、删除私有/团队空间，以及团队成员的增删与角色调整。
 *
 * <p>权限分三级（由 SpaceDomainService.check 判断）：read（成员可读）、edit（可上传和修改图片）、
 * admin（空间管理员，可改名、删空间、管理成员）。系统管理员拥有所有空间的全部权限。</p>
 */
@RestController
@RequestMapping("/space")
@RequiredArgsConstructor
public class SpaceController {
    private final SpaceDomainService spaces;
    private final SpaceMapper mapper;
    private final SpaceUserMapper memberMapper;
    private final UserService users;

    /**
     * 空间接口共用的请求体。id 与 spaceId 都可表示空间 id（兼容不同前端调用方式）；
     * userId / userAccount 用于定位成员，spaceRole 为 viewer / editor / admin。
     */
    @Data public static class SpaceRequest {
        private Long id; private Long spaceId; private String spaceName; private Integer spaceType; private Integer spaceLevel;
        private Long userId; private String userAccount; private String spaceRole;
    }

    /**
     * 创建空间，spaceType 0 为私有空间、1 为团队空间（默认私有）。
     * 每位用户每类空间只能创建一个；新空间为普通等级（100 MB / 100 张）。
     */
    @PostMapping("/add")
    public BaseResponse<Space> create(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body==null,ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(spaces.create(body.getSpaceName(), body.getSpaceType() == null ? 0 : body.getSpaceType(), users.getLoginUser(request)));
    }

    /** 当前用户可访问的空间列表（自己创建的和作为成员加入的）。 */
    @GetMapping("/mine")
    public BaseResponse<List<Space>> mine(HttpServletRequest request) {
        return ResultUtils.success(spaces.mine(users.getLoginUser(request)));
    }

    /**
     * 空间详情：返回 space 实体和当前用户在该空间中的角色 role，
     * 前端据此决定是否显示上传、编辑、成员管理等按钮。
     */
    @GetMapping("/get/vo")
    public BaseResponse<Map<String,Object>> get(@RequestParam Long id, HttpServletRequest request) {
        User user = users.getLoginUser(request); spaces.check(id, user, "read");
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("space", spaces.require(id)); result.put("role", spaces.role(id, user));
        return ResultUtils.success(result);
    }

    /** 管理端：按创建时间倒序列出最近 200 个空间，仅系统管理员。 */
    @GetMapping("/list")
    public BaseResponse<List<Space>> list(HttpServletRequest request) {
        ThrowUtils.throwIf(!spaces.isAdmin(users.getLoginUser(request)), ErrorCode.NO_AUTH_ERROR);
        return ResultUtils.success(mapper.selectList(new QueryWrapper<Space>().orderByDesc("createTime").last("LIMIT 200")));
    }

    /**
     * 编辑空间：空间管理员可改名；修改等级（同时重设容量上限）仅系统管理员可操作。
     * 等级 0/1/2 对应 100 MB / 1000 MB / 10000 MB 与 100 / 1000 / 10000 张；
     * 新上限小于已用量时拒绝修改。
     */
    @PostMapping("/edit")
    @Transactional(rollbackFor=Exception.class)
    public BaseResponse<Boolean> edit(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body==null||body.getId()==null,ErrorCode.PARAMS_ERROR);
        User user = users.getLoginUser(request); spaces.check(body.getId(), user, "admin");
        Space space = spaces.require(body.getId());
        if (body.getSpaceName() != null) {
            ThrowUtils.throwIf(body.getSpaceName().trim().isEmpty() || body.getSpaceName().length()>128, ErrorCode.PARAMS_ERROR);
            space.setSpaceName(body.getSpaceName().trim());
        }
        if (body.getSpaceLevel() != null) {
            ThrowUtils.throwIf(!spaces.isAdmin(user), ErrorCode.NO_AUTH_ERROR, "空间等级由管理员配置");
            int level=body.getSpaceLevel(); ThrowUtils.throwIf(level<0 || level>2, ErrorCode.PARAMS_ERROR);
            space.setSpaceLevel(level); space.setMaxSize((level==0?100L:level==1?1000L:10000L)*1024*1024);
            space.setMaxCount(level==0?100L:level==1?1000L:10000L);
            ThrowUtils.throwIf(space.getTotalSize()>space.getMaxSize() || space.getTotalCount()>space.getMaxCount(), ErrorCode.PARAMS_ERROR, "新配额小于已用容量");
        }
        return ResultUtils.success(mapper.updateById(space)==1);
    }

    /**
     * 删除空间：要求空间管理员，且空间内已没有图片；同时删除全部成员关系。
     */
    @PostMapping("/delete")
    @Transactional(rollbackFor=Exception.class)
    public BaseResponse<Boolean> delete(@RequestBody DeleteRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body==null||body.getId()==null,ErrorCode.PARAMS_ERROR);
        spaces.check(body.getId(), users.getLoginUser(request), "admin");
        ThrowUtils.throwIf(spaces.require(body.getId()).getTotalCount()!=0, ErrorCode.OPERATION_ERROR, "请先清空空间");
        ThrowUtils.throwIf(mapper.deleteById(body.getId()) != 1, ErrorCode.OPERATION_ERROR);
        memberMapper.delete(new QueryWrapper<SpaceUser>().eq("spaceId", body.getId()));
        return ResultUtils.success(true);
    }

    /**
     * 成员列表：权限校验在 SpaceDomainService.members 中完成，
     * 这里批量查询用户信息并拼装成 SpaceMemberVO（避免逐个查库）。
     */
    @GetMapping("/members")
    public BaseResponse<List<SpaceMemberVO>> members(@RequestParam Long id, HttpServletRequest request) {
        List<SpaceUser> members = spaces.members(id, users.getLoginUser(request));
        Set<Long> userIds = new HashSet<>();
        members.forEach(member -> userIds.add(member.getUserId()));
        Map<Long, User> byId = new HashMap<>();
        if (!userIds.isEmpty()) users.listByIds(userIds).forEach(user -> byId.put(user.getId(), user));
        List<SpaceMemberVO> result = new ArrayList<>();
        for (SpaceUser member : members) {
            User user = byId.get(member.getUserId());
            result.add(new SpaceMemberVO(member, user));
        }
        return ResultUtils.success(result);
    }

    /**
     * 添加成员或修改成员角色（仅空间管理员）。可按 userId 或 userAccount 指定用户，
     * 未指定角色时默认为 viewer。
     */
    @PostMapping("/member")
    public BaseResponse<Boolean> member(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || (body.getId() == null && body.getSpaceId() == null), ErrorCode.PARAMS_ERROR);
        Long spaceId = body.getId() == null ? body.getSpaceId() : body.getId();
        User loginUser = users.getLoginUser(request);
        spaces.check(spaceId, loginUser, "admin");
        User member = body.getUserId() != null ? users.getById(body.getUserId()) : null;
        if (member == null && StringUtils.hasText(body.getUserAccount())) {
            member = users.getOne(new QueryWrapper<User>().eq("userAccount", body.getUserAccount().trim()));
        }
        ThrowUtils.throwIf(member == null, ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        spaces.setMember(spaceId,member.getId(),body.getSpaceRole() == null ? "viewer" : body.getSpaceRole(),loginUser);
        return ResultUtils.success(true);
    }

    /**
     * 移除成员（仅空间管理员）。不能移除空间创建者；
     * 移除另一位管理员时，只有空间创建者或系统管理员有权操作。
     */
    @PostMapping("/member/delete")
    public BaseResponse<Boolean> removeMember(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body==null||(body.getId()==null&&body.getSpaceId()==null)||body.getUserId()==null,ErrorCode.PARAMS_ERROR);
        spaces.removeMember(body.getId()==null?body.getSpaceId():body.getId(),body.getUserId(),users.getLoginUser(request)); return ResultUtils.success(true);
    }

    /** 当前用户主动退出团队空间；空间创建者不能退出。 */
    @PostMapping("/member/leave")
    public BaseResponse<Boolean> leave(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getId() == null, ErrorCode.PARAMS_ERROR);
        spaces.leave(body.getId(), users.getLoginUser(request));
        return ResultUtils.success(true);
    }

    /** /members 的别名，参数名为 spaceId，兼容前端生成的接口。 */
    @GetMapping("/member/list")
    public BaseResponse<List<SpaceMemberVO>> memberList(@RequestParam Long spaceId, HttpServletRequest request) {
        return members(spaceId, request);
    }
}
