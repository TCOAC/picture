package com.example.picturebackend.service;

import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.manager.RemoteImageFetcher;
import com.example.picturebackend.model.entity.Picture;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.HttpURLConnection;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Beijing DashScope image-to-image API. Never send the bearer token to a result URL. */
@Service
public class DashScopeImageClient {
    private static final String BASE = "https://dashscope.aliyuncs.com/api/v1";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int LIMIT = 2 * 1024 * 1024;
    private final RestTemplate http;
    private final RemoteImageFetcher fetcher;
    private final String key;

    public DashScopeImageClient(RemoteImageFetcher fetcher, @Value("${app.ai.dashscope-key:}") String key) {
        this.fetcher = fetcher;
        this.key = key.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(15000);
        this.http = new RestTemplate(factory);
    }

    public boolean configured() {
        return StringUtils.hasText(key);
    }

    public byte[] generate(Picture picture, byte[] source, String prompt, Double scale) {
        if (!configured()) throw failure("请先配置北京地域的 DASHSCOPE_API_KEY");
        if (!validSide(picture.getPicWidth()) || !validSide(picture.getPicHeight())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "百炼要求原图宽高各在 512 至 4096 像素之间");
        }
        String format = picture.getPicFormat();
        if ("jpg".equalsIgnoreCase(format)) format = "jpeg";
        Map<String, Object> input = new HashMap<>();
        input.put("function", scale == null ? "description_edit" : "expand");
        input.put("prompt", StringUtils.hasText(prompt) ? prompt.trim() : "保持原图主体和构图，自然延伸四周背景");
        input.put("base_image_url", "data:image/" + format + ";base64," + Base64.getEncoder().encodeToString(source));
        Map<String, Object> params = new HashMap<>();
        params.put("n", 1);
        if (scale != null) {
            // The UI specifies the final canvas size. DashScope adds each edge independently.
            double edgeScale = 1.0 + (scale - 1.0) / 2.0;
            for (String side : Arrays.asList("top", "bottom", "left", "right")) {
                params.put(side + "_scale", edgeScale);
            }
        }
        Map<String, Object> body = new HashMap<>();
        body.put("model", "wanx2.1-imageedit");
        body.put("input", input);
        body.put("parameters", params);

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(key);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-DashScope-Async", "enable");
        try {
            JsonNode submitted = http.postForObject(BASE + "/services/aigc/image2image/image-synthesis",
                    new HttpEntity<>(body, headers), JsonNode.class);
            String id = output(submitted).path("task_id").asText("");
            if (!id.matches("[0-9a-zA-Z_-]{1,128}")) throw failure("百炼未返回有效的图片任务编号");
            HttpHeaders poll = new HttpHeaders();
            poll.setBearerAuth(key);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
            while (System.nanoTime() < deadline) {
                JsonNode result = output(http.exchange(BASE + "/tasks/" + id, HttpMethod.GET,
                        new HttpEntity<Void>(poll), JsonNode.class).getBody());
                switch (result.path("task_status").asText()) {
                    case "SUCCEEDED":
                        String url = result.path("results").path(0).path("url").asText("");
                        if (!url.startsWith("https://")) throw failure("百炼未返回可用的图片地址");
                        return fitUpload(fetcher.fetch(url, 16 * 1024 * 1024));
                    case "PENDING":
                    case "RUNNING":
                        Thread.sleep(2000);
                        break;
                    default:
                        checkBilling(result);
                        throw failure("百炼图片任务失败或已取消，请检查原图、描述及模型权限");
                }
            }
            throw failure("百炼图片任务等待超时，原图保持不变");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failure("百炼图片任务已中断");
        } catch (RestClientResponseException e) {
            int code = e.getRawStatusCode();
            try {
                checkBilling(JSON.readTree(e.getResponseBodyAsByteArray()));
            } catch (IOException ignored) {
                // Proxies may return HTML. Do not expose raw responses or signed URLs.
            }
            if (code == 401 || code == 403) throw failure("请检查百炼北京地域的 API Key 和万相模型权限");
            if (code == 429) throw failure("百炼请求受限，请检查额度或稍后重试");
            throw failure("百炼图片请求失败（HTTP " + code + "）");
        } catch (RestClientException e) {
            throw failure("百炼图片服务连接失败，请检查网络");
        }
    }

    private boolean validSide(Integer side) {
        return side != null && side >= 512 && side <= 4096;
    }

    private void checkBilling(JsonNode node) {
        if (node != null && "Arrearage".equals(node.path("code").asText())) {
            throw failure("百炼提示账户欠费（Arrearage），请检查 API Key 所属阿里云账号的费用与成本，结清后再试");
        }
    }

    private JsonNode output(JsonNode response) {
        checkBilling(response);
        if (response == null || !response.path("output").isObject()) throw failure("百炼图片服务未返回任务结果");
        return response.path("output");
    }

    // Provider PNGs can exceed the gallery upload limit. Keep small originals intact.
    static byte[] fitUpload(byte[] bytes) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw failure("百炼返回的文件不是可用图片");
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if ((long) w * h > 25_000_000L) throw failure("生成结果超过 2500 万像素，请降低扩图倍数");
                if (bytes.length <= LIMIT && ("png".equalsIgnoreCase(reader.getFormatName())
                        || "jpeg".equalsIgnoreCase(reader.getFormatName()))) return bytes;
                BufferedImage original = reader.read(0);
                while (w > 0 && h > 0) {
                    BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                    Graphics2D graphics = rgb.createGraphics();
                    try {
                        graphics.drawImage(original, 0, 0, w, h, Color.WHITE, null);
                    } finally {
                        graphics.dispose();
                    }
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    if (!ImageIO.write(rgb, "jpeg", out)) break;
                    if (out.size() <= LIMIT) return out.toByteArray();
                    w = (int) (w * 0.85);
                    h = (int) (h * 0.85);
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw failure("无法读取百炼返回的图片");
        }
        throw failure("无法压缩生成图片，请降低扩图倍数");
    }

    private static BusinessException failure(String message) {
        return new BusinessException(ErrorCode.OPERATION_ERROR, message);
    }
}
