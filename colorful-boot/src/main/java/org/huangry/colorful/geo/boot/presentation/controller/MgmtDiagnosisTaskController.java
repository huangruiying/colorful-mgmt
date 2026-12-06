package org.huangry.colorful.geo.boot.presentation.controller;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.diagnosis.application.DiagnosisTaskBusiness;
import org.huangry.colorful.geo.diagnosis.application.model.CreateDiagnosisTaskRequest;
import org.huangry.colorful.geo.diagnosis.application.model.DiagnosisTaskResponse;
import org.huangry.colorful.geo.common.model.PageResponse;
import org.huangry.colorful.geo.common.exceptions.llm.LLMClientException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;

/**
 * <pre>
 * 诊断任务的管理接口：发起诊断任务、重置失败的任务，查询任务及其诊断结果
 *
 * 负责：
 * - POST /diagnosis/tasks 发起任务，POST /diagnosis/tasks/{id}/restart 重置失败或部分失败的任务
 * - GET /diagnosis/tasks 分页查询任务，GET /diagnosis/tasks/{id} 查看冻结配置与进度
 * - GET /diagnosis/tasks/{id}/results 分页查询诊断结果，GET /diagnosis/tasks/{id}/results/{resultId} 查看一条完整回答
 * - 渠道不可用返回 400，数据库或快照异常返回 500；都用固定提示，不回传远程异常、SQL 或内部数据
 *
 * 核心入口：
 * - createTask(...)、restartTask(...)：「诊断任务」页发起、重试任务时调用
 * - listTasks(...)、getTask(...)、listTaskResults(...)、getTaskResult(...)：「诊断任务」页和「诊断报告」页加载列表、详情和回答时调用
 * - channelInvalid(...)、storageFailed(...)：上述操作抛出对应异常时由 Spring 调用
 *
 * 约束：
 * - 发起和重置都立即返回，不在接口里调用模型；诊断由后台执行器完成，关闭页面不影响执行
 *
 * 不负责：
 * - 冻结方案与任务状态规则（DiagnosisTaskBusiness 及其调用的领域服务）
 * - 调用被测模型并保存回答（后台执行器 DiagnosisTaskWorker）
 * </pre>
 */
@RestController
@RequestMapping("/diagnosis/tasks")
public class MgmtDiagnosisTaskController {
    @Resource
    private DiagnosisTaskBusiness diagnosisTaskBusiness;

    /**
     * 发起或回读相同创建提交，不直接执行模型调用。
     * @param request 方案及提交标识
     * @return 已创建任务
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DiagnosisTaskResponse createTask(@RequestBody CreateDiagnosisTaskRequest request) {
        return diagnosisTaskBusiness.createTask(request);
    }

    /**
     * 重置失败或部分失败的任务：非成功的诊断结果改回待执行，成功结果保留；不创建新任务，也不在接口中直接调用模型。
     * @param id 诊断任务 ID
     * @return 重置后的任务详情
     */
    @PostMapping("/{id}/restart")
    public DiagnosisTaskResponse restartTask(@PathVariable("id") long id) {
        return diagnosisTaskBusiness.restartTask(id);
    }

    /**
     * 诊断任务列表分页查询，可按方案和状态筛选。
     * @param planId 方案 ID
     * @param status 状态
     * @param page 页码
     * @param size 每页数量
     * @return 当前页任务及总数
     */
    @GetMapping
    public PageResponse<DiagnosisTaskResponse> listTasks(
            @RequestParam(value = "planId", required = false) Long planId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return diagnosisTaskBusiness.listTasks(planId, status, page, size);
    }

    /**
     * 查看冻结配置和实时进度。
     * @param id 任务 ID
     * @return 任务详情
     */
    @GetMapping("/{id}")
    public DiagnosisTaskResponse getTask(@PathVariable("id") long id) {
        return diagnosisTaskBusiness.getTask(id);
    }

    /**
     * 诊断结果列表分页查询，可按状态和渠道筛选。
     * @param id 任务 ID
     * @param status 诊断结果状态
     * @param channelId 渠道 ID
     * @param page 页码
     * @param size 每页数量
     * @return 当前页诊断结果及总数
     */
    @GetMapping("/{id}/results")
    public PageResponse<DiagnosisTaskResponse.ResultResponse> listTaskResults(@PathVariable("id") long id,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "channelId", required = false) Long channelId,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return diagnosisTaskBusiness.listTaskResults(id, status, channelId, page, size);
    }

    /**
     * 查看一条完整回答，不允许跨任务读取。
     * @param id 任务 ID
     * @param resultId 诊断结果 ID
     * @return 回答详情
     */
    @GetMapping("/{id}/results/{resultId}")
    public DiagnosisTaskResponse.ResultResponse getTaskResult(@PathVariable("id") long id, @PathVariable("resultId") long resultId) {
        return diagnosisTaskBusiness.getTaskResult(id, resultId);
    }

    /**
     * 无效模型配置不创建任务，不回传远程异常。
     * @param exception 渠道校验失败
     * @return 配置错误
     */
    @ExceptionHandler(LLMClientException.class)
    public ProblemDetail channelInvalid(LLMClientException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "测试渠道不可用，请检查启用状态、策略、地址、模型和密钥");
    }

    /**
     * 数据库或快照异常不透传 SQL、凭据和内部数据。
     * @param exception 内部读取或持久化失败
     * @return 安全错误提示
     */
    @ExceptionHandler({DataAccessException.class, IllegalStateException.class})
    public ProblemDetail storageFailed(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "诊断任务数据暂时无法处理，请稍后重试");
    }
}
