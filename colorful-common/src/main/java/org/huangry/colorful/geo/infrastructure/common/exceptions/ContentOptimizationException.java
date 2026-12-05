package org.huangry.colorful.geo.infrastructure.common.exceptions;

/**
 * <pre>
 * 内容优化没拿到可用优化稿时抛出的异常：调用大模型失败，或模型返回了空正文
 *
 * 负责：
 * - 由 ContentOptimizeService 抛出：模型调用失败时以下层 LLMClientException 作为 cause，返回空正文时不带 cause
 *
 * 约束：
 * - 消息由内容优化服务写死，不拼接远端响应或模型原文，接口和 MCP 工具可以直接展示
 * - 输入不满足优化条件（正文为空、关键词堆砌、事实增强缺参考资料）不用本异常，抛 IllegalArgumentException，接口返回 400
 *
 * 不负责：
 * - 转成接口响应（ContentOptimizationController 返回 502，按 cause 区分连接失败与超时）
 * </pre>
 *
 * @author huangry
 */
public class ContentOptimizationException extends RuntimeException {

    public ContentOptimizationException(String message) {
        super(message);
    }

    public ContentOptimizationException(String message, Throwable cause) {
        super(message, cause);
    }
}
