package org.huangry.colorful.geo.domain.service.optimize;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.domain.model.ContentOptimizationReference;
import org.huangry.colorful.geo.domain.model.ContentOptimizationRequest;
import org.huangry.colorful.geo.domain.model.ContentOptimizationResult;
import org.huangry.colorful.geo.domain.service.prompt.GeoPromptTemplateService;
import org.huangry.colorful.geo.domain.service.prompt.PromptTemplateRenderer;
import org.huangry.colorful.geo.infrastructure.client.llm.LLMClient;
import org.huangry.colorful.geo.infrastructure.client.llm.model.LLMResponse;
import org.huangry.colorful.geo.infrastructure.common.enums.ContentOptimizationStrategy;
import org.huangry.colorful.geo.infrastructure.common.enums.PromptTemplateKey;
import org.huangry.colorful.geo.infrastructure.common.exceptions.ContentOptimizationException;
import org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * <pre>
 * 内容优化的领域服务：按 GEO 论文策略把一篇待发布正文交给大模型改写一次，返回优化稿、实际策略、发布前提示和引用
 *
 * 负责：
 * - 校验优化条件：正文非空、不用仅供论文对照的关键词堆砌、统计/来源/引文类策略必须带参考资料
 * - 取「提示词管理」里正文优化提示词的当前版本，按变量名填入优化偏好、策略说明、参考资料和正文
 * - 调用一次大模型（不联网），只透传通道返回的结构化引用
 *
 * 核心入口：
 * - optimizeContent(...)：ContentOptimizationBusiness 在页面「优化并保存」和 MCP 工具 optimize_content 时调用
 *
 * 约束：
 * - 不满足优化条件时抛 IllegalArgumentException，不调用模型，接口返回 400
 * - 模型调用失败或返回空正文时抛 ContentOptimizationException，不重试，接口返回 502
 * - 提示词未配置时抛 NoSuchElementException，不调用模型、不回退代码内置文字
 * - 事实增强只能用调用方提供的参考资料；没有参考资料时提示词禁止新增统计、来源和引文
 *
 * 不负责：
 * - 联网检索、事实核验和内容发布
 * - 保存优化记录（ContentOptimizationBusiness、ContentOptimizationRecordService）
 * </pre>
 *
 * @author huangry
 */
@Service
public class ContentOptimizeService {

    private static final List<ContentOptimizationStrategy> DEFAULT_STRATEGIES = List.of(
            ContentOptimizationStrategy.EASY_TO_UNDERSTAND,
            ContentOptimizationStrategy.FLUENCY_OPTIMIZATION);

    @Resource
    private LLMClient llmClient;
    @Resource
    private GeoPromptTemplateService geoPromptTemplateService;

    /**
     * 按指定 GEO 策略优化内容。
     *
     * <p>缺少正文、使用仅对照策略或在事实增强时未提供参考资料，都会拒绝调用大模型，
     * 以避免产生无法验证的发布内容。</p>
     *
     * @param request 内容优化请求
     * @return 优化结果、实际策略、发布提示与结构化引用
     * @throws IllegalArgumentException 请求不满足优化条件（正文为空、关键词堆砌、事实增强缺参考资料），此时不调用模型
     * @throws ContentOptimizationException 大模型调用失败或未返回内容，原因写在消息里，不含远端原文
     * @throws NoSuchElementException 正文优化提示词未配置，此时不调用模型
     */
    public ContentOptimizationResult optimizeContent(ContentOptimizationRequest request) {
        // 1. 先校验正文和策略边界，阻止无证据的事实增强请求进入模型调用。
        validateOptimizationRequest(request);
        List<ContentOptimizationStrategy> strategies = resolveOptimizationStrategies(request.strategies());
        validateReferenceRequirement(strategies, request.references());

        // 2. 将正文、优化偏好、策略和允许使用的证据范围一起交给既有大模型通道。
        LLMResponse response = invokeContentOptimizationModel(request, strategies);
        // 空正文不能当优化成功保存，与调用失败一样按模型失败处理
        if (response.getContent().isBlank()) {
            throw new ContentOptimizationException("大模型未返回优化后的内容");
        }

        // 3. 仅透传通道明确返回的结构化引用，不从正文猜测或伪造引用链接。
        return new ContentOptimizationResult(response.getContent(), strategies, buildWarnings(strategies), response.getCitations());
    }

