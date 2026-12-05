package org.huangry.colorful.geo.presentation.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.application.content.ContentOptimizationBusiness;
import org.huangry.colorful.geo.application.content.model.ContentOptimizationRecordDetail;
import org.huangry.colorful.geo.application.content.model.ContentOptimizationRecordPageItem;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
import org.huangry.colorful.geo.application.content.model.CreateContentOptimizationRecordRequest;
import org.huangry.colorful.geo.domain.model.ContentOptimizationRecord;
import org.huangry.colorful.geo.infrastructure.common.exceptions.ContentOptimizationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import javax.net.ssl.SSLException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

/**
 * <pre>
 * 内容优化记录的管理接口：优化并保存内容、分页查询记录、查看单篇详情
 *
 * 负责：
 * - 接收「内容投放 → 内容优化」页面的请求，交给 ContentOptimizationBusiness 处理
 * - 记录请求与响应的长度、数量等摘要日志，不记录正文
 * - 优化失败的提示：模型调用失败或返回空正文时返回 502，按异常链分出连接失败、超时，不透出远程响应；输入被拒由全局处理返回 400
 *
 * 核心入口：
 * - optimizeAndSave(...)：POST content-optimize/optimize，页面提交原文时调用
 * - listContentOptimizationRecords(...)：GET content-optimize/list，记录列表分页加载时调用
 * - getContentOptimizationRecord(...)：GET content-optimize/detail/{id}，打开单篇详情时调用
 * - optimizationFailed(...)：优化并保存抛出 ContentOptimizationException 时由 Spring 调用
 *
 * 不负责：
 * - 平台预发布与发布记录（ContentPublishMgmtController）
 * - 优化与保存逻辑（ContentOptimizationBusiness）
 * </pre>
 */
@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("content-optimize")
public class ContentOptimizationController {

    private final ContentOptimizationBusiness optimizationBusiness;

    /**
     * 优化并保存一篇内容，供页面后续确认稿件和预发布。
     *
     * @param request 标题、原文及可选优化配置
     * @return 已入库的优化内容
     */
    @PostMapping("optimize")
    @ResponseStatus(HttpStatus.CREATED)
    public ContentOptimizationRecord optimizeAndSave(@RequestBody CreateContentOptimizationRecordRequest request) {
        log.info("创建内容优化记录 request contentLength={} strategyCount={}",
                request.content() == null ? 0 : request.content().length(),
                request.strategies() == null ? 0 : request.strategies().size());
        ContentOptimizationRecord record = optimizationBusiness.optimizeAndSave(request);
        log.info("创建内容优化记录 response recordId={}", record.getId());
        return record;
    }

    /**
     * 内容优化记录列表分页查询。
     *
     * @param page 从零开始的页码
     * @param size 每页条数
     * @return 当前页记录及总数
     */
    @GetMapping("list")
    public PageResponse<ContentOptimizationRecordPageItem> listContentOptimizationRecords(
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        log.info("查询内容优化记录列表 request page={} size={}", page, size);
        PageResponse<ContentOptimizationRecordPageItem> records = optimizationBusiness.listContentOptimizationRecords(page, size);
        log.info("查询内容优化记录列表 response total={} itemCount={}", records.total(), records.items().size());
        return records;
    }

    /**
     * 查询单篇内容的原文、优化稿和平台发布记录。
     *
     * @param id 内容记录 ID
     * @return 内容详情
     */
    @GetMapping("detail/{id}")
    public ContentOptimizationRecordDetail getContentOptimizationRecord(@PathVariable("id") long id) {
        log.info("查询内容优化记录详情 request recordId={}", id);
        ContentOptimizationRecordDetail detail = optimizationBusiness.getContentOptimizationRecord(id);
        log.info("查询内容优化记录详情 response recordId={} publishRecordCount={}",
                detail.record().getId(), detail.publishRecords().size());
        return detail;
    }

    /**
     * 内容优化没拿到可用优化稿（模型调用失败或返回空正文）时给页面的提示；输入被拒由全局处理返回 400。
     *
     * @param exception 内容优化失败异常，消息由内容优化服务写死，不含远端原文
     * @return 502 及分类后的原因，页面的优化窗口保留已填的标题和正文，可直接重试
     */
    @ExceptionHandler(ContentOptimizationException.class)
    public ProblemDetail optimizationFailed(ContentOptimizationException exception) {
        // 按异常链识别连接失败与超时；其余（没有可用渠道、远端报错、返回空正文）沿用服务写的原因，并提示检查渠道
        String reason = exception.getMessage() + "，请检查模型列表里优先级最高的已启用渠道，或稍后重试";
        for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof SSLException || cause instanceof ConnectException) {
                reason = "无法连接模型网关，请检查网关地址、证书及网络连接";
                break;
            }
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
                reason = "模型响应超时，请稍后重试；正文较长时可检查服务的统一 HTTP 超时配置";
                break;
            }
        }
        log.warn("内容优化失败 httpStatus=502 reason={}", reason);
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, reason);
    }

}
