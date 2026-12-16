package com.example.picturebackend.service;

import com.example.picturebackend.common.BaseResponse;
import com.example.picturebackend.controller.AiImageController;
import com.example.picturebackend.exception.BusinessException;
import com.example.picturebackend.exception.ErrorCode;
import com.example.picturebackend.model.entity.Picture;
import com.example.picturebackend.model.entity.User;
import com.example.picturebackend.model.vo.AiTaskVO;
import com.example.picturebackend.model.vo.PictureVO;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * 异步扩图任务：创建后立即返回 taskId，在后台线程执行扩图，前端轮询查询状态。
 *
 * <p>任务保存在进程内存中，重启后丢失；只适合单实例部署。状态流转：
 * PENDING → RUNNING → SUCCEEDED / FAILED。</p>
 */
@Service
public class AiOutpaintingTaskService {
    private final AiImageController aiImageController;
    private final PictureService pictures;
    /** taskId → 任务状态（ConcurrentHashMap 保证读写线程安全）。 */
    private final Map<String, AiTaskVO> tasks = new ConcurrentHashMap<>();

    public AiOutpaintingTaskService(AiImageController aiImageController, PictureService pictures) {
        this.aiImageController = aiImageController;
        this.pictures = pictures;
    }

    /**
     * 创建任务并异步执行（CompletableFuture 默认在线程池中运行）。
     * 返回的是任务副本，后续状态变化不会影响已返回的对象。
     */
    public AiTaskVO create(Long pictureId, double scale, String prompt, User user) {
        if (pictureId == null || user == null || !Double.isFinite(scale) || scale < 1.1 || scale > 2.0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "扩图参数不合法");
        }
        Picture picture = pictures.getById(pictureId);
        if (picture == null) throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        String taskId = UUID.randomUUID().toString().replace("-", "");
        AiTaskVO task = new AiTaskVO();
        task.setTaskId(taskId);
        task.setPictureId(pictureId);
        task.setRequesterId(user.getId());
        task.setStatus("PENDING");
        task.setCreatedAt(new Date());
        task.setUpdatedAt(task.getCreatedAt());
        tasks.put(taskId, task);
        CompletableFuture.runAsync(() -> run(taskId, pictureId, scale, prompt, user));
        return copy(task);
    }

    /**
     * 查询任务：只有发起人本人或系统管理员可见；图片已被删除时同样拒绝。
     */
    public AiTaskVO get(String taskId, User user) {
        AiTaskVO task = tasks.get(taskId);
        if (task == null) throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "任务不存在");
        Picture picture = pictures.getById(task.getPictureId());
        if (picture == null || !task.getRequesterId().equals(user.getId())
                && !"admin".equals(user.getUserRole())) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "无任务访问权限");
        }
        return copy(task);
    }

    /**
     * 后台执行扩图（由 create 触发）。失败时只把异常信息写入任务，不向外抛出，
     * 否则会变成未被观察的异步异常。
     */
    public void run(String taskId, Long pictureId, double scale, String prompt, User user) {
        AiTaskVO task = tasks.get(taskId);
        if (task == null) return;
        task.setStatus("RUNNING");
        task.setUpdatedAt(new Date());
        try {
            AiImageController.OutpaintRequest body = new AiImageController.OutpaintRequest();
            body.setId(pictureId);
            body.setScale(scale);
            body.setPrompt(prompt);
            BaseResponse<PictureVO> response = aiImageController.outpaintForTask(body, user);
            if (response.getCode() != 0) {
                throw new BusinessException(response.getCode(), response.getMessage());
            }
            task.setStatus("SUCCEEDED");
            task.setResult(response.getData());
        } catch (BusinessException e) {
            task.setStatus("FAILED");
            task.setMessage(e.getMessage());
            task.setUpdatedAt(new Date());
        } catch (Exception e) {
            task.setStatus("FAILED");
            task.setMessage("扩图任务失败");
            task.setUpdatedAt(new Date());
        }
    }

    /** 字段级复制，避免把可变的任务对象直接交给调用方。 */
    private AiTaskVO copy(AiTaskVO source) {
        AiTaskVO copy = new AiTaskVO();
        copy.setTaskId(source.getTaskId());
        copy.setPictureId(source.getPictureId());
        copy.setRequesterId(source.getRequesterId());
        copy.setStatus(source.getStatus());
        copy.setMessage(source.getMessage());
        copy.setResult(source.getResult());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setUpdatedAt(source.getUpdatedAt());
        return copy;
    }
}
