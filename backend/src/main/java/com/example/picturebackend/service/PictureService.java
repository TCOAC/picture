package com.example.picturebackend.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.spring.service.IService;
import com.example.picturebackend.model.entity.Picture;
import com.example.picturebackend.model.tdo.picture.PictureQueryRequest;
import com.example.picturebackend.model.tdo.picture.PictureReviewRequest;
import com.example.picturebackend.model.vo.PictureVO;

import java.util.List;

/**
 * 图片表（picture）的业务服务。基础增删改查继承自 MyBatis-Plus 的 IService，
 * 这里补充查询条件构造、实体到 VO 的转换以及审核流程。
 */
public interface PictureService extends IService<Picture> {

    /**
     * 把前端查询请求转换为查询条件：关键字、分类、标签、尺寸、格式、上传者、空间、审核状态、排序等。
     * includeAllSpaces 为 false 时按 spaceId 精确过滤（为空即只查公共图库）。
     */
    QueryWrapper<Picture> getQueryWrapper(PictureQueryRequest request);

    /** 单张图片转 VO（解析标签 JSON，附带上传者信息）。 */
    PictureVO getPictureVO(Picture picture);

    /** 批量转 VO，上传者信息一次性批量查询，避免 N+1。 */
    List<PictureVO> getPictureVOList(List<Picture> pictureList);

    /**
     * 根据操作者填写审核字段：系统管理员与空间内图片自动通过，
     * 普通用户上传或修改的公共图片重置为待审核。
     */
    void fillReviewParams(Picture picture, com.example.picturebackend.model.entity.User user);

    /** 管理员审核：把图片置为通过或拒绝，并记录审核人、时间与理由。 */
    void doPictureReview(PictureReviewRequest request, com.example.picturebackend.model.entity.User user);

}
