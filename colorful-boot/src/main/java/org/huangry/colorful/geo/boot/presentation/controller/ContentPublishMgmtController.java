package org.huangry.colorful.geo.boot.presentation.controller;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.content.application.ContentPublishBusiness;
import org.huangry.colorful.geo.content.application.model.ContentPublishTitleOption;
import org.huangry.colorful.geo.content.infrastructure.client.publish.model.PublicationPlatformOption;
import org.huangry.colorful.geo.content.domain.model.ContentPublishRecord;
import org.huangry.colorful.geo.common.model.PageResponse;
import org.huangry.colorful.geo.content.domain.model.ContentPublishRecord;
import org.huangry.colorful.geo.boot.presentation.controller.model.PrePublishContentRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * <pre>
 * 内容发布记录的管理接口：查可预发布的平台、把确认稿提交预发布、分页查询和删除本地发布记录
 *
 * 负责：
 * - 接收「内容优化记录」页预发布弹窗和「发布记录」页的请求，交给 ContentPublishBusiness 处理
 * - 记录请求与响应的记录 ID、平台、状态、正文长度和数量等摘要日志，不记录正文
 * - 发布记录的状态不允许当前操作时（如仍在执行，ContentPublishBusiness 抛出 IllegalStateException）返回 409 并带原因
 *
 * 核心入口：
 * - listConfiguredPlatforms()：GET /content/publish/platforms，打开预发布弹窗时调用
 * - prePublish(...)：POST /content/publish/{id}/pre-publish，用户确认最终稿和平台后调用
 * - listContentPublishRecords(...)：GET /content/publish/list，「发布记录」页分页加载时调用
 * - listContentPublishTitles()：GET /content/publish/titles，「发布记录」页的文章下拉框加载时调用
 * - deleteContentPublishRecord(...)：DELETE /content/publish/detail/{id}，「发布记录」页删除一条记录时调用
 * - processingRecord(...)：上述操作抛出 IllegalStateException 时由 Spring 调用
 *
 * 约束：
 * - 只管理本地发布记录，不删除平台上的草稿或文章
 *
 * 不负责：
 * - 内容优化记录（ContentOptimizationController）
 * - 建立待预发布记录的规则（ContentPublishBusiness）；到各平台创建草稿由后台执行器 ContentPrePublishWorker 逐条完成
 * </pre>
 */
@RestController
@Slf4j
@RequestMapping("content/publish")
public class ContentPublishMgmtController {

    @Resource
    private ContentPublishBusiness publishBusiness;

    /**
     * 查询已接入发布策略的平台选项，供「内容优化记录」页面的预发布弹窗使用。
     * 只返回代码已实现发布的平台，不检测登录状态，弹窗里的平台预发布时仍可能因未登录失败。
     *
     * @return 平台类型及中文名，按枚举顺序排列
     */
    @GetMapping("/platforms")
    public List<PublicationPlatformOption> listConfiguredPlatforms() {
        return publishBusiness.listConfiguredPlatforms();
    }

    /**
     * 用户确认最终稿与平台后创建草稿；重复选择已有发布记录不会重复提交。
     *
     * @param id 内容记录 ID
     * @param request 确认稿和目标平台列表
     * @return 该内容的全部平台发布记录
     */
    @PostMapping("{id}/pre-publish")
    public List<ContentPublishRecord> prePublish(@PathVariable("id") long id,
                                                 @RequestBody PrePublishContentRequest request) {
        log.info("创建平台草稿 request optimizationRecordId={} platforms={} contentLength={}",
                id, request.platformTypes(), request.publicationContent() == null ? 0 : request.publicationContent().length());
        List<ContentPublishRecord> records = publishBusiness.prePublish(id, request.publicationTitle(),
                request.publicationContent(), request.platformTypes());
        log.info("创建平台草稿 response optimizationRecordId={} records={}", id,
                records.stream().map(record -> record.getPlatformType() + ":" + record.getPublishStatus()).toList());
        return records;
    }

    /**
     * 发布记录列表（分页）查询，可按文章筛选，状态以本地发布表为准。
     *
     * @param page 从零开始的页码
     * @param size 每页条数
     * @param contentOptimizationRecordId 文章（内容优化记录）ID，可为空
     * @return 当前页记录及总数
     */
    @GetMapping("list")
    public PageResponse<ContentPublishRecord> listContentPublishRecords(
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            @RequestParam(value = "contentOptimizationRecordId", required = false) Long contentOptimizationRecordId) {
        log.info("查询内容发布记录列表 request page={} size={} contentOptimizationRecordId={}",
                page, size, contentOptimizationRecordId);
        PageResponse<ContentPublishRecord> records = publishBusiness.listContentPublishRecords(page, size,
                contentOptimizationRecordId);
        log.info("查询内容发布记录列表 response total={} itemCount={}", records.total(), records.items().size());
        return records;
    }

    /**
     * 列出有发布记录的文章标题及其全拼、首字母，供发布记录页下拉框按汉字或拼音模糊搜索。
     *
     * @return 每篇文章一项，最新的文章在前
     */
    @GetMapping("titles")
    public List<ContentPublishTitleOption> listContentPublishTitles() {
        return publishBusiness.listContentPublishTitles();
    }

    /**
     * 删除一条非执行中的本地发布记录，保留平台侧内容。
     *
     * @param id 发布记录 ID
     */
    @DeleteMapping("detail/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteContentPublishRecord(@PathVariable("id") long id) {
        log.info("删除内容发布记录 request publishRecordId={}", id);
        publishBusiness.deleteContentPublishRecord(id);
        log.info("删除内容发布记录 response publishRecordId={} httpStatus=204", id);
    }

    /** 平台任务仍在执行时返回 409，提示用户先核对结果。 */
    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail processingRecord(IllegalStateException exception) {
        log.warn("内容发布接口 response httpStatus=409 errorType={}", exception.getClass().getSimpleName());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }
}
