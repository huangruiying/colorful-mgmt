package org.huangry.colorful.geo.presentation.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.application.content.ContentOptimizationBusiness;
import org.huangry.colorful.geo.application.content.ContentPublishBusiness;
import org.huangry.colorful.geo.application.content.model.CreateContentOptimizationRecordRequest;
import org.huangry.colorful.geo.domain.model.ContentOptimizationReference;
import org.huangry.colorful.geo.domain.model.ContentPublishRecord;
import org.huangry.colorful.geo.infrastructure.common.enums.ContentOptimizationStrategy;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <pre>
 * 内容投放模块开放给 agent 的 MCP 工具：查内容优化记录、可发布平台和发布记录，优化一篇文章
 *
 * 负责：
 * - list_optimized_contents、get_optimized_content：与内容优化记录页同一条查询
 * - list_publish_platforms、list_publish_records：与发布记录页同一条查询；发布记录列表去掉发布正文，每页 20 条带正文会有十几万字
 * - optimize_content：与内容优化页“新建优化”同一个用例，调用一次大模型后保存为一条内容优化记录
 *
 * 核心入口：
 * - listTools()：McpServerConfig 启动时收集
 *
 * 约束：
 * - 在外部平台建草稿放第二批（2026-12-03 用户确认），删除发布记录不做成工具
 * - 可选策略不含只用于论文对照的策略（目前是“关键词堆砌”，按枚举的 isComparisonOnly 判断），业务也会拒绝
 *
 * 不负责：
 * - 分页校验与查询、标题与偏好长度、策略与参考资料搭配的校验和优化（ContentOptimizationBusiness 与领域优化服务）
 * </pre>
 */
@Component
public class ContentMcpTools implements McpToolProvider {
    /** 可选的优化策略及中文名，写进入参格式和工具说明。 */
    private static final Map<String, String> STRATEGIES = strategies();

    @Resource
    private ContentOptimizationBusiness contentOptimizationBusiness;
    @Resource
    private ContentPublishBusiness contentPublishBusiness;
    @Resource
    private McpToolSupport toolSupport;

    /** @return 内容投放模块的只读工具 */
    @Override
    public List<McpStatelessServerFeatures.SyncToolSpecification> listTools() {
        return List.of(
                toolSupport.tool("list_optimized_contents",
                        "分页查询内容优化记录（按 GEO 策略优化过的文章），最新的在前。返回记录 ID、标题、已建的发布记录数和创建时间。",
                        McpToolSchema.object().paging(),
                        arguments -> contentOptimizationBusiness.listContentOptimizationRecords(arguments.page(), arguments.pageSize())),
                toolSupport.tool("get_optimized_content",
                        "查看一条内容优化记录：标题、原文、优化后正文、优化偏好、采用的策略、提醒与引用，以及这篇文章在各平台的发布记录。",
                        McpToolSchema.object().requiredId("contentId", "内容优化记录 ID，从 list_optimized_contents 取得"),
                        arguments -> contentOptimizationBusiness.getContentOptimizationRecord(arguments.requiredId("contentId"))),
                toolSupport.tool("list_publish_platforms",
                        "列出已接入、可以投放内容的平台（平台标识和中文名）。平台是否已登录用 list_platform_login_statuses 查。",
                        McpToolSchema.object(),
                        arguments -> contentPublishBusiness.listConfiguredPlatforms()),
                toolSupport.tool("list_publish_records",
                        "分页查询文章在各平台的发布记录，最新的在前：平台、发布标题、发布状态、平台草稿或文章地址、失败原因，状态以本地记录为准。"
                                + "不含发布正文；正文用 get_optimized_content 查看。",
                        McpToolSchema.object()
                                .optionalId("contentId", "只看这篇文章（内容优化记录 ID）的发布记录；不填看全部")
                                .paging(),
                        arguments -> withoutPublicationContent(contentPublishBusiness.listContentPublishRecords(
                                arguments.page(), arguments.pageSize(), arguments.optionalId("contentId")))),
                toolSupport.writeTool("optimize_content",
                        "按 GEO 策略优化一篇文章，让它更容易被 AI 搜索引用：调用一次大模型改写正文，成功后保存为一条内容优化记录并返回"
                                + "（含原文、优化后正文、采用的策略和提醒）。有费用，通常要几十秒。不发布到任何平台。"
                                + "策略：" + describeStrategies() + "。不填策略时用“易于理解”和“流畅度优化”。"
                                + "选了统计信息补充、引用来源、引文增加中的任一项时，必须提供参考资料。",
                        McpToolSchema.object()
                                .requiredString("title", "文章标题", 200)
                                .requiredText("content", "待优化的正文")
                                .optionalString("optimizationPreference", "优化偏好，如目标读者、语气、要强调的点；不填不限", 1000)
                                .optionalEnumArray("strategies", "要用的优化策略，可多选；不填用默认策略", List.copyOf(STRATEGIES.keySet()))
                                .optionalObjectArray("references", "参考资料，模型只能引用这里给出的事实、数据和原文", 20,
                                        McpToolSchema.object()
                                                .requiredString("title", "资料标题", 500)
                                                .requiredString("url", "资料链接", 2048)
                                                .requiredText("excerpt", "资料里可引用的原文摘录")),
                        false,
                        arguments -> contentOptimizationBusiness.optimizeAndSave(new CreateContentOptimizationRecordRequest(
                                arguments.requiredString("title"), arguments.requiredString("content"),
                                arguments.optionalString("optimizationPreference"),
                                arguments.optionalObjectList("strategies", ContentOptimizationStrategy.class, "策略取值见工具说明"),
                                arguments.optionalObjectList("references", ContentOptimizationReference.class,
                                        "每项需要 title、url、excerpt，且都不能为空")))));
    }

    /** @return 工具说明里的策略清单，如“AUTHORITY 权威性优化……” */
    private static String describeStrategies() {
        StringBuilder text = new StringBuilder();
        STRATEGIES.forEach((name, meaning) -> text.append(text.isEmpty() ? "" : "；").append(name).append(" ").append(meaning));
        return text.toString();
    }

    /** @return 可选策略及中文名，按枚举顺序，去掉只用于论文对照、业务会拒绝的策略 */
    private static Map<String, String> strategies() {
        Map<String, String> strategies = new LinkedHashMap<>();
        for (ContentOptimizationStrategy strategy : ContentOptimizationStrategy.values()) {
            if (!strategy.isComparisonOnly()) {
                strategies.put(strategy.name(), strategy.getDisplayName());
            }
        }
        return strategies;
    }

    /**
     * 去掉每条发布记录的正文，其余字段原样保留。
     *
     * @param page 发布记录当前页
     * @return 不含正文的当前页，分页信息不变
     */
    private PageResponse<ContentPublishRecord> withoutPublicationContent(PageResponse<ContentPublishRecord> page) {
        List<ContentPublishRecord> items = page.items().stream().map(record -> ContentPublishRecord.builder()
                .id(record.getId())
                .contentOptimizationRecordId(record.getContentOptimizationRecordId())
                .platformType(record.getPlatformType())
                .publicationTitle(record.getPublicationTitle())
                .publishStatus(record.getPublishStatus())
                .remoteContentId(record.getRemoteContentId())
                .draftUrl(record.getDraftUrl())
                .publishedUrl(record.getPublishedUrl())
                .failureReason(record.getFailureReason())
                .createdAt(record.getCreatedAt())
                .updatedAt(record.getUpdatedAt())
                .build()).toList();
        return new PageResponse<>(items, page.total(), page.page(), page.size());
    }
}
