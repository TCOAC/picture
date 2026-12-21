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

@RestController
@RequestMapping("/space")
@RequiredArgsConstructor
public class SpaceController {
    private final SpaceDomainService spaces;
    private final SpaceMapper mapper;
    private final SpaceUserMapper memberMapper;
    private final UserService users;

    @Data public static class SpaceRequest {
        private Long maxSize; private Long maxCount;
        private Long id; private Long spaceId; private String spaceName; private Integer spaceType; private Integer spaceLevel;
        private Long userId; private String userAccount; private String spaceRole;
    }

    @GetMapping("/list/level")
    public BaseResponse<List<Map<String,Object>>> levels() {
        List<Map<String,Object>> result = new ArrayList<>();
        String[] labels = {"普通版", "专业版", "旗舰版"};
        for (int i = 0; i < labels.length; i++) {
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("value", i);
            row.put("text", labels[i]);
            row.put("maxCount", quota(i));
            row.put("maxSize", quota(i) * 1024 * 1024);
            result.add(row);
        }
        return ResultUtils.success(result);
    }

    private static long quota(int level) {
        ThrowUtils.throwIf(level < 0 || level > 2, ErrorCode.PARAMS_ERROR);
        return level == 0 ? 100L : level == 1 ? 1000L : 10000L;
    }

