package org.huangry.colorful.geo.boot.presentation.controller;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.llm.infrastructure.client.strategy.template.LLMStrategy;
import java.util.Map;
import org.huangry.colorful.geo.llm.application.LlmChannelBusiness;
import org.huangry.colorful.geo.boot.application.llm.LlmChannelDeletionBusiness;
import org.huangry.colorful.geo.llm.application.model.LlmChannelResponse;
import org.huangry.colorful.geo.llm.application.model.SaveLlmChannelRequest;
import org.huangry.colorful.geo.common.model.PageResponse;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import org.huangry.colorful.geo.common.enums.llm.LLMProtocolType;

/**
 * <pre>
 * 模型列表页的接口：模型渠道的创建、编辑、查询、启停和删除，以及可选调用策略的列表
 *
 * 负责：
 * - GET /llm-channels/strategies 返回实际注册的调用策略，供配置页选择
 * - POST、PUT、GET、PATCH /llm-channels 创建、编辑、查询和启停渠道
 * - DELETE /llm-channels/{id} 删除渠道
 * - 渠道编码重复时返回 409，不暴露数据库异常内容
 *
 * 核心入口：
 * - strategies()、create(...)、update(...)、get(...)、list(...)、enabled(...)、deleteChannel(...)：模型列表页操作时调用
 *
 * 约束：
 * - 不触发远程模型调用
 *
 * 不负责：
 * - 渠道的保存、查询和启停规则（LlmChannelBusiness）
 * - 删除渠道前确认没有诊断方案在用（LlmChannelDeletionBusiness）
 * </pre>
 */
@RestController
@RequestMapping("/llm-channels")
public class MgmtLlmChannelController {
    @Resource
    private LlmChannelBusiness business;

    /** 删除渠道要先确认没有诊断方案在用，由单独的应用用例负责。 */
    @Resource
    private LlmChannelDeletionBusiness deletionBusiness;

    @Resource
    private Map<String, LLMStrategy> strategies;

    /** 页面只展示 Spring 实际注册的策略，中文名称、协议和密钥获取页由策略声明。 */
    @GetMapping("/strategies")
    public List<StrategyOption> strategies() {
        return strategies.entrySet().stream().sorted(Map.Entry.comparingByKey())
            .map(entry -> new StrategyOption(entry.getKey(), entry.getValue().displayName(),
                    entry.getValue().protocolType(), entry.getValue().protocolType().getDescription(),
                    entry.getValue().apiKeyConsoleUrl())).toList();
    }

    /** 实际 Bean（保存值）、策略中文名称、协议及其展示名称、厂商 API Key 控制台地址（通用策略为 null），不携带连接或凭据。 */
    public record StrategyOption(String beanName, String displayName, LLMProtocolType protocolType,
                                 String protocolName, String apiKeyConsoleUrl) {}

    /** 创建共享渠道，返回数据库生成标识。 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LlmChannelResponse create(@RequestBody SaveLlmChannelRequest request) { return business.saveChannel(null, request); }

    /** 保存已有配置，编码不可修改。 */
    @PutMapping("/{id}")
    public LlmChannelResponse update(@PathVariable("id") long id, @RequestBody SaveLlmChannelRequest request) {
        return business.saveChannel(id, request);
    }

    /** 查询指定渠道，供配置页编辑。 */
    @GetMapping("/{id}")
    public LlmChannelResponse get(@PathVariable("id") long id) { return business.getChannel(id); }

    /**
     * 模型列表分页查询，可按名称或编码筛选。
     *
     * @param keyword 名称或编码关键词，可为空
     * @param page 从零开始的页码
     * @param size 每页条数
     * @return 当前页模型及总数
     */
    @GetMapping
    public PageResponse<LlmChannelResponse> list(@RequestParam(value="keyword", required=false) String keyword,
        @RequestParam(value="page", defaultValue="0") int page, @RequestParam(value="size", defaultValue="20") int size) {
        return business.listChannels(keyword, page, size);
    }

    /** 单独调整启用状态，避免完整配置覆盖。 */
    @PatchMapping("/{id}/enabled")
    public LlmChannelResponse enabled(@PathVariable("id") long id, @RequestBody EnabledCommand request) {
        if (request.enabled() == null) throw new IllegalArgumentException("请指定启用状态");
        return business.changeEnabled(id, request.enabled());
    }

    /**
     * 删除模型渠道；仍被诊断方案引用时返回 400，不存在时返回 404。
     *
     * @param id 模型渠道 ID
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteChannel(@PathVariable("id") long id) { deletionBusiness.deleteChannel(id); }

    /** 状态更新命令，空值不能被当成停用。 */
    public record EnabledCommand(Boolean enabled) {}

    /** 编码冲突不暴露数据库异常内容。 */
    @ExceptionHandler(DuplicateKeyException.class)
    public ProblemDetail duplicate() { return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "渠道编码已存在"); }
}
