package com.example.picturebackend.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.picturebackend.annotation.AuthCheck;
import com.example.picturebackend.common.BaseResponse;
import com.example.picturebackend.common.DeleteRequest;
import com.example.picturebackend.common.ResultUtils;
import com.example.picturebackend.constant.UserConstant;
import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.exception.ThrowUtils;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.model.entity.UserLoginRequest;
import com.example.picturebackend.model.tdo.user.UserAddRequest;
import com.example.picturebackend.model.tdo.user.UserQueryRequest;
import com.example.picturebackend.model.tdo.user.UserRegisterRequest;
import com.example.picturebackend.model.tdo.user.UserUpdateRequest;
import com.example.picturebackend.model.tdo.user.VipCodeIssueRequest;
import com.example.picturebackend.model.tdo.user.VipExchangeRequest;
import com.example.picturebackend.model.vo.LoginUserVO;
import com.example.picturebackend.model.vo.UserVO;
import com.example.picturebackend.service.UserService;
import com.example.picturebackend.service.VipCodeService;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 用户相关接口：注册、登录、登出、当前登录态、管理员增删改查，
 * 以及会员兑换码的签发与兑换。
 * 登录态由 sa-token 维护（Cookie 或请求头 satoken），会话可存内存或 Redis。
 */
@RestController
@RequestMapping("/user")
public class UserController {

    @Resource
    private UserService userService;

    @Resource
    private VipCodeService vipCodeService;

    /**
     * 签发一次性会员兑换码（仅管理员）。返回明文码，后端只保存其 SHA-256。
     *
     * @param body durationDays 兑换后可增加的会员天数
     */
    @PostMapping("/vip/issue")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<String> issueVipCode(@RequestBody VipCodeIssueRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getDurationDays() == null, ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(vipCodeService.issue(body.getDurationDays(), userService.getLoginUser(request).getId()));
    }

    /**
     * 兑换会员码：在会员剩余期限基础上累加天数。
     * 同一码只能成功一次，并发兑换由数据库行锁与事务保证。
     */
    @PostMapping("/exchange/vip")
    public BaseResponse<LoginUserVO> exchangeVip(@RequestBody VipExchangeRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null, ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(vipCodeService.redeem(body.getVipCode(), userService.getLoginUser(request).getId()));
    }

    /**
     * 用户注册：账号、密码、确认密码的格式与长度校验在 Service 中完成，
     * 成功后返回新用户 id，前端随后跳转登录。
     */
    @PostMapping("/register")
    public BaseResponse<Long> userRegister(@RequestBody UserRegisterRequest userRegisterRequest) {
        ThrowUtils.throwIf(userRegisterRequest == null, ErrorCode.PARAMS_ERROR);
        String userAccount = userRegisterRequest.getUserAccount();
        String userPassword = userRegisterRequest.getUserPassword();
        String checkPassword = userRegisterRequest.getCheckPassword();
        long result = userService.userRegister(userAccount, userPassword, checkPassword);
        return ResultUtils.success(result);
    }


    /**
     * 获取当前登录用户（未登录返回错误，前端据此判断登录态）。
     * 返回的是脱敏后的 LoginUserVO。
     */
    @GetMapping("/get/login")
    public BaseResponse<LoginUserVO> getLoginUser(HttpServletRequest request) {
        User user = userService.getLoginUser(request);
        return ResultUtils.success(userService.getLoginUserVO(user));
    }


    /**
     * 登录：校验账号密码后写入会话，返回包含角色、会员信息在内的 LoginUserVO。
     * 旧版加盐 MD5 密码在登录成功时会自动升级为 BCrypt。
     */
    @PostMapping("/login")
    public BaseResponse<LoginUserVO> userLogin(@RequestBody UserLoginRequest userLoginRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(userLoginRequest == null, ErrorCode.PARAMS_ERROR);
        String userAccount = userLoginRequest.getUserAccount();
        String userPassword = userLoginRequest.getUserPassword();
        LoginUserVO loginUserVO = userService.userLogin(userAccount, userPassword, request);
        return ResultUtils.success(loginUserVO);
    }

