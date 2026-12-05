package org.huangry.colorful.geo.presentation.controller;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.application.project.ProjectBusiness;
import org.huangry.colorful.geo.application.project.ProjectDeletionBusiness;
import org.huangry.colorful.geo.application.project.model.CreateProjectRequest;
import org.huangry.colorful.geo.application.project.model.ProjectInfoResponse;
import org.huangry.colorful.geo.application.project.model.ProjectProfileSuggestionResponse;
import org.huangry.colorful.geo.application.project.model.SuggestProjectProfileRequest;
import org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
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

/**
 * <pre>
 * 项目管理接口：创建、分页查询、删除项目，以及智能创建时按名称和官网推荐其余资料
 *
 * 负责：
 * - POST /projects 创建基础档案，GET /projects 分页查询，DELETE /projects/{id} 删除项目及其全部诊断数据
 * - POST /projects/profile-suggestions 推荐资料候选，不保存
 * - 推荐时模型调用失败的提示：按异常链分出连接、超时、格式三类，返回 502，不透出远程响应或模型原文
 *
 * 核心入口：
 * - createProject(...)：项目列表页「创建项目」「智能创建」两个窗口提交时调用
 * - listProjects(...)、deleteProject(...)：项目列表页查询与删除
 * - suggestProjectProfile(...)：「智能创建」窗口点「智能推荐」时调用
 *
 * 不负责：
 * - 资料校验、推荐与保存（ProjectBusiness 及其调用的领域服务）
 * - 删除项目时连带删除诊断数据的顺序与事务（ProjectDeletionBusiness）
 * - 监测或分析任务
 * </pre>
 */
@RestController
@RequestMapping("projects")
@Slf4j
public class MgmtProjectInfoController {
    @Resource
    private ProjectBusiness projectBusiness;
    /** 删除项目要连带删除诊断数据，由单独的应用用例负责。 */
    @Resource
    private ProjectDeletionBusiness projectDeletionBusiness;

    /** 创建项目并返回包含项目 ID 的档案；业务资料不写入日志。 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectInfoResponse createProject(@RequestBody CreateProjectRequest request) {
        ProjectInfoResponse project = projectBusiness.createProject(request);
        log.info("创建项目完成 projectId={}", project.getId());
        return project;
    }

    /**
     * 智能创建：按项目名称和官网地址推荐项目档案其余字段的候选，不保存；每次调用一次模型，业务资料不写入日志。
     *
     * @param request 项目名称与官网地址
     * @return 十个字段的候选，单个字段可能为空数组
     */
    @PostMapping("profile-suggestions")
    public ProjectProfileSuggestionResponse suggestProjectProfile(@RequestBody SuggestProjectProfileRequest request) {
        ProjectProfileSuggestionResponse suggestion = projectBusiness.suggestProjectProfile(request);
        log.info("项目资料推荐完成");
        return suggestion;
    }

    /**
     * 项目列表分页查询，可按名称筛选。
     *
     * @param keyword 项目名称关键词，可为空
     * @param page 从零开始的页码，默认 0
     * @param size 每页条数，默认 20
     * @return 当前页项目及总数
     */
    @GetMapping
    public PageResponse<ProjectInfoResponse> listProjects(@RequestParam(value = "keyword", required = false) String keyword,
                                        @RequestParam(value = "page", defaultValue = "0") int page,
                                        @RequestParam(value = "size", defaultValue = "20") int size) {
        return projectBusiness.listProjects(keyword, page, size);
    }

    /**
     * 删除项目及其全部诊断方案、任务、诊断结果、报告和回答分析，执行中的任务和报告一并删除。
     *
     * @param id 项目 ID
     */
    @DeleteMapping("{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProject(@PathVariable("id") long id) {
        projectDeletionBusiness.deleteProject(id);
    }

    /**
     * 推荐资料时模型调用失败的提示；本控制器只有推荐会调用模型。不透出远程响应、凭据或模型生成原文。
     *
     * @param exception 模型调用或推荐结果解析异常
     * @return 502 及分类后的原因，页面保留已填的名称和官网
     */
    @ExceptionHandler(LLMClientException.class)
    public ProblemDetail suggestionFailed(LLMClientException exception) {
        // 按异常链识别连接、超时与格式错误；其余（含没有可用渠道）用通用提示
        String reason = "模型调用失败，请检查模型列表里优先级最高的已启用渠道，或稍后重试";
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof javax.net.ssl.SSLException || cause instanceof java.net.ConnectException) {
                reason = "无法连接模型网关，请检查网关地址、证书及网络连接";
                break;
            }
            if (cause instanceof java.net.SocketTimeoutException || cause instanceof java.net.http.HttpTimeoutException) {
                reason = "模型响应超时，请稍后重试或检查服务的统一 HTTP 超时配置";
                break;
            }
            if (cause instanceof com.alibaba.fastjson.JSONException || cause instanceof IllegalArgumentException) {
                reason = "模型返回的推荐格式不符合要求，请重试；多次失败可在模型列表调大该渠道的输出 token 上限";
                break;
            }
        }
        log.warn("项目资料推荐失败 reason={} exception={}", reason, exception.getClass().getSimpleName());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, reason);
    }
}
