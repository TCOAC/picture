package com.example.picturebackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.picturebackend.domain.space.PictureAccess;
import com.example.picturebackend.exception.*;
import com.example.picturebackend.manager.FileManager;
import com.example.picturebackend.model.entity.Picture;
import com.example.picturebackend.service.PictureService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;

/**
 * 图片原始字节的读取接口：GET /media/{key}。
 *
 * <p>文件不直接暴露存储地址，所有读取都要经过这里做权限判断。同一个文件（按内容哈希）
 * 可能被多条记录引用，只要其中任意一条记录对当前请求者可见，就允许读取。</p>
 */
@RestController
@RequiredArgsConstructor
public class MediaController {
    private final FileManager files; private final PictureService pictures; private final PictureAccess access;

    /**
     * 输出图片字节。
     *
     * @param key       存储键，形如「64 位十六进制哈希 + .jpg/png/webp」，拒绝其他路径
     * @param thumbnail 是否返回缩略图
     * @param download  是否作为附件下载（会累加下载次数）
     * @param code      分享码，未登录用户通过分享链接访问时携带
     */
    @GetMapping("/media/{key:.+}")
    public ResponseEntity<byte[]> media(@PathVariable String key,@RequestParam(defaultValue="false") boolean thumbnail,
            @RequestParam(defaultValue="false") boolean download,@RequestParam(required=false) String code,
            HttpServletRequest request)throws IOException{
        // 严格的键格式校验，避免路径穿越或读取非图片文件
        ThrowUtils.throwIf(!key.matches("[a-f0-9]{64}\\.(jpg|png|webp)"),ErrorCode.NOT_FOUND_ERROR);
        // 同内容可能有多条记录，任意一条对请求者可见即可放行
        List<Picture> refs=pictures.list(new QueryWrapper<Picture>().eq("fileHash",key.substring(0,64)).last("LIMIT 100"));
        Picture allowed=null;
        for(Picture p:refs){try{access.read(p,request,code);allowed=p;break;}catch(BusinessException ignored){}}
        ThrowUtils.throwIf(allowed==null,ErrorCode.NO_AUTH_ERROR,"无图片访问权限");
        if(download)pictures.update(new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Picture>()
                .eq("id",allowed.getId()).setSql("downloadCount = downloadCount + 1"));
        // 缩略图统一保存为 JPEG
        byte[] content=files.read(key+(thumbnail?".thumb.jpg":""));
        String type=thumbnail || key.endsWith("jpg")?"image/jpeg":key.endsWith("png")?"image/png":"image/webp";
        // no-store：私有图片不允许浏览器或中间层缓存
        return ResponseEntity.ok().header("Cache-Control","private, no-store").header("X-Content-Type-Options","nosniff")
                .header("Content-Disposition",download?"attachment; filename=\"picture."+allowed.getPicFormat()+"\"":"inline")
                .contentType(MediaType.parseMediaType(type)).body(content);
    }

}
