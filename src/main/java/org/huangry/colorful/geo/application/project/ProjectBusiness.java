package org.huangry.colorful.geo.application.project;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.application.project.model.CreateProjectRequest;
import org.huangry.colorful.geo.application.project.model.ProjectProfileSuggestionResponse;
import org.huangry.colorful.geo.application.project.model.SuggestProjectProfileRequest;
import org.huangry.colorful.geo.domain.model.ProjectProfileSuggestion;
import org.huangry.colorful.geo.domain.service.project.ProjectProfileSuggestService;
import org.huangry.colorful.geo.infrastructure.repository.entity.GeoProjectInfoEntity;
import org.huangry.colorful.geo.application.project.model.ProjectInfoResponse;
import org.huangry.colorful.geo.infrastructure.common.model.PageQuery;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
import org.huangry.colorful.geo.domain.service.project.GeoProjectInfoService;
import org.springframework.stereotype.Service;

/**
 * <pre>
 * 项目档案的应用用例：创建、列表、删除项目，以及智能创建时按名称和官网推荐其余资料
 *
 * 负责：
 * - 把创建请求转换为项目资料，交给项目领域服务校验保存；接口输出显式转换
 * - 项目列表分页查询，列表和总数用同一名称条件
 * - 智能推荐：先校验官网地址，再交给推荐服务调用模型
 *
 * 核心入口：
 * - createProject(...)：项目列表页「创建项目」「智能创建」两个窗口提交时调用
 * - listProjects(...)：项目列表页分页查询
 * - deleteProject(...)：项目列表页删除项目
 * - suggestProjectProfile(...)：「智能创建」窗口点「智能推荐」时调用
 *
 * 不负责：
 * - 资料校验规则与删除范围（GeoProjectInfoService）
 * - 调用模型与整理候选（ProjectProfileSuggestService）
 * </pre>
 */
@Service
public class ProjectBusiness {
    @Resource
    private GeoProjectInfoService projectService;
    @Resource
    private ProjectProfileSuggestService profileSuggestService;

    /** 将创建请求转换为基础档案并保存，不允许输入覆盖数据库 ID 或时间。 */
    public ProjectInfoResponse createProject(CreateProjectRequest request) {
        // 转换页面输入，系统字段没有对应的请求属性。
        GeoProjectInfoEntity project = new GeoProjectInfoEntity();
        project.setName(request.getName());
        project.setWebsiteUrl(request.getWebsiteUrl());
        project.setIndustry(request.getIndustry());
        project.setCoreFeatures(request.getCoreFeatures());
        project.setTargetAudience(request.getTargetAudience());
        project.setAliases(request.getAliases());
        project.setCompetitors(request.getCompetitors());
        project.setTargetMarket(request.getTargetMarket());
        project.setTargetLanguage(request.getTargetLanguage());
        project.setSellingPoints(request.getSellingPoints());
        project.setPricing(request.getPricing());
        project.setKeywords(request.getKeywords());
        // 交由领域校验与持久化，返回可关联的项目 ID。
        return toResponse(projectService.createProject(project));
    }

    /**
     * 项目列表分页查询，可按名称筛选。
     *
     * @param keyword 项目名称关键词，可为空
     * @param page 从零开始的页码
     * @param size 每页条数，上限 100
     * @return 当前页项目及总数
     */
    public PageResponse<ProjectInfoResponse> listProjects(String keyword, int page, int size) {
        // 分页参数和关键词越界直接拒绝，避免无界加载基础档案
        var pageQuery = new PageQuery(page, size, keyword);

        // 列表和总数使用相同名称条件
        var items = projectService.listProjects(pageQuery).stream()
            .map(this::toResponse)
            .toList();
        long total = projectService.countProjects(pageQuery.keyword());
        return pageQuery.toResponse(items, total);
    }

    /**
     * 删除项目及其全部诊断方案、任务、诊断结果、报告和回答分析，执行中的任务和报告一并删除。
     *
     * @param projectId 项目 ID
     * @throws java.util.NoSuchElementException 项目不存在
     */
    public void deleteProject(long projectId) {
        projectService.deleteProject(projectId);
    }

    /**
     * 智能创建：按项目名称和官网地址推荐项目档案其余字段的候选，不保存；每次调用一次模型。
     *
     * @param request 项目名称与官网地址
     * @return 十个字段的候选，单个字段可能为空数组
     * @throws IllegalArgumentException 名称或官网地址不合法，此时不调用模型
     * @throws org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException 模型调用失败或返回格式不符合要求
     */
    public ProjectProfileSuggestionResponse suggestProjectProfile(SuggestProjectProfileRequest request) {
        // 1. 官网地址沿用创建项目的校验，不合法时不调用模型
        String websiteUrl = request.getWebsiteUrl() == null ? null : request.getWebsiteUrl().strip();
        projectService.validateProjectWebsiteUrl(websiteUrl);
        // 2. 交给推荐服务调用模型，名称在推荐服务里校验
        ProjectProfileSuggestion suggestion = profileSuggestService.suggestProfile(request.getName(), websiteUrl);
        // 3. 转成接口输出
        return toSuggestionResponse(suggestion);
    }

    /** 显式转换推荐候选的接口字段。 */
    private ProjectProfileSuggestionResponse toSuggestionResponse(ProjectProfileSuggestion suggestion) {
        var response = new ProjectProfileSuggestionResponse();
        response.setIndustry(suggestion.industry());
        response.setCoreFeatures(suggestion.coreFeatures());
        response.setTargetAudience(suggestion.targetAudience());
        response.setAliases(suggestion.aliases());
        response.setCompetitors(suggestion.competitors());
        response.setTargetMarket(suggestion.targetMarket());
        response.setTargetLanguage(suggestion.targetLanguage());
        response.setSellingPoints(suggestion.sellingPoints());
        response.setPricing(suggestion.pricing());
        response.setKeywords(suggestion.keywords());
        return response;
    }

    /** 显式转换接口字段，持久化实体只在内部流转。 */
    private ProjectInfoResponse toResponse(GeoProjectInfoEntity entity) {
        var response = new ProjectInfoResponse();
        response.setId(entity.getId());
        response.setName(entity.getName());
        response.setWebsiteUrl(entity.getWebsiteUrl());
        response.setIndustry(entity.getIndustry());
        response.setCoreFeatures(entity.getCoreFeatures());
        response.setTargetAudience(entity.getTargetAudience());
        response.setAliases(entity.getAliases());
        response.setCompetitors(entity.getCompetitors());
        response.setTargetMarket(entity.getTargetMarket());
        response.setTargetLanguage(entity.getTargetLanguage());
        response.setSellingPoints(entity.getSellingPoints());
        response.setPricing(entity.getPricing());
        response.setKeywords(entity.getKeywords());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        return response;
    }
}