    /**
     * 校验请求是否具备开始内容优化的最小条件。
     *
     * @param request 内容优化请求
     * @throws IllegalArgumentException 请求或正文为空
     */
    private void validateOptimizationRequest(ContentOptimizationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("内容优化请求不能为空");
        }
        if (request.content() == null || request.content().isBlank()) {
            throw new IllegalArgumentException("待优化正文不能为空");
        }
    }

    /**
     * 解析调用方请求的策略并移除重复项。
     *
     * <p>未指定策略时使用不新增事实的默认组合；关键词堆砌仅保留为论文实验对照，禁止生成发布内容。</p>
     *
     * @param requestedStrategies 调用方策略
     * @return 保持调用方顺序的待执行策略
     * @throws IllegalArgumentException 请求了仅供论文对照的关键词堆砌
     */
    private List<ContentOptimizationStrategy> resolveOptimizationStrategies(
            List<ContentOptimizationStrategy> requestedStrategies) {
        List<ContentOptimizationStrategy> strategies = requestedStrategies.isEmpty()
                ? DEFAULT_STRATEGIES
                : List.copyOf(new LinkedHashSet<>(requestedStrategies));
        if (strategies.stream().anyMatch(ContentOptimizationStrategy::isComparisonOnly)) {
            throw new IllegalArgumentException("关键词堆砌仅用于论文实验对照，不能用于发布内容优化");
        }
        return strategies;
    }

    /**
     * 校验事实增强策略是否有明确、可核验的证据输入。
     *
     * @param strategies 待执行策略
     * @param references 调用方允许使用的参考资料
     * @throws IllegalArgumentException 统计、来源或引文类策略没有参考资料
     */
    private void validateReferenceRequirement(
            List<ContentOptimizationStrategy> strategies, List<ContentOptimizationReference> references) {
        boolean requiresReference = strategies.stream().anyMatch(ContentOptimizationStrategy::requiresReference);
        if (requiresReference && references.isEmpty()) {
            throw new IllegalArgumentException("统计、来源或引文优化必须提供可核验的参考资料");
        }
    }

    /**
     * 取正文优化提示词的当前版本填入材料，调用既有大模型服务完成一次受约束的内容改写。
     *
     * @param request 内容优化请求
     * @param strategies 已校验的策略
     * @return 大模型标准响应
     * @throws NoSuchElementException 正文优化提示词未配置，此时不调用模型
     */
    private LLMResponse invokeContentOptimizationModel(
            ContentOptimizationRequest request, List<ContentOptimizationStrategy> strategies) {
        // 先取当前版本的提示词，未配置时直接报错，不产生模型费用
        String template = geoPromptTemplateService.getCurrentTemplate(PromptTemplateKey.CONTENT_OPTIMIZATION).getContent();
        // 再调用模型；通道失败转为内容优化失败并保留原因，不重试
        try {
            return llmClient.query(buildOptimizationPrompt(template, request, strategies));
        } catch (LLMClientException exception) {
            throw new ContentOptimizationException("内容优化调用大模型失败", exception);
        }
    }

    /**
     * 构建限制事实来源的 GEO 内容优化提示词：把优化偏好、策略说明、参考资料和正文填进模板，正文与参考资料先转义尖括号。
     *
     * @param template 正文优化提示词模板，取自提示词管理的当前版本
     * @param request 内容优化请求
     * @param strategies 已校验的策略
     * @return 单轮大模型查询文本
     */
    private String buildOptimizationPrompt(String template,
            ContentOptimizationRequest request, List<ContentOptimizationStrategy> strategies) {
        String strategyInstructions = strategies.stream()
                .map(strategy -> "- " + strategy.getDisplayName() + "：" + strategy.getInstruction())
                .collect(Collectors.joining("\n"));
        // 没有参考资料时明确禁止新增事实，替代证据块，避免模型自行补充无法核验的数据
        String referenceContext = request.references().isEmpty()
                ? "未提供参考资料；不得新增统计、来源、引文或其他原文不存在的事实。"
                : buildReferenceContext(request.references());
        // 取值与模板变量一一对应（见 PromptTemplateKey.CONTENT_OPTIMIZATION）
        return PromptTemplateRenderer.render(template, Map.of(
                "optimizationPreference", normalizeOptimizationPreference(request.optimizationPreference()),
                "strategies", strategyInstructions,
                "references", referenceContext,
                "content", escapePromptMaterial(request.content())));
    }

    /**
     * 将参考资料整理为模型可追溯的证据上下文。
     *
     * @param references 调用方允许使用的参考资料
     * @return 含标题、链接与摘录的证据文本
     */
    private String buildReferenceContext(List<ContentOptimizationReference> references) {
        return references.stream()
                .map(reference -> "标题：" + escapePromptMaterial(reference.title())
                        + "\n链接：" + escapePromptMaterial(reference.url())
                        + "\n摘录：" + escapePromptMaterial(reference.excerpt()))
                .collect(Collectors.joining("\n\n"));
    }

    /**
     * 转义输入材料中的标签字符，避免正文或参考资料提前结束提示词边界。
     *
     * @param material 调用方提供的待处理材料
     * @return 可安全嵌入提示词边界的材料文本
     */
    private String escapePromptMaterial(String material) {
        return material.replace("<", "&lt;").replace(">", "&gt;");
    }

    /**
     * 规范化可选优化偏好，避免空值直接出现在提示词中。
     *
     * @param optimizationPreference 调用方描述的优化方向或表达偏好
     * @return 可展示的优化偏好文本
     */
    private String normalizeOptimizationPreference(String optimizationPreference) {
        return optimizationPreference == null || optimizationPreference.isBlank()
                ? "未指定" : optimizationPreference.trim();
    }

    /**
     * 生成需要由应用层展示给发布流程的风险提示。
     *
     * @param strategies 实际执行的策略
     * @return 发布前提示列表
     */
    private List<String> buildWarnings(List<ContentOptimizationStrategy> strategies) {
        Set<String> warnings = new LinkedHashSet<>();
        if (strategies.stream().anyMatch(ContentOptimizationStrategy::requiresReference)) {
            warnings.add("请在发布前确认正文中的统计、来源和引文仍与提供的参考资料一致。");
        }
        warnings.add("内容优化不会替代人工事实核验和发布审核。");
        return List.copyOf(warnings);
    }
}
