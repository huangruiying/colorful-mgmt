package org.huangry.colorful.geo.presentation.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.application.project.ProjectBusiness;
import org.huangry.colorful.geo.application.project.model.CreateProjectRequest;
import org.huangry.colorful.geo.application.project.model.SuggestProjectProfileRequest;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * <pre>
 * 项目档案模块开放给 agent 的 MCP 工具
 *
 * 负责：
 * - list_projects：按名称关键词分页查询项目档案，与项目列表页同一条查询
 * - suggest_project_profile：按名称和官网让模型推荐其余资料的候选，不保存，与智能创建窗口同一个推荐
 * - create_project：新建项目档案，与项目列表页「+ 创建项目」同一个保存
 *
 * 核心入口：
 * - listTools()：McpServerConfig 启动时收集
 *
 * 约束：
 * - 删除项目不做成工具（不可恢复，agent 误调代价大）；导出项目不做成工具（带全部诊断数据，动辄几 MB，是迁移用的）
 *
 * 不负责：
 * - 分页、各字段必填与长度、官网地址的校验与保存（ProjectBusiness，校验失败抛 IllegalArgumentException，由 McpToolSupport 转成错误结果）
 * </pre>
 */
@Component
public class ProjectMcpTools implements McpToolProvider {
    @Resource
    private ProjectBusiness projectBusiness;
    @Resource
    private McpToolSupport toolSupport;

    /** @return 项目档案模块的工具 */
    @Override
    public List<McpStatelessServerFeatures.SyncToolSpecification> listTools() {
        return List.of(
                toolSupport.tool("list_projects",
                        "按名称关键词分页查询项目档案（要做 AI 搜索可见度诊断和内容运营的品牌或产品）。"
                                + "返回 items（项目 ID、名称、官网、行业、核心功能、目标用户、别名、竞品、目标市场、目标语言、卖点、价格、关键词）"
                                + "和 total（符合条件的总数）。其他工具需要的项目 ID 从这里取得。",
                        McpToolSchema.object()
                                .optionalString("keyword", "项目名称关键词，模糊匹配；不填返回全部项目", 200)
                                .paging(),
                        arguments -> projectBusiness.listProjects(arguments.optionalString("keyword"),
                                arguments.page(), arguments.pageSize())),
                toolSupport.tool("suggest_project_profile",
                        "按项目名称和官网地址，让大模型推荐项目档案其余资料的候选：行业、核心功能、目标用户、别名、竞品、目标市场、"
                                + "目标语言、卖点、价格、关键词，每项是一组候选。只是推荐、不保存，内容未经核实，要给用户挑选。"
                                + "会调用一次大模型（不联网），通常要几十秒，可能超过一分钟。",
                        McpToolSchema.object()
                                .requiredString("name", "项目或产品名称", 200)
                                .requiredString("websiteUrl", "官网或资料地址，http 或 https 开头；只作为资料交给模型，服务端不抓取网页", 2048),
                        arguments -> projectBusiness.suggestProjectProfile(suggestRequest(arguments))),
                toolSupport.writeTool("create_project",
                        "新建一个项目档案（要做诊断和内容运营的品牌或产品），返回含项目 ID 的档案。资料会用于制题、判定回答和写报告，"
                                + "应先和用户确认；可以先用 suggest_project_profile 推荐候选、请用户挑选。不调用大模型。",
                        McpToolSchema.object()
                                .requiredString("name", "项目或产品名称", 200)
                                .requiredString("websiteUrl", "官网或资料地址，http 或 https 开头", 2048)
                                .requiredString("industry", "行业或品类", 200)
                                .requiredString("coreFeatures", "核心功能，多条用换行分隔", 5000)
                                .requiredString("targetAudience", "目标用户群体及其需求，多条用换行分隔", 5000)
                                .optionalStringArray("aliases", "别名、简称、中英文名，不含项目名称本身；判定回答是否提到本品牌时会用到", 50, 200)
                                .optionalStringArray("competitors", "主要竞品的品牌名", 50, 200)
                                .optionalString("targetMarket", "目标市场（国家或地区），多个用顿号分隔", 200)
                                .optionalString("targetLanguage", "目标语言，多个用顿号分隔", 100)
                                .optionalString("sellingPoints", "核心卖点，多条用换行分隔", 5000)
                                .optionalString("pricing", "价格或收费方式", 2000)
                                .optionalStringArray("keywords", "用户可能向 AI 提出的问题或关键词", 50, 200),
                        false,
                        arguments -> projectBusiness.createProject(createRequest(arguments))));
    }

    /**
     * @param arguments agent 传来的名称和官网
     * @return 推荐资料的请求
     */
    private SuggestProjectProfileRequest suggestRequest(McpToolArguments arguments) {
        SuggestProjectProfileRequest request = new SuggestProjectProfileRequest();
        request.setName(arguments.requiredString("name"));
        request.setWebsiteUrl(arguments.requiredString("websiteUrl"));
        return request;
    }

    /**
     * @param arguments agent 传来的项目资料
     * @return 新建项目的请求，各字段逐个显式赋值
     */
    private CreateProjectRequest createRequest(McpToolArguments arguments) {
        CreateProjectRequest request = new CreateProjectRequest();
        request.setName(arguments.requiredString("name"));
        request.setWebsiteUrl(arguments.requiredString("websiteUrl"));
        request.setIndustry(arguments.requiredString("industry"));
        request.setCoreFeatures(arguments.requiredString("coreFeatures"));
        request.setTargetAudience(arguments.requiredString("targetAudience"));
        request.setAliases(arguments.optionalStringList("aliases"));
        request.setCompetitors(arguments.optionalStringList("competitors"));
        request.setTargetMarket(arguments.optionalString("targetMarket"));
        request.setTargetLanguage(arguments.optionalString("targetLanguage"));
        request.setSellingPoints(arguments.optionalString("sellingPoints"));
        request.setPricing(arguments.optionalString("pricing"));
        request.setKeywords(arguments.optionalStringList("keywords"));
        return request;
    }
}
