package com.example.picturebackend.controller;

import com.example.picturebackend.common.*;
import com.example.picturebackend.exception.*;
import com.example.picturebackend.manager.*;
import com.example.picturebackend.service.UserService;
import lombok.*;
import org.jsoup.Jsoup;
import java.nio.charset.StandardCharsets;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import javax.servlet.http.HttpServletRequest;
import java.util.*;

@RestController
@RequestMapping("/picture")
@RequiredArgsConstructor
public class PictureImportController {
    private final RemoteImageFetcher fetcher;private final PictureController pictures;private final UserService users;
    @Data public static class ImportRequest {
        @com.fasterxml.jackson.annotation.JsonAlias("fileUrl")
        private String url;
        private String provider;
        @com.fasterxml.jackson.annotation.JsonAlias("picName")
        private String name;
        private String introduction, category, tags, searchText, namePrefix;
        private List<String> urls;
        private Long id, spaceId;
        private Integer count;
    }

    private List<String> search(String term, int count) {
        String address = UriComponentsBuilder.fromHttpUrl("https://cn.bing.com/images/async")
                .queryParam("q", "{term}").queryParam("mmasync", 1).queryParam("count", count)
                .encode().buildAndExpand(term).toUriString();
        String html = new String(fetcher.fetch(address, 3 * 1024 * 1024), StandardCharsets.UTF_8);
        Set<String> candidates = new LinkedHashSet<>();
        for (org.jsoup.nodes.Element image : Jsoup.parse(html, address).select(".iusc[m], .iusc img, .imgpt img")) {
            String url = image.absUrl("data-src");
            if (url.isEmpty()) url = image.absUrl("src");
            if (image.hasAttr("m")) {
                try {
                    url = cn.hutool.json.JSONUtil.parseObj(image.attr("m")).getStr("murl", "");
                } catch (RuntimeException ignored) {
                    continue;
                }
            }
            if (url.startsWith("https://") || url.startsWith("http://")) candidates.add(url);
            if (candidates.size() >= count) break;
        }
        ThrowUtils.throwIf(candidates.isEmpty(), ErrorCode.OPERATION_ERROR, "未找到可用图片，请更换关键词或使用链接导入");
        return new ArrayList<>(candidates);
    }
    @PostMapping("/import/url")
    public BaseResponse<?> single(@RequestBody ImportRequest body,HttpServletRequest request){
        ThrowUtils.throwIf(body == null || body.getUrl() == null, ErrorCode.PARAMS_ERROR, "请输入图片地址");
        users.getLoginUser(request);
        return pictures.uploadPicture(new ByteArrayMultipartFile(fetcher.fetch(body.getUrl(),2*1024*1024),"import.png"),body.getId(),body.getSpaceId(),body.getName(),body.getIntroduction(),body.getCategory(),body.getTags(),request);
    }

    @PostMapping("/import/batch")
    public BaseResponse<List<Map<String,Object>>> batch(@RequestBody ImportRequest body,HttpServletRequest request){
        ThrowUtils.throwIf(body == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(!users.isAdmin(users.getLoginUser(request)),ErrorCode.NO_AUTH_ERROR,"批量采集仅限管理员");
        List<String> urls=body.getUrls();
        boolean keyword = StringUtils.hasText(body.getSearchText());
        boolean openverse = keyword && "openverse".equals(body.getProvider());
        String prefix = body.getNamePrefix();
        if (keyword) {
            String term = body.getSearchText().trim();
            int count = body.getCount() == null ? 10 : body.getCount();
            ThrowUtils.throwIf(term.length() > 80 || count < 1 || count > 30, ErrorCode.PARAMS_ERROR,
                    "关键词最多 80 字，采集数量为 1 到 30");
            prefix = StringUtils.hasText(prefix) ? prefix.trim() : term;
            ThrowUtils.throwIf(prefix.length() > 120, ErrorCode.PARAMS_ERROR, "名称前缀过长");
            urls = openverse ? OpenverseImages.search(term, count) : search(term, count);
        } else if(urls==null && body.getUrl()!=null){
            urls=Jsoup.parse(new String(fetcher.fetch(body.getUrl(),1024*1024),java.nio.charset.StandardCharsets.UTF_8),body.getUrl())
                .select("img[src]").stream().map(el->el.absUrl("src")).filter(s->!s.isEmpty()).distinct().limit(10).collect(java.util.stream.Collectors.toList());
        }
        ThrowUtils.throwIf(urls==null || urls.isEmpty() || (!keyword && urls.size()>10),ErrorCode.PARAMS_ERROR,"每批最多 10 个链接");
        List<Map<String,Object>> result=new ArrayList<>();
        int sequence = 1;
        for(String url:urls){Map<String,Object> item=new LinkedHashMap<>();item.put("url",url);
            String name = keyword ? prefix + sequence : body.getName();
            try{item.put("picture",pictures.uploadPicture(new ByteArrayMultipartFile(openverse ? OpenverseImages.thumbnail(url) : fetcher.fetch(url,2*1024*1024),"import.png"),null,body.getSpaceId(),name,body.getIntroduction(),body.getCategory(),body.getTags(),request).getData());item.put("success",true);sequence++;}
            catch(BusinessException e){item.put("success",false);item.put("message",e.getMessage());}result.add(item);
        }return ResultUtils.success(result);
    }

    @PostMapping("/upload/url")
    public BaseResponse<?> uploadUrl(@RequestBody ImportRequest body, HttpServletRequest request) {
        return single(body, request);
    }

    @PostMapping("/upload/batch")
    public BaseResponse<Integer> uploadBatch(@RequestBody ImportRequest body, HttpServletRequest request) {
        List<Map<String, Object>> result = batch(body, request).getData();
        int count = (int) result.stream().filter(item -> Boolean.TRUE.equals(item.get("success"))).count();
        return ResultUtils.success(count);
    }

}
