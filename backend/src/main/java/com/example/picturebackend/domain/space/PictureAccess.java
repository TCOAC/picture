package com.example.picturebackend.domain.space;

import com.example.picturebackend.exception.*;
import com.example.picturebackend.model.entity.*;
import com.example.picturebackend.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import javax.servlet.http.HttpServletRequest;
import java.util.Date;

/**
 * 单张图片的访问控制，集中了「谁能看、谁能改」的规则，供各接口复用。
 */
@Service
@RequiredArgsConstructor
public class PictureAccess {
    private final SpaceDomainService spaces;
    private final UserService users;

    /**
     * 编辑权限：空间图片需要该空间的 edit 权限；公共图片只有上传者本人或系统管理员可改。
     * 不满足时抛出业务异常。
     */
    public void edit(Picture p,User u){
        ThrowUtils.throwIf(p==null,ErrorCode.NOT_FOUND_ERROR);
        if(p.getSpaceId()!=null){spaces.check(p.getSpaceId(),u,"edit");return;}
        ThrowUtils.throwIf(!users.isAdmin(u) && !p.getUserId().equals(u.getId()),ErrorCode.NO_AUTH_ERROR);
    }
    /**
     * 分享码是否有效：码一致且未过期；公共图片还必须已审核通过（空间图片不要求）。
     */
    public boolean shared(Picture p,String code){
        return code!=null && code.equals(p.getShareCode()) && p.getShareExpireTime()!=null
            && p.getShareExpireTime().after(new Date()) && (p.getSpaceId()!=null || Integer.valueOf(1).equals(p.getReviewStatus()));
    }
    /**
     * 读取权限，按顺序判断：
     * 1. 携带有效分享码 → 放行（无需登录）；
     * 2. 空间图片 → 需要该空间的 read 权限；
     * 3. 已审核的公共图片 → 所有人可见；
     * 4. 未审核/被拒的公共图片 → 只有上传者和系统管理员可见。
     */
    public void read(Picture p,HttpServletRequest request,String code){
        ThrowUtils.throwIf(p==null,ErrorCode.NOT_FOUND_ERROR);
        if(shared(p,code))return;
        if(p.getSpaceId()!=null){spaces.check(p.getSpaceId(),users.getLoginUser(request),"read");return;}
        if(Integer.valueOf(1).equals(p.getReviewStatus()))return;
        edit(p,users.getLoginUser(request));
    }
}
