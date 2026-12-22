package com.example.picturebackend.controller;

import com.example.picturebackend.common.*;
import com.example.picturebackend.domain.space.PictureAccess;
import com.example.picturebackend.exception.*;
import com.example.picturebackend.manager.*;
import com.example.picturebackend.model.entity.*;
import com.example.picturebackend.model.vo.PictureVO;
import com.example.picturebackend.service.*;
import lombok.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import javax.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.*;

@RestController
@RequestMapping("/picture/ai")
@RequiredArgsConstructor
public class AiImageController {
    private final PictureService pictures;private final UserService users;private final PictureAccess access;
    private final FileManager files;private final RemoteImageFetcher fetcher;private final PictureController pictureController;
    private final DashScopeImageClient dashScope;
    @Value("${app.ai.provider:auto}") private String provider;
    @javax.annotation.Resource
    @Lazy
    private com.example.picturebackend.service.AiOutpaintingTaskService tasks;
    @Value("${app.ai.image-api-url:}")private String endpoint;
    @Value("${app.ai.api-key:}")private String apiKey;
    @Value("${app.ai.model:}")private String model;
    @Data public static class EditRequest {private Long id;private String prompt;}
    @Data public static class OutpaintRequest {private Long id;private String prompt;private Double scale;private boolean preview;}
    @PostMapping("/edit")
    public BaseResponse<PictureVO> edit(@RequestBody EditRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getId() == null || !StringUtils.hasText(body.getPrompt())
                || body.getPrompt().length() > 500, ErrorCode.PARAMS_ERROR, "请输入 1-500 字的编辑描述");
        User user = users.getLoginUser(request);
        Picture picture = editablePicture(body.getId(), user);
        return generate(picture, body.getPrompt().trim(), null, user);
    }

    @PostMapping("/outpaint")
    public BaseResponse<PictureVO> outpaint(@RequestBody OutpaintRequest body, HttpServletRequest request) {
        return outpaintForTask(body, users.getLoginUser(request));
    }

    @PostMapping("/outpaint/task")
    public BaseResponse<com.example.picturebackend.model.vo.AiTaskVO> createTask(
            @RequestBody OutpaintRequest body, HttpServletRequest request) {
        ThrowUtils.throwIf(body == null || body.getId() == null || body.getScale() == null,
                ErrorCode.PARAMS_ERROR, "扩图参数不完整");
        User user = users.getLoginUser(request);
        access.edit(pictures.getById(body.getId()), user);
        return ResultUtils.success(tasks.create(body.getId(), body.getScale(), body.getPrompt(), user, body.isPreview()));
    }

    @GetMapping("/outpaint/task")
    public BaseResponse<com.example.picturebackend.model.vo.AiTaskVO> getTask(
            @RequestParam String taskId, HttpServletRequest request) {
        ThrowUtils.throwIf(!StringUtils.hasText(taskId), ErrorCode.PARAMS_ERROR, "任务编号不能为空");
        return ResultUtils.success(tasks.get(taskId, users.getLoginUser(request)));
    }

    public BaseResponse<PictureVO> outpaintForTask(OutpaintRequest body, User user) {
        ThrowUtils.throwIf(body == null || body.getId() == null || body.getScale() == null
                || !Double.isFinite(body.getScale()) || body.getScale() < 1.1 || body.getScale() > 2.0
                || body.getPrompt() != null && body.getPrompt().length() > 500,
                ErrorCode.PARAMS_ERROR, "扩图参数不合法");
        Picture picture = editablePicture(body.getId(), user);
        return generate(picture, body.getPrompt(), body.getScale(), user);
    }

    public String preview(Long id, double scale, String prompt, User user) {
        Picture picture = editablePicture(id, user);
        ThrowUtils.throwIf(prompt != null && prompt.length() > 500, ErrorCode.PARAMS_ERROR, "补充描述过长");
        byte[] output = requestImage(picture, prompt, scale);
        ThrowUtils.throwIf(output.length > 2 * 1024 * 1024, ErrorCode.OPERATION_ERROR, "扩图结果超过 2 MB");
        return Base64.getEncoder().encodeToString(output);
    }

    private Picture editablePicture(Long id, User user) {
        Picture picture = pictures.getById(id);
        access.edit(picture, user);
        return picture;
    }

    private String storageKey(Picture picture) {
        return picture.getUrl().substring(picture.getUrl().lastIndexOf('/') + 1);
    }

    private BaseResponse<PictureVO> generate(Picture picture, String prompt, Double scale,
                                             User user) {
        byte[] output = requestImage(picture, prompt, scale);
        return pictureController.uploadPictureForUser(new ByteArrayMultipartFile(output, picture.getName() + ".png"),
                picture.getId(), picture.getSpaceId(), picture.getName(), picture.getIntroduction(),
                picture.getCategory(), picture.getTags(), user);
    }

    private byte[] requestImage(Picture picture, String prompt, Double scale) {
        boolean bailian = "dashscope".equalsIgnoreCase(provider);
        if ("auto".equalsIgnoreCase(provider)) {
            bailian = dashScope.configured() && !StringUtils.hasText(endpoint);
        } else if (!bailian && !"compatible".equalsIgnoreCase(provider)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "不支持的 AI 图片服务配置");
        }
        if (!bailian && (!StringUtils.hasText(endpoint) || !StringUtils.hasText(apiKey)
                || !StringUtils.hasText(model))) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "请配置百炼 DASHSCOPE_API_KEY 或完整的 Images Edits 服务");
        }
        byte[] original;
        try {
            original = files.read(storageKey(picture));
        } catch (java.io.IOException e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "原图读取失败");
        }
        if (bailian) return dashScope.generate(picture, original, prompt, scale);

        OutpaintingCanvas canvas = scale == null ? null : OutpaintingCanvas.from(original, scale);
        if (canvas != null) {
            prompt = "Extend this image naturally into the transparent border. Preserve the original center."
                    + (StringUtils.hasText(prompt) ? " " + prompt.trim() : "");
        }
        try {
            byte[] image = canvas == null ? original : canvas.getImage();
            MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
            form.add("model", model);
            form.add("prompt", prompt);
            String inputName = picture.getName() + (canvas == null ? "." + picture.getPicFormat() : ".png");
            form.add("image", imagePart(image, "image", inputName,
                    canvas == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.IMAGE_PNG));
            if (canvas != null) {
                form.add("mask", imagePart(canvas.getMask(), "mask", "mask.png", MediaType.IMAGE_PNG));
            }

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(apiKey);
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            org.springframework.http.client.SimpleClientHttpRequestFactory factory =
                    new org.springframework.http.client.SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(5000);
            factory.setReadTimeout(120000);
            Map response = new RestTemplate(factory).postForObject(URI.create(endpoint),
                    new HttpEntity<>(form, headers), Map.class);
            ThrowUtils.throwIf(response == null || !(response.get("data") instanceof List),
                    ErrorCode.OPERATION_ERROR, "AI 服务未返回图片");
            List data = (List) response.get("data");
            ThrowUtils.throwIf(data.isEmpty() || !(data.get(0) instanceof Map),
                    ErrorCode.OPERATION_ERROR, "AI 服务未返回图片");
            Map item = (Map) data.get(0);
            byte[] output;
            if (item.get("b64_json") instanceof String) {
                output = Base64.getDecoder().decode((String) item.get("b64_json"));
            } else if (item.get("url") instanceof String) {
                output = fetcher.fetch((String) item.get("url"), 2 * 1024 * 1024);
            } else {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "AI 服务返回格式不受支持");
            }
            return output;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "AI 图片生成失败，请检查模型服务配置");
        }
    }

    private HttpEntity<ByteArrayResource> imagePart(byte[] bytes, String field, String filename,
                                                    MediaType contentType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(contentType);
        headers.setContentDispositionFormData(field, filename);
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        return new HttpEntity<>(resource, headers);
    }
}

