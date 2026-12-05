package org.huangry.colorful.geo.mcp.presentation;

import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.diagnosis.application.DiagnosisPlanBusiness;
import org.huangry.colorful.geo.diagnosis.application.model.DiagnosisQuestion;
import org.huangry.colorful.geo.diagnosis.application.model.GenerateDiagnosisQuestionsRequest;
import org.huangry.colorful.geo.diagnosis.application.model.LocalizeDiagnosisQuestionsRequest;
import org.huangry.colorful.geo.diagnosis.application.model.SaveDiagnosisPlanRequest;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * <pre>
 * 诊断方案模块开放给 agent 的 MCP 工具：查方案，按项目生成、按地域改写候选问题，保存方案
 *
 * 负责：
 * - list_diagnosis_plans、get_diagnosis_plan：与诊断方案页同一条查询
 * - generate_diagnosis_questions、localize_diagnosis_questions：与方案编辑器的“生成候选”同一套制题，结果不保存
 * - save_diagnosis_plan：与方案编辑器的“保存”同一个保存；不带方案 ID 新建，带方案 ID 整份覆盖
 *
 * 核心入口：
 * - listTools()：McpServerConfig 启动时收集
 *
 * 约束：
 * - 制题两项会调用大模型，有费用、耗时长；工具说明里写明，由 agent 和用户决定是否调用
 * - 保存按整份覆盖标注为破坏性：修改时没提交的问题和渠道会被删掉；已执行的任务冻结了当时的方案，不受影响
 *
 * 不负责：
 * - 参数、数量、地域长度、渠道可用、非品牌题不含品牌名等校验与制题、保存（DiagnosisPlanBusiness，校验失败不调用模型、不写库）
 * </pre>
 */
@Component
public class DiagnosisPlanMcpTools implements McpToolProvider {
    private static final List<String> INTENTS = Arrays.stream(DiagnosisQuestion.Intent.values()).map(Enum::name).toList();
    private static final List<String> BRAND_SCOPES = Arrays.stream(DiagnosisQuestion.BrandScope.values()).map(Enum::name).toList();
    private static final List<String> SOURCES = Arrays.stream(DiagnosisQuestion.Source.values()).map(Enum::name).toList();
    /** 问题字段的说明，生成、改写两个工具共用。 */
    private static final String QUESTION_FIELDS = "intent 是提问目的（RECOMMENDATION 求推荐、PROBLEM_SOLVING 解决问题、COMPARISON 比较、"
            + "PURCHASE 购买、TECHNICAL 技术细节、AWARENESS 了解行业），brandScope 是品牌范围（NON_BRAND 不提品牌、BRAND 问本品牌、COMPARISON 竞品比较）";

    @Resource
    private DiagnosisPlanBusiness diagnosisPlanBusiness;
    @Resource
    private McpToolSupport toolSupport;

