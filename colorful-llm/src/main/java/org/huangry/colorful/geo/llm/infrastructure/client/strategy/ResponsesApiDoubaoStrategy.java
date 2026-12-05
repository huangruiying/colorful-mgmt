package org.huangry.colorful.geo.llm.infrastructure.client.strategy;

import org.huangry.colorful.geo.llm.infrastructure.client.model.LLMQueryRequest;
import org.huangry.colorful.geo.llm.infrastructure.repository.entity.GeoLlmChannelEntity;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.List;

/**
 * 豆包 Responses 问答策略：流式读取回答，请求要求联网时指定豆包搜索来源并要求必须调用。
 * 搜索在服务端执行，不在应用侧执行搜索或拼接搜索资料。
 * 渠道选择由路由器负责，HTTP 超时及连接资源由共用客户端管理。
 */
@Component
public class ResponsesApiDoubaoStrategy extends AbstractResponsesApiStrategy {
    /**
     * 声明配置页面展示的策略名称。
     * @return 豆包
     */
    @Override
    public String displayName() {
        return "豆包";
    }

    /**
     * 声明火山方舟控制台的 API Key 管理页，供配置页面引导获取密钥。
     * @return 火山方舟控制台 API Key 管理页地址
     */
    @Override
    public String apiKeyConsoleUrl() {
        return "https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey";
    }

    /**
     * 在协议基础请求上维护当前策略的参数：联网与否都流式读取。
     * @param request 当前问题
     * @param channel 渠道配置
     * @return 本次调用的完整请求体
     */
    @Override
    protected Map<String, Object> buildRequestBody(LLMQueryRequest request, GeoLlmChannelEntity channel) {
        Map<String, Object> body = super.buildRequestBody(request, channel);
        // 联网搜索时耗时较长，持续读取事件；不联网时沿用同一读取方式，完成事件仍通过父类解析并保存完整回答。
        body.put("stream", true);
        return body;
    }

    /**
     * 挂载豆包搜索来源并要求必须调用，保证诊断结果均为联网回答；只在请求要求联网时由父类调用。
     * @param body 已含基础字段的请求体
     */
    @Override
    protected void addWebSearchParams(Map<String, Object> body) {
        body.put("tools", List.of(Map.of("type", "web_search", "sources", List.of("doubao"))));
        body.put("tool_choice", "required");
    }
}