    @PostMapping("/add")
    @Transactional(rollbackFor = Exception.class)
    public BaseResponse<Space> create(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body==null,ErrorCode.PARAMS_ERROR);
        User user = users.getLoginUser(request);
        int level = body.getSpaceLevel() == null ? 0 : body.getSpaceLevel();
        long limit = quota(level);
        ThrowUtils.throwIf(level != 0 && !spaces.isAdmin(user), ErrorCode.NO_AUTH_ERROR);
        Space created = spaces.create(body.getSpaceName(), body.getSpaceType() == null ? 0 : body.getSpaceType(), user);
        if (level != 0) {
            created.setSpaceLevel(level);
            created.setMaxCount(limit);
            created.setMaxSize(limit * 1024 * 1024);
            ThrowUtils.throwIf(mapper.updateById(created) != 1, ErrorCode.OPERATION_ERROR);
        }
        return ResultUtils.success(created);
    }

    @GetMapping("/mine")
    public BaseResponse<List<Space>> mine(HttpServletRequest request) {
        return ResultUtils.success(spaces.mine(users.getLoginUser(request)));
    }

    @GetMapping("/get")
    public BaseResponse<Space> getForAdmin(@RequestParam Long id, HttpServletRequest request) {
        ThrowUtils.throwIf(!spaces.isAdmin(users.getLoginUser(request)), ErrorCode.NO_AUTH_ERROR);
        return ResultUtils.success(spaces.require(id));
    }

    @PostMapping("/update")
    @Transactional(rollbackFor = Exception.class)
    public BaseResponse<Boolean> update(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(!spaces.isAdmin(users.getLoginUser(request)), ErrorCode.NO_AUTH_ERROR);
        return edit(body, request);
    }

    @GetMapping("/get/vo")
    public BaseResponse<Map<String,Object>> get(@RequestParam Long id, HttpServletRequest request) {
        User user = users.getLoginUser(request); spaces.check(id, user, "read");
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("space", spaces.require(id)); result.put("role", spaces.role(id, user));
        return ResultUtils.success(result);
    }

    @GetMapping("/list")
    public BaseResponse<List<Space>> list(HttpServletRequest request) {
        ThrowUtils.throwIf(!spaces.isAdmin(users.getLoginUser(request)), ErrorCode.NO_AUTH_ERROR);
        return ResultUtils.success(mapper.selectList(new QueryWrapper<Space>().orderByDesc("createTime").last("LIMIT 200")));
    }

    @Data public static class SpaceQuery extends SpaceRequest {
        private int current = 1;
        private int pageSize = 20;
    }

    @PostMapping({"/list/page", "/list/page/vo"})
    public BaseResponse<com.baomidou.mybatisplus.extension.plugins.pagination.Page<Space>> page(
            @RequestBody SpaceQuery body, HttpServletRequest request) {
        ThrowUtils.throwIf(!spaces.isAdmin(users.getLoginUser(request)), ErrorCode.NO_AUTH_ERROR);
        ThrowUtils.throwIf(body.getCurrent() < 1 || body.getPageSize() < 1 || body.getPageSize() > 100, ErrorCode.PARAMS_ERROR);
        QueryWrapper<Space> query = new QueryWrapper<Space>()
                .eq(body.getId() != null, "id", body.getId())
                .eq(body.getUserId() != null, "userId", body.getUserId())
                .eq(body.getSpaceType() != null, "spaceType", body.getSpaceType())
                .eq(body.getSpaceLevel() != null, "spaceLevel", body.getSpaceLevel())
                .like(StringUtils.hasText(body.getSpaceName()), "spaceName", body.getSpaceName())
                .orderByDesc("createTime", "id");
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<Space> page =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(body.getCurrent(), body.getPageSize());
        mapper.selectPage(page, query);
        return ResultUtils.success(page);
    }

    @PostMapping("/edit")
    @Transactional(rollbackFor=Exception.class)
    public BaseResponse<Boolean> edit(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body==null||body.getId()==null,ErrorCode.PARAMS_ERROR);
        User user = users.getLoginUser(request); spaces.check(body.getId(), user, "admin");
        Space space = mapper.selectOne(new QueryWrapper<Space>().eq("id", body.getId()).last("FOR UPDATE"));
        ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR);
        if (body.getSpaceName() != null) {
            ThrowUtils.throwIf(body.getSpaceName().trim().isEmpty() || body.getSpaceName().length()>128, ErrorCode.PARAMS_ERROR);
            space.setSpaceName(body.getSpaceName().trim());
        }
        if (body.getSpaceLevel() != null) {
            ThrowUtils.throwIf(!spaces.isAdmin(user), ErrorCode.NO_AUTH_ERROR, "空间等级由管理员配置");
            int level=body.getSpaceLevel(); ThrowUtils.throwIf(level<0 || level>2, ErrorCode.PARAMS_ERROR);
            space.setSpaceLevel(level); space.setMaxSize(quota(level)*1024*1024);
            space.setMaxCount(quota(level));
        }
        if (body.getMaxSize() != null || body.getMaxCount() != null) {
            ThrowUtils.throwIf(!spaces.isAdmin(user), ErrorCode.NO_AUTH_ERROR, "配额由管理员配置");
            if (body.getMaxSize() != null) space.setMaxSize(body.getMaxSize());
            if (body.getMaxCount() != null) space.setMaxCount(body.getMaxCount());
            ThrowUtils.throwIf(space.getMaxSize() < 1 || space.getMaxCount() < 1,
                    ErrorCode.PARAMS_ERROR, "配额必须为正数");
        }
        if (body.getSpaceLevel() != null || body.getMaxSize() != null || body.getMaxCount() != null) {
            ThrowUtils.throwIf(space.getTotalSize()>space.getMaxSize() || space.getTotalCount()>space.getMaxCount(), ErrorCode.PARAMS_ERROR, "新配额小于已用容量");
        }
        return ResultUtils.success(mapper.updateById(space)==1);
    }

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

    @PostMapping("/member/delete")
    public BaseResponse<Boolean> removeMember(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body==null||(body.getId()==null&&body.getSpaceId()==null)||body.getUserId()==null,ErrorCode.PARAMS_ERROR);
        spaces.removeMember(body.getId()==null?body.getSpaceId():body.getId(),body.getUserId(),users.getLoginUser(request)); return ResultUtils.success(true);
    }

    @PostMapping("/member/leave")
    public BaseResponse<Boolean> leave(@RequestBody SpaceRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getId() == null, ErrorCode.PARAMS_ERROR);
        spaces.leave(body.getId(), users.getLoginUser(request));
        return ResultUtils.success(true);
    }

    @GetMapping("/member/list")
    public BaseResponse<List<SpaceMemberVO>> memberList(@RequestParam Long spaceId, HttpServletRequest request) {
        return members(spaceId, request);
    }
}
