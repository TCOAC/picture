package com.example.picturebackend.controller;

import com.example.picturebackend.common.*;
import com.example.picturebackend.exception.*;
import com.example.picturebackend.manager.*;
import com.example.picturebackend.service.UserService;
import lombok.*;
import org.jsoup.Jsoup;
import org.springframework.web.bind.annotation.*;
import javax.servlet.http.HttpServletRequest;
import java.util.*;

/**
 * 从网络地址导入图片。
 *
 * <p>下载统一经过 RemoteImageFetcher：只允许解析到公网地址（防 SSRF）、不跟随重定向、
 * 限制下载大小。下载后的字节复用 PictureController 的上传流程，
 * 因此权限、额度、审核等规则与普通上传完全一致。</p>
 */
@RestController
@RequestMapping("/picture")
@RequiredArgsConstructor
public class PictureImportController {
    private final RemoteImageFetcher fetcher;private final PictureController pictures;private final UserService users;
    // url：单个图片地址或待采集的网页地址；urls：直接给出的图片地址列表；spaceId / name 同上传接口
    @Data public static class ImportRequest {private String url;private List<String> urls;private Long spaceId;private String name;}

    /** 单张 URL 导入：任意登录用户可用，图片最大 2 MB。 */
    @PostMapping("/import/url")
    public BaseResponse<?> single(@RequestBody ImportRequest body,HttpServletRequest request){
        ThrowUtils.throwIf(body == null || body.getUrl() == null, ErrorCode.PARAMS_ERROR, "请输入图片地址");
        users.getLoginUser(request);
        return pictures.uploadPicture(new ByteArrayMultipartFile(fetcher.fetch(body.getUrl(),2*1024*1024),"import.png"),null,body.getSpaceId(),body.getName(),null,null,null,request);
    }

    /**
     * 批量采集（仅管理员），每批最多 10 张。
     * 传 urls 时逐个导入；只传 url 时把它当网页抓取（最大 1 MB），提取其中前 10 个 img 地址。
     * 单张失败不影响其他张，结果逐条返回 success / message。
     */
    @PostMapping("/import/batch")
    public BaseResponse<List<Map<String,Object>>> batch(@RequestBody ImportRequest body,HttpServletRequest request){
        ThrowUtils.throwIf(body == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(!users.isAdmin(users.getLoginUser(request)),ErrorCode.NO_AUTH_ERROR,"批量采集仅限管理员");
        List<String> urls=body.getUrls();
        if(urls==null && body.getUrl()!=null){
            urls=Jsoup.parse(new String(fetcher.fetch(body.getUrl(),1024*1024),java.nio.charset.StandardCharsets.UTF_8),body.getUrl())
                .select("img[src]").stream().map(el->el.absUrl("src")).filter(s->!s.isEmpty()).distinct().limit(10).collect(java.util.stream.Collectors.toList());
        }
        ThrowUtils.throwIf(urls==null || urls.isEmpty() || urls.size()>10,ErrorCode.PARAMS_ERROR,"每批最多 10 个链接");
        List<Map<String,Object>> result=new ArrayList<>();
        for(String url:urls){Map<String,Object> item=new LinkedHashMap<>();item.put("url",url);
            try{item.put("picture",pictures.uploadPicture(new ByteArrayMultipartFile(fetcher.fetch(url,2*1024*1024),"import.png"),null,body.getSpaceId(),body.getName(),null,null,null,request).getData());item.put("success",true);}
            catch(BusinessException e){item.put("success",false);item.put("message",e.getMessage());}result.add(item);
        }return ResultUtils.success(result);
    }

    /** /import/url 的别名。 */
    @PostMapping("/upload/url")
    public BaseResponse<?> uploadUrl(@RequestBody ImportRequest body, HttpServletRequest request) {
        return single(body, request);
    }

    /** /import/batch 的简化版本，只返回成功导入的数量。 */
    @PostMapping("/upload/batch")
    public BaseResponse<Integer> uploadBatch(@RequestBody ImportRequest body, HttpServletRequest request) {
        List<Map<String, Object>> result = batch(body, request).getData();
        int count = (int) result.stream().filter(item -> Boolean.TRUE.equals(item.get("success"))).count();
        return ResultUtils.success(count);
    }

}
