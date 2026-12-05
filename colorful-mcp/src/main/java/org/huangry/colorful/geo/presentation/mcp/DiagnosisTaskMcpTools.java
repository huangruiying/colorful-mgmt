package org.huangry.colorful.geo.presentation.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.application.diagnosis.DiagnosisTaskBusiness;
import org.huangry.colorful.geo.application.diagnosis.model.CreateDiagnosisTaskRequest;
import org.huangry.colorful.geo.application.diagnosis.model.DiagnosisTaskResponse;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * <pre>
 * 诊断任务模块开放给 agent 的 MCP 工具：查任务列表、任务进度和诊断结果，发起诊断、重跑失败的结果
 *
 * 负责：
 * - list_diagnosis_tasks、get_diagnosis_task、list_diagnosis_task_results：与诊断任务页同一条查询
 * - start_diagnosis_task、restart_diagnosis_task：与诊断任务页的“发起诊断”“重新发起”同一个用例，立即返回，后台执行
 * - 返回任务时默认去掉冻结的方案快照：快照带全部问题，最大约 6 万字（本机数据 2026-12-03），轮询进度时用不上
 *
 * 核心入口：
 * - listTools()：McpServerConfig 启动时收集
 *
 * 约束：
 * - 发起和重跑都会让后台大量调用被测模型、产生费用，工具说明里写明调用次数的算法
 *
 * 不负责：
 * - 状态取值、分页、提交标识格式、任务状态前置条件的校验与执行（DiagnosisTaskBusiness 与后台执行器）
 * </pre>
 */
@Component
public class DiagnosisTaskMcpTools implements McpToolProvider {
    private static final List<String> TASK_STATUSES = List.of("PENDING", "RUNNING", "SUCCEEDED", "PARTIAL_FAILED", "FAILED");
    private static final List<String> RESULT_STATUSES = List.of("PENDING", "RUNNING", "SUCCEEDED", "FAILED");

    @Resource
    private DiagnosisTaskBusiness diagnosisTaskBusiness;
    @Resource
    private McpToolSupport toolSupport;

    /** @return 诊断任务模块的工具 */
    @Override
    public List<McpStatelessServerFeatures.SyncToolSpecification> listTools() {
        return List.of(
                toolSupport.tool("list_diagnosis_tasks",
                        "分页查询诊断任务，最新的在前。诊断任务是诊断方案的一轮执行：把方案里的每个问题发给每个被测模型，记录回答。"
                                + "返回任务 ID、所属方案与项目、状态、进度（总数、待执行、成功、失败）和时间。",
                        McpToolSchema.object()
                                .optionalId("planId", "只看这个诊断方案的任务；不填看全部")
                                .optionalEnum("status", "只看这个状态的任务：PENDING 待执行、RUNNING 执行中、SUCCEEDED 全部成功、"
                                        + "PARTIAL_FAILED 部分失败、FAILED 失败；不填看全部", TASK_STATUSES)
                                .paging(),
                        arguments -> diagnosisTaskBusiness.listTasks(arguments.optionalId("planId"),
                                arguments.optionalString("status"), arguments.page(), arguments.pageSize())),
                toolSupport.tool("get_diagnosis_task",
                        "查看一个诊断任务的状态与进度，含各被测模型渠道的进度。发起任务后用它查进度，直到状态不再是 PENDING 或 RUNNING。"
                                + "默认不返回冻结的方案快照（全部问题和渠道配置，可能很长）。",
                        McpToolSchema.object()
                                .requiredId("taskId", "诊断任务 ID，从 list_diagnosis_tasks 取得")
                                .optionalBoolean("includeSnapshot", "是否同时返回冻结的方案快照；不填为 false", false),
                        arguments -> withoutSnapshotUnlessRequested(diagnosisTaskBusiness.getTask(arguments.requiredId("taskId")),
                                arguments.optionalBoolean("includeSnapshot", false))),
                toolSupport.tool("list_diagnosis_task_results",
                        "分页查询一个诊断任务里的诊断结果：每条是一个问题在一个模型上的一次调用，含问题、模型、状态、耗时和失败原因。"
                                + "不含回答正文；回答的分析结论看诊断报告。",
                        McpToolSchema.object()
                                .requiredId("taskId", "诊断任务 ID")
                                .optionalEnum("status", "只看这个状态的结果：PENDING 待执行、RUNNING 执行中、SUCCEEDED 成功、FAILED 失败；"
                                        + "不填看全部", RESULT_STATUSES)
                                .optionalId("channelId", "只看这个模型渠道的结果；渠道 ID 见 get_diagnosis_task 的 channels")
                                .paging(),
                        arguments -> diagnosisTaskBusiness.listTaskResults(arguments.requiredId("taskId"),
                                arguments.optionalString("status"), arguments.optionalId("channelId"),
                                arguments.page(), arguments.pageSize())),
                toolSupport.writeTool("start_diagnosis_task",
                        "按诊断方案发起一轮诊断，立即返回任务（状态 PENDING），后台执行。后台会把方案里每个问题发给每个测试渠道、"
                                + "按重复次数各问一遍，调用次数 = 问题数 × 渠道数 × 重复次数，有费用，发起前先和用户确认。"
                                + "之后用 get_diagnosis_task 查进度，结束后用 create_diagnosis_report 生成报告。"
                                + "requestId 防重复：网络超时等情况下重试同一次发起时传同一个值，只会返回原任务；要再诊断一轮时换一个新值。",
                        McpToolSchema.object()
                                .requiredId("planId", "诊断方案 ID，从 list_diagnosis_plans 取得")
                                .requiredString("requestId", "本次发起的唯一标识，1 到 64 位字母、数字、短横线或下划线，如 UUID 去掉花括号", 64),
                        false,
                        arguments -> withoutSnapshotUnlessRequested(diagnosisTaskBusiness.createTask(new CreateDiagnosisTaskRequest(
                                arguments.requiredId("planId"), arguments.requiredString("requestId"))), false)),
                toolSupport.writeTool("restart_diagnosis_task",
                        "重新发起一个失败或部分失败的诊断任务：没有成功的诊断结果改回待执行（原来的失败记录清空），成功的保留，"
                                + "任务回到待执行，后台重新调用模型，有费用。只对状态为 FAILED 或 PARTIAL_FAILED 的任务可用。返回重置后的任务。",
                        McpToolSchema.object().requiredId("taskId", "诊断任务 ID"),
                        true,
                        arguments -> withoutSnapshotUnlessRequested(
                                diagnosisTaskBusiness.restartTask(arguments.requiredId("taskId")), false)));
    }

    /**
     * 按需去掉冻结的方案快照，其余字段原样保留。
     *
     * @param task 任务详情
     * @param includeSnapshot agent 是否要快照
     * @return 要快照时原样返回，否则快照为 null 的副本
     */
    private DiagnosisTaskResponse withoutSnapshotUnlessRequested(DiagnosisTaskResponse task, boolean includeSnapshot) {
        if (includeSnapshot) {
            return task;
        }
        return new DiagnosisTaskResponse(task.id(), task.planId(), task.planName(), task.projectId(), task.projectName(),
                task.status(), task.progress(), task.channels(), null, task.createdAt(), task.startedAt(), task.finishedAt());
    }
}
