package com.example.picturebackend.manager;

import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.*;
import java.net.*;
import java.util.*;

public final class OpenverseImages {
    private static final String BASE = "https://api.openverse.org/v1/images/";
    private static final ObjectMapper JSON = new ObjectMapper();

    private OpenverseImages() {}

    public static List<String> search(String query, int count) {
        String url = UriComponentsBuilder.fromHttpUrl(BASE).queryParam("q", "{term}")
                .queryParam("license", "cc0,pdm").queryParam("page_size", count)
                .encode().buildAndExpand(query).toUriString();
        Set<String> urls = new LinkedHashSet<>();
        try {
            for (JsonNode item : JSON.readTree(read(url)).path("results")) {
                String license = item.path("license").asText();
                String id = item.path("id").asText();
                if (("cc0".equals(license) || "pdm".equals(license)) && id.matches("[a-f0-9-]{36}")) {
                    urls.add(BASE + id + "/thumb/");
                }
                if (urls.size() >= count) break;
            }
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "Openverse 响应格式异常");
        }
        if (urls.isEmpty()) throw new BusinessException(ErrorCode.OPERATION_ERROR, "未找到可用素材");
        return new ArrayList<>(urls);
    }

    public static byte[] thumbnail(String url) {
        if (!url.startsWith(BASE) || !url.substring(BASE.length()).matches("[a-f0-9-]{36}/thumb/")) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "无效的素材地址");
        }
        return read(url);
    }

    private static byte[] read(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", "Picture/1.0 (https://github.com/TCOAC/picture)");
            int status = conn.getResponseCode();
            if (status != 200) throw new BusinessException(ErrorCode.OPERATION_ERROR, "Openverse HTTP " + status);
            try (InputStream input = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] block = new byte[8192];
                int n;
                while ((n = input.read(block)) != -1) {
                    if (out.size() + n > 2097152) throw new BusinessException(ErrorCode.PARAMS_ERROR, "素材超过 2 MB");
                    out.write(block, 0, n);
                }
                return out.toByteArray();
            }
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "Openverse 连接失败，请检查网络");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
