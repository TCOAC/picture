package com.example.picturebackend.service;

import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.model.vo.ExternalImageSearchResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 外部以图搜图：把图片的公网地址提交给第三方搜索服务，解析返回的相似图片列表。
 *
 * <p>默认对接百度识图的网页流程（提交图片地址 → 打开结果页 → 提取结果接口 → 读取 JSON），
 * 因此对上游页面结构有依赖。只在 app.image-search.enabled=true 时启用，
 * 且要求 app.image-search.public-base-url 能让外部服务访问到本站在线图片。</p>
 */
@Service
@RequiredArgsConstructor
public class ExternalImageSearchService {
    /** 从结果页 HTML 中提取 firstUrl 字段（上游返回的 JSON 片段）。 */
    private static final Pattern FIRST_URL = Pattern.compile("\"firstUrl\"\\s*:\\s*\"(.*?)\"");
    private final ObjectMapper mapper;
    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${app.image-search.enabled:false}")
    private boolean enabled;
    @Value("${app.image-search.public-base-url:}")
    private String publicBaseUrl;
    @Value("${app.image-search.upload-endpoint:https://graph.baidu.com/upload}")
    private String uploadEndpoint;

    /**
     * 对外部搜索的主流程：图片地址 → 公网完整 URL → 建立搜索页 → 取结果地址 → 解析列表。
     * 调用方（PictureController）已确保只传入已审核的公共图片。
     */
    public List<ExternalImageSearchResult> search(String pictureUrl) {
        if (!enabled) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部以图搜图未配置");
        }
        String imageUrl = toPublicUrl(pictureUrl);
        String pageUrl = createSearchPage(imageUrl);
        return readResults(findResultEndpoint(pageUrl));
    }

    /** 把站内相对地址（/api/media/...）拼成外部服务可访问的公网地址，并校验格式。 */
    String toPublicUrl(String pictureUrl) {
        if (pictureUrl == null || pictureUrl.trim().isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "图片地址不能为空");
        }
        String value = pictureUrl.trim();
        if (value.startsWith("/")) {
            if (publicBaseUrl == null || publicBaseUrl.trim().isEmpty()) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "请配置图片公网地址后再使用外部搜索");
            }
            value = publicBaseUrl.replaceAll("/+$", "") + value;
        }
        validateHttpUrl(value);
        return value;
    }

    /**
     * 向搜索服务提交图片地址，返回结果页 URL。
     * 返回的 URL 必须仍在同一个上游域名下（validateProviderUrl），避免被引导到任意地址。
     */
    private String createSearchPage(String imageUrl) {
        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("image", imageUrl);
            form.add("tn", "pc");
            form.add("from", "pc");
            form.add("image_source", "PC_UPLOAD_URL");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<String> response = restTemplate.postForEntity(
                    uploadEndpoint + "?uptime=" + System.currentTimeMillis(),
                    new HttpEntity<>(form, headers), String.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索服务调用失败");
            }
            JsonNode root = mapper.readTree(response.getBody());
            if (root.path("status").asInt(-1) != 0) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索服务未接受图片");
            }
            String url = root.path("data").path("url").asText("");
            String decoded = URLDecoder.decode(url, StandardCharsets.UTF_8.name());
            validateProviderUrl(decoded);
            return decoded;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索服务调用失败");
        }
    }

    /** 在结果页 HTML 中正则匹配 firstUrl，作为真正的结果数据接口。 */
    private String findResultEndpoint(String pageUrl) {
        try {
            String body = get(pageUrl);
            Matcher matcher = FIRST_URL.matcher(body);
            if (!matcher.find()) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索结果格式已变化");
            }
            String resultUrl = matcher.group(1).replace("\\/", "/");
            validateProviderUrl(resultUrl);
            return resultUrl;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索结果读取失败");
        }
    }

    /**
     * 读取结果 JSON 中的 data.list，最多返回 30 条；
     * 单条结果里缩略图和来源链接都不是合法 HTTP 地址时跳过。
     */
    private List<ExternalImageSearchResult> readResults(String resultUrl) {
        try {
            JsonNode root = mapper.readTree(get(resultUrl));
            JsonNode list = root.path("data").path("list");
            if (!list.isArray()) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索结果格式已变化");
            }
            List<ExternalImageSearchResult> results = new ArrayList<>();
            for (JsonNode item : list) {
                String thumb = safeUrl(item.path("thumbUrl").asText(""));
                String from = safeUrl(item.path("fromUrl").asText(""));
                if (thumb == null && from == null) continue;
                ExternalImageSearchResult result = new ExternalImageSearchResult();
                result.setThumbUrl(thumb);
                result.setFromUrl(from);
                result.setTitle(trimTitle(item.path("title").asText("")));
                results.add(result);
                if (results.size() == 30) break;
            }
            return results;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索结果解析失败");
        }
    }

    /** 发起 GET 请求并确认返回 2xx，否则统一按服务异常处理。 */
    private String get(String url) {
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "外部搜索服务返回失败");
        }
        return response.getBody();
    }

    /** 结果中的链接：不合法时返回 null，让调用方跳过该字段而不是整体失败。 */
    private String safeUrl(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try {
            validateHttpUrl(value);
            return value;
        } catch (BusinessException ignored) {
            return null;
        }
    }

    /** 标题去掉首尾空白并截断到 200 字。 */
    private String trimTitle(String value) {
        String title = value == null ? "" : value.trim();
        return title.length() > 200 ? title.substring(0, 200) : title;
    }

    /** 只接受 http/https、必须带主机名、不能带用户信息和片段。 */
    private void validateHttpUrl(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null
                    || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "仅支持 HTTP/HTTPS 图片地址");
            }
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "图片地址不合法");
        }
    }

    /** 上游返回的地址必须与配置的上传地���同域，防止响应内容把请求引向任意主机。 */
    private void validateProviderUrl(String value) {
        validateHttpUrl(value);
        String expectedHost = URI.create(uploadEndpoint).getHost();
        String actualHost = URI.create(value).getHost();
        if (expectedHost == null || actualHost == null || !expectedHost.equalsIgnoreCase(actualHost)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "外部搜索服务返回了无效结果地址");
        }
    }
}

