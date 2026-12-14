package com.example.picturebackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.picturebackend.common.BaseResponse;
import com.example.picturebackend.common.ResultUtils;
import com.example.picturebackend.domain.space.SpaceDomainService;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.exception.ThrowUtils;
import com.example.picturebackend.mapper.SpaceUserMapper;
import com.example.picturebackend.model.entity.SpaceUser;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.model.vo.SpaceMemberVO;
import com.example.picturebackend.service.UserService;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import java.util.*;

/**
 * /spaceUser 路径下的成员管理兼容接口。
 *
 * <p>功能与 SpaceController 的 /space/member* 相同，只是请求体为任意 JSON（Map），
 * 并提供 add / edit / update / delete / remove / list 等多个别名，方便不同版本的前端调用。
 * 所有权限校验都委托给 SpaceDomainService。</p>
 */
@RestController
@RequestMapping("/spaceUser")
public class SpaceUserCompatibilityController {
    private final SpaceDomainService spaces;
    private final SpaceUserMapper members;
    private final UserService users;

    public SpaceUserCompatibilityController(SpaceDomainService spaces, SpaceUserMapper members, UserService users) {
        this.spaces = spaces;
        this.members = members;
        this.users = users;
    }

    /** 添加成员（与 edit、update 同为设置成员角色，见 save）。 */
    @PostMapping("/add")
    public BaseResponse<Boolean> add(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return save(body, request);
    }

    @PostMapping("/edit")
    public BaseResponse<Boolean> edit(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return save(body, request);
    }

    /** 移除成员：需要 spaceId 与 userId，规则同 /space/member/delete。 */
    @PostMapping("/delete")
    public BaseResponse<Boolean> delete(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null, ErrorCode.PARAMS_ERROR);
        Long spaceId = id(body.get("spaceId"));
        Long userId = id(body.get("userId"));
        ThrowUtils.throwIf(spaceId == null || userId == null, ErrorCode.PARAMS_ERROR);
        spaces.removeMember(spaceId, userId, users.getLoginUser(request));
        return ResultUtils.success(true);
    }

    /** 成员列表（不分页）：批量查用户后组装 SpaceMemberVO。/list/page 与 GET /list 都转到这里。 */
    @PostMapping("/list")
    public BaseResponse<List<SpaceMemberVO>> list(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        Long spaceId = id(body == null ? null : body.get("spaceId"));
        ThrowUtils.throwIf(spaceId == null, ErrorCode.PARAMS_ERROR);
        List<SpaceUser> records = spaces.members(spaceId, users.getLoginUser(request));
        Map<Long, User> byId = new HashMap<>();
        Set<Long> ids = new HashSet<>();
        records.forEach(record -> ids.add(record.getUserId()));
        if (!ids.isEmpty()) users.listByIds(ids).forEach(user -> byId.put(user.getId(), user));
        List<SpaceMemberVO> result = new ArrayList<>();
        records.forEach(record -> result.add(new SpaceMemberVO(record, byId.get(record.getUserId()))));
        return ResultUtils.success(result);
    }

    @PostMapping("/list/page")
    public BaseResponse<List<SpaceMemberVO>> listPage(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return list(body, request);
    }

    @GetMapping("/list")
    public BaseResponse<List<SpaceMemberVO>> listGet(@RequestParam(required = false) Long spaceId,
                                                      @RequestParam(required = false) Long id,
                                                      HttpServletRequest request) {
        Map<String, Object> body = new HashMap<>();
        body.put("spaceId", spaceId == null ? id : spaceId);
        return list(body, request);
    }

    /** 设置成员角色（不存在则加入），未传 spaceRole 时默认 viewer；目标用户必须存在。 */
    private BaseResponse<Boolean> save(Map<String, Object> body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null, ErrorCode.PARAMS_ERROR);
        Long spaceId = id(body.get("spaceId"));
        Long userId = id(body.get("userId"));
        String role = body.get("spaceRole") == null ? "viewer" : String.valueOf(body.get("spaceRole"));
        ThrowUtils.throwIf(spaceId == null || userId == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(users.getById(userId) == null, ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        spaces.setMember(spaceId, userId, role, users.getLoginUser(request));
        return ResultUtils.success(true);
    }

    @PostMapping("/remove")
    public BaseResponse<Boolean> remove(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return delete(body, request);
    }

    @PostMapping("/update")
    public BaseResponse<Boolean> update(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return save(body, request);
    }

    /** 把 JSON 中的数字或字符串 id 统一转成 Long（前端可能以字符串传大整数 id）。 */
    private static Long id(Object value) {
        if (value == null) return null;
        return value instanceof Number ? ((Number) value).longValue() : Long.valueOf(String.valueOf(value));
    }
}