    /**
     * 登出：清除服务端会话。
     */
    @PostMapping("/logout")
    public BaseResponse<Boolean> userLogout(HttpServletRequest request) {
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR);
        boolean result = userService.userLogout(request);
        return ResultUtils.success(result);
    }

    /**
     * 一个最小的管理员权限探针，用于验证 @AuthCheck 是否生效。
     */
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    @PostMapping("/admin")
    public BaseResponse<Boolean> adminAction() {
        return ResultUtils.success(true);
    }

    /**
     * 管理员创建用户：账号限 4-32 位字母数字下划线，初始密码强制 12-72 位，
     * 密码以 BCrypt 保存。
     */
    @PostMapping("/add")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Long> addUser(@RequestBody UserAddRequest userAddRequest) {
        ThrowUtils.throwIf(userAddRequest == null, ErrorCode.PARAMS_ERROR);
        User user = new User();
        BeanUtils.copyProperties(userAddRequest, user);
        ThrowUtils.throwIf(userAddRequest.getUserAccount()==null || !userAddRequest.getUserAccount().matches("[A-Za-z0-9_]{4,32}"),ErrorCode.PARAMS_ERROR,"账号必须为 4-32 位字母、数字或下划线");
        ThrowUtils.throwIf(userAddRequest.getUserRole()!=null && !java.util.Arrays.asList("user","admin").contains(userAddRequest.getUserRole()),ErrorCode.PARAMS_ERROR,"用户角色不合法");
        String rawPassword=userAddRequest.getUserPassword();
        ThrowUtils.throwIf(rawPassword==null||rawPassword.length()<12||rawPassword.length()>72,ErrorCode.PARAMS_ERROR,"管理员创建账号时须设置 12-72 位初始密码");
        String encryptPassword = userService.getEncryptPassword(rawPassword);
        user.setUserPassword(encryptPassword);
        boolean result = userService.save(user);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        return ResultUtils.success(user.getId());
    }

    /**
     * 按 id 查询用户实体（仅管理员）。返回前清空密码字段。
     */
    @GetMapping("/get")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<User> getUserById(long id) {
        ThrowUtils.throwIf(id <= 0, ErrorCode.PARAMS_ERROR);
        User user = userService.getById(id);
        ThrowUtils.throwIf(user == null, ErrorCode.NOT_FOUND_ERROR);
        user.setUserPassword(null);
        return ResultUtils.success(user);
    }

    /**
     * 查询用户公开信息（VO）：本人或管理员可查，其他人返回无权限。
     */
    @GetMapping("/get/vo")
    public BaseResponse<UserVO> getUserVOById(long id,HttpServletRequest request) {
        ThrowUtils.throwIf(id <= 0, ErrorCode.PARAMS_ERROR);
        User current=userService.getLoginUser(request);
        ThrowUtils.throwIf(!userService.isAdmin(current) && !current.getId().equals(id),ErrorCode.NO_AUTH_ERROR);
        User user = userService.getById(id);
        ThrowUtils.throwIf(user == null, ErrorCode.NOT_FOUND_ERROR);
        return ResultUtils.success(userService.getUserVO(user));
    }

    /**
     * 删除用户（仅管理员，逻辑删除）。
     */
    @PostMapping("/delete")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Boolean> deleteUser(@RequestBody DeleteRequest deleteRequest) {
        if (deleteRequest == null || deleteRequest.getId() == null || deleteRequest.getId() <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        boolean b = userService.removeById(deleteRequest.getId());
        return ResultUtils.success(b);
    }

    /**
     * 更新用户（仅管理员）。只更新请求中非空的字段。
     */
    @PostMapping("/update")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Boolean> updateUser(@RequestBody UserUpdateRequest userUpdateRequest) {
        if (userUpdateRequest == null || userUpdateRequest.getId() == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        User user = new User();
        BeanUtils.copyProperties(userUpdateRequest, user);
        boolean result = userService.updateById(user);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        return ResultUtils.success(true);
    }

    /**
     * 分页查询用户 VO 列表（仅管理员）。分页范围限定 1-100，
     * 查询条件由 UserService.getQueryWrapper 统一构造（含逻辑删除过滤）。
     *
     * @param userQueryRequest 查询请求参数
     */
    @PostMapping("/list/page/vo")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Page<UserVO>> listUserVOByPage(@RequestBody UserQueryRequest userQueryRequest) {
        ThrowUtils.throwIf(userQueryRequest == null, ErrorCode.PARAMS_ERROR);
        long current = userQueryRequest.getCurrent();
        long pageSize = userQueryRequest.getPageSize();
        ThrowUtils.throwIf(current < 1 || pageSize < 1 || pageSize > 100, ErrorCode.PARAMS_ERROR, "分页范围不合法");
        Page<User> userPage = userService.page(new Page<>(current, pageSize),
                userService.getQueryWrapper(userQueryRequest));
        Page<UserVO> userVOPage = new Page<>(current, pageSize, userPage.getTotal());
        List<UserVO> userVOList = userService.getUserVOList(userPage.getRecords());
        userVOPage.setRecords(userVOList);
        return ResultUtils.success(userVOPage);
    }


}