    /** @return 诊断方案模块的工具 */
    @Override
    public List<McpStatelessServerFeatures.SyncToolSpecification> listTools() {
        return List.of(
                toolSupport.tool("list_diagnosis_plans",
                        "按名称关键词分页查询诊断方案。诊断方案是一组要拿去问各个 AI 大模型的问题，加上被测的模型渠道，"
                                + "用来诊断品牌在 AI 回答里的可见度。返回方案 ID、名称、所属项目 ID 与名称、重复执行次数、更新时间。",
                        McpToolSchema.object()
                                .optionalString("keyword", "方案名称关键词，模糊匹配；不填返回全部方案", 200)
                                .paging(),
                        arguments -> diagnosisPlanBusiness.listPlans(arguments.optionalString("keyword"),
                                arguments.page(), arguments.pageSize())),
                toolSupport.tool("get_diagnosis_plan",
                        "查看一个诊断方案：全部问题（问题文本、来源、提问目的、品牌范围、语言、地域）、被测模型渠道的 ID 和重复执行次数。",
                        McpToolSchema.object().requiredId("planId", "诊断方案 ID，从 list_diagnosis_plans 取得"),
                        arguments -> diagnosisPlanBusiness.getPlan(arguments.requiredId("planId"))),
                toolSupport.tool("generate_diagnosis_questions",
                        "按项目资料生成一套“母题”：真实用户会向 AI 提出的问题，多数不提品牌。结果不保存、不带地域，"
                                + "要再用 localize_diagnosis_questions 按每个地域改写，才成为可用的候选问题。"
                                + "返回问题列表，每项有 text、intent、brandScope；" + QUESTION_FIELDS + "。"
                                + "会调用一次大模型，数量越多越慢，可能要几分钟。",
                        McpToolSchema.object()
                                .requiredId("projectId", "项目 ID，项目资料作为制题背景，从 list_projects 取得")
                                .requiredInteger("count", "母题数量，1 到 100", 1, 100)
                                .requiredString("language", "母题用的语言，如“中文”“英语”", 100)
                                .requiredStringArray("regions", "之后要改写到的地域，如“中国”“美国”“东南亚”；母题要在这些地域都成立。"
                                        + "同一地域要测多种语言时可重复填写", 50, 50)
                                .optionalString("channelCode", "制题用的模型渠道编码；不填按优先级选已启用的渠道", 100),
                        arguments -> diagnosisPlanBusiness.generateQuestions(new GenerateDiagnosisQuestionsRequest(
                                arguments.requiredId("projectId"), arguments.optionalString("channelCode"),
                                arguments.requiredInt("count"), arguments.requiredString("language"),
                                arguments.optionalStringList("regions")))),
                toolSupport.tool("localize_diagnosis_questions",
                        "把一批母题改写成某个地域的用户会怎么问，结果不保存。每个地域调用一次，返回与母题一一对应的候选问题，"
                                + "带本次的地域与语言。会调用一次大模型，可能要一两分钟。",
                        McpToolSchema.object()
                                .requiredId("projectId", "项目 ID，项目资料作为改写背景")
                                .requiredString("region", "目标地域，如“美国”“东南亚”，最多 50 字", 50)
                                .optionalString("language", "改写后的问题语言；不填用该地域的常用语言", 100)
                                .requiredObjectArray("questions", "要改写的母题，1 到 100 个；" + QUESTION_FIELDS, 100,
                                        McpToolSchema.object()
                                                .requiredString("text", "问题文本，最多 2000 字", 2000)
                                                .requiredEnum("intent", "提问目的", INTENTS)
                                                .requiredEnum("brandScope", "品牌范围", BRAND_SCOPES))
                                .optionalString("channelCode", "制题用的模型渠道编码；不填按优先级选已启用的渠道", 100),
                        arguments -> diagnosisPlanBusiness.localizeQuestions(new LocalizeDiagnosisQuestionsRequest(
                                arguments.requiredId("projectId"), arguments.optionalString("channelCode"),
                                arguments.requiredString("region"), arguments.optionalString("language"),
                                arguments.optionalObjectList("questions", DiagnosisQuestion.class,
                                        "每项需要 text（问题文本）、intent、brandScope，取值见工具说明")))),
                toolSupport.writeTool("save_diagnosis_plan",
                        "保存诊断方案。不带 planId 时新建；带 planId 时整份覆盖该方案：问题和测试渠道以本次提交为准，没提交的会被删掉，"
                                + "修改前先用 get_diagnosis_plan 取回完整内容再改。已执行过的诊断任务冻结了当时的方案，不受影响。"
                                + "规则：1 到 500 个问题且不重复；不提品牌的问题（NON_BRAND）不能出现项目名称或别名，"
                                + "问本品牌（BRAND）和竞品比较（COMPARISON）的问题必须提到项目名称或别名；1 到 20 个已启用的测试渠道；"
                                + "每题重复执行 1 到 10 次。保存不调用大模型；之后用 start_diagnosis_task 发起诊断。返回保存后的方案。",
                        McpToolSchema.object()
                                .optionalId("planId", "要覆盖的诊断方案 ID；不填为新建")
                                .requiredString("name", "方案名称", 200)
                                .requiredId("projectId", "所属项目 ID，从 list_projects 取得")
                                .requiredInteger("repeatCount", "每个问题在每个渠道上重复问几次，1 到 10；次数越多结果越稳、费用越高", 1, 10)
                                .requiredIdArray("channelIds", "测试渠道（被诊断的 AI 模型）ID，1 到 20 个，必须是已启用的渠道；"
                                        + "可从已有方案 get_diagnosis_plan 的 channelIds 取得", 20)
                                .requiredObjectArray("questions", "问题，1 到 500 个，顺序即展示顺序；" + QUESTION_FIELDS
                                        + "；source 是来源（MANUAL 人工、GENERATED 模型生成）", 500,
                                        McpToolSchema.object()
                                                .requiredString("text", "问题文本，最多 2000 字", 2000)
                                                .requiredEnum("source", "来源", SOURCES)
                                                .requiredEnum("intent", "提问目的", INTENTS)
                                                .requiredEnum("brandScope", "品牌范围", BRAND_SCOPES)
                                                .requiredString("language", "问题语言，如“中文”", 100)
                                                .optionalString("region", "问题面向的地域，如“美国”；不填为不分地域", 50)),
                        true,
                        arguments -> diagnosisPlanBusiness.savePlan(arguments.optionalId("planId"), new SaveDiagnosisPlanRequest(
                                arguments.requiredString("name"), arguments.requiredId("projectId"), arguments.requiredInt("repeatCount"),
                                arguments.optionalIdList("channelIds"),
                                arguments.optionalObjectList("questions", DiagnosisQuestion.class,
                                        "每项需要 text、source、intent、brandScope、language，可选 region，取值见工具说明")))));
    }
}
