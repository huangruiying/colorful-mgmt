package org.huangry.colorful.geo.content.application;

import lombok.RequiredArgsConstructor;
import org.huangry.colorful.geo.content.application.model.ContentOptimizationRecordDetail;
import org.huangry.colorful.geo.content.application.model.ContentOptimizationRecordPageItem;
import org.huangry.colorful.geo.content.application.model.CreateContentOptimizationRecordRequest;
import org.huangry.colorful.geo.content.domain.model.ContentOptimizationRequest;
import org.huangry.colorful.geo.content.domain.model.ContentOptimizationResult;
import org.huangry.colorful.geo.content.domain.model.ContentOptimizationRecord;
import org.huangry.colorful.geo.common.model.PageQuery;
import org.huangry.colorful.geo.common.model.PageResponse;
import org.huangry.colorful.geo.content.domain.service.ContentPublishRecordService;
import org.huangry.colorful.geo.content.domain.service.ContentOptimizationRecordService;
import org.huangry.colorful.geo.content.domain.service.optimize.ContentOptimizeService;
import org.springframework.stereotype.Service;

import java.util.NoSuchElementException;

/**
 * 内容优化业务入口：负责生成并保存优化稿、查询优化记录；不发起平台发布。
 */
@Service
@RequiredArgsConstructor
public class ContentOptimizationBusiness {

    private final ContentOptimizeService optimizationService;
    private final ContentOptimizationRecordService optimizationRecordService;
    private final ContentPublishRecordService publishRecordService;

    /**
     * 优化正文并将原文与模型结果一同入库，返回可追溯的内容记录。
     *
     * @param request 标题、原文和可选优化参数
     * @return 已保存的内容优化记录
     */
    public ContentOptimizationRecord optimizeAndSave(CreateContentOptimizationRecordRequest request) {
        // 1. 标题只属于内容记录，正文及策略边界继续由现有领域优化服务校验。
        if (request == null || request.title() == null || request.title().isBlank()
                || request.title().length() > 200) {
            throw new IllegalArgumentException("标题不能为空且不能超过 200 字符");
        }
        if (request.optimizationPreference() != null && request.optimizationPreference().length() > 1000) {
            throw new IllegalArgumentException("优化偏好不能超过 1000 字符");
        }
        ContentOptimizationRequest optimizationRequest = new ContentOptimizationRequest(request.content(),
                request.optimizationPreference(), request.strategies(), request.references());

        // 2. 优化成功才写入记录；原文、优化稿、策略、提示和引用在同一次写入中保存。
        ContentOptimizationResult result = optimizationService.optimizeContent(optimizationRequest);
        ContentOptimizationRecord record = ContentOptimizationRecord.builder()
                .title(request.title().trim())
                .originalContent(request.content())
                .optimizedContent(result.optimizedContent())
                .optimizationPreference(request.optimizationPreference())
                .appliedStrategies(result.appliedStrategies())
                .warnings(result.warnings())
                .citations(result.citations())
                .build();
        return optimizationRecordService.insert(record);
    }

    /**
     * 内容优化记录列表分页查询。
     *
     * @param page 从零开始的页码
     * @param size 每页条数，上限 100
     * @return 当前页及总数
     */
    public PageResponse<ContentOptimizationRecordPageItem> listContentOptimizationRecords(int page, int size) {
        // 分页参数越界直接拒绝，避免一次查询过多记录
        var pageQuery = new PageQuery(page, size);

        // 查询当前页记录和总数
        return pageQuery.toResponse(optimizationRecordService.listPageItems(pageQuery),
                optimizationRecordService.countAll());
    }

    /**
     * 读取一篇优化内容及其所有平台发布记录，供确认稿件和查看草稿结果。
     *
     * @param id 内容记录 ID
     * @return 优化内容及平台发布记录详情
     */
    public ContentOptimizationRecordDetail getContentOptimizationRecord(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException("内容记录 ID 必须大于零");
        }
        ContentOptimizationRecord record = optimizationRecordService.findById(id)
                .orElseThrow(() -> new NoSuchElementException("内容记录不存在"));
        return new ContentOptimizationRecordDetail(record, publishRecordService.listByContentOptimizationRecordId(id));
    }

}
