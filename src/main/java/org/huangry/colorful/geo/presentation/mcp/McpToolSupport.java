package org.huangry.colorful.geo.presentation.mcp;

import com.alibaba.fastjson.JSONException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.infrastructure.common.exceptions.ContentOptimizationException;
import org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLException;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Function;

/**
 * <pre>
 * 所有 MCP 工具共用的创建与调用包装：注册工具，调用时读参数、调业务、把结果写成 JSON 文本，并统一转换异常、记日志
 *
 * 负责：
 * - 用名称、说明、入参格式和处理函数创建工具，并标注只读或会写数据，agent 客户端据此决定是否先请用户确认
 * - 调用成功：结果用 Spring 的 ObjectMapper 写成 JSON 文本，和页面接口返回的格式一致
 * - 参数错误（含内容优化被拒）、记录不存在：返回错误结果，带业务写的中文原因，agent 可据此改参数重试
 * - 内容优化没拿到优化稿（ContentOptimizationException，模型调用失败或返回空正文）：原样返回内容优化服务写死的原因，不含远端原文
 * - 模型调用失败：按连接、超时、格式归成固定提示，不回传远端响应或模型原文
 * - 其他异常：只返回固定提示，原因和堆栈留在日志
 * - 每次调用记一条日志：工具名、令牌名称、参数名、耗时
 *
 * 核心入口：
 * - tool(...)：各模块创建只读工具时调用
 * - writeTool(...)：各模块创建写工具时调用
 *
 * 约束：
 * - 不把异常原文交给 SDK：SDK 默认会把未捕获异常的原文作为错误返回给 agent（2026-12-03 实测，连数据库地址都会带出去）
 * - 日志只记参数名，不记参数值，避免把文章正文等业务内容写进日志
 *
 * 不负责：
 * - 参数类型和范围校验（SDK 按工具的入参格式先校验，见 McpToolSchema）
 * - 令牌校验（McpTokenAuthenticationFilter）
 * </pre>
 */
@Component
@Slf4j
public class McpToolSupport {
	/**
	 * 未预期异常时给 agent 的固定提示，不带任何内部信息。
	 */
	static final String INTERNAL_ERROR_MESSAGE = "服务内部错误，请稍后重试；持续失败请联系管理员查看服务日志";

	/**
	 * Spring 的 JSON 配置，工具结果和页面接口返回的格式一致。
	 */
	@Resource
	private ObjectMapper objectMapper;

	/**
	 * 创建一个只读工具：不新增、不修改、不删除本系统的数据，标注为只读，agent 客户端可以免确认调用。
	 *
	 * @param name        工具名，全部模块中唯一，用小写和下划线
	 * @param description 写给 agent 的说明：做什么、返回什么、和其他工具的关系；会调用大模型的要写明费用和耗时
	 * @param inputSchema 入参格式
	 * @param handler     处理函数，只调用一次 Business，返回值写成 JSON 文本
	 * @return 可注册到 MCP 服务的工具
	 */
	public McpStatelessServerFeatures.SyncToolSpecification tool(String name, String description, McpToolSchema inputSchema,
	                                                             Function<McpToolArguments, Object> handler) {
		return buildTool(name, description, inputSchema,
				McpSchema.ToolAnnotations.builder().readOnlyHint(true).destructiveHint(false).build(), handler);
	}

	/**
	 * 创建一个写工具：会新增或修改本系统的数据，标注为非只读，agent 客户端据此在调用前请用户确认。
	 *
	 * @param name        工具名，全部模块中唯一，用小写和下划线
	 * @param description 写给 agent 的说明：做什么、改什么、会不会触发大模型调用和费用
	 * @param inputSchema 入参格式
	 * @param destructive 是否会覆盖或清除已有数据（如整份覆盖方案、替换报告内容），是则标注为破坏性
	 * @param handler     处理函数，只调用一次 Business，返回值写成 JSON 文本
	 * @return 可注册到 MCP 服务的工具
	 */
	public McpStatelessServerFeatures.SyncToolSpecification writeTool(String name, String description, McpToolSchema inputSchema,
	                                                                  boolean destructive, Function<McpToolArguments, Object> handler) {
		return buildTool(name, description, inputSchema,
				McpSchema.ToolAnnotations.builder().readOnlyHint(false).destructiveHint(destructive).build(), handler);
	}

	/**
	 * 创建一个 MCP 工具，由工具定义和调用处理两部分组成；tool 和 writeTool 只是标注不同，都调用这里。
	 * <p>工具定义（名称、说明、入参格式、标注）是 agent 查工具清单时看到的内容。调用处理在 agent 调用工具时执行：
	 * 处理函数由 callTool 包住，异常转换和调用日志都在 callTool 里统一处理，各模块的处理函数不用自己 catch。</p>
	 * <p>这里只创建、不注册：各模块的 listTools 返回这些工具，由 McpServerConfig 在启动时统一注册到 MCP 服务。</p>
	 *
	 * @param name        工具名，也会写进调用日志
	 * @param description 写给 agent 的说明
	 * @param inputSchema 入参格式，转成 JSON Schema 放进工具定义
	 * @param annotations 只读、破坏性标注，由 tool 或 writeTool 决定
	 * @param handler     各模块的处理函数：读参数、调用一次 Business、返回结果
	 * @return 包含定义和调用处理的工具，供各模块的 listTools 返回
	 */
	private McpStatelessServerFeatures.SyncToolSpecification buildTool(String name, String description, McpToolSchema inputSchema,
	                                                                   McpSchema.ToolAnnotations annotations,
	                                                                   Function<McpToolArguments, Object> handler) {
		// 1. 工具定义：agent 查工具清单时看到的名称、说明、入参格式和标注
		McpSchema.Tool tool = McpSchema.Tool.builder(name, inputSchema.toSchema()).description(description)
				.annotations(annotations).build();
		// 2. 调用处理：agent 调用时经 callTool 执行，统一转换异常、记日志
		return McpStatelessServerFeatures.SyncToolSpecification.builder()
				.tool(tool)
				.callHandler((context, request) -> callTool(name, context, request, handler))
				.build();
	}

	/**
	 * 调用一次工具：执行业务，结果写成 JSON 文本；业务拒绝返回中文原因，其他异常只返回固定提示。
	 *
	 * @param toolName 工具名
	 * @param context  本次请求的上下文，带令牌名称
	 * @param request  agent 的调用请求
	 * @param handler  工具的处理函数
	 * @return 调用结果，失败时 isError 为 true
	 */
	private McpSchema.CallToolResult callTool(String toolName, McpTransportContext context, McpSchema.CallToolRequest request,
	                                          Function<McpToolArguments, Object> handler) {
		long started = System.nanoTime();
		Map<String, Object> arguments = request.arguments() == null ? Map.of() : request.arguments();
		Object tokenName = context.get(McpTokenAuthenticationFilter.TOKEN_NAME_ATTRIBUTE);
		try {
			// 1. 执行业务，结果按页面接口同样的 JSON 写成文本
			String resultJson = writeResult(handler.apply(new McpToolArguments(arguments, objectMapper)));
			log.info("MCP 工具调用成功 tool={} token={} argumentNames={} costMs={}",
					toolName, tokenName, arguments.keySet(), elapsedMillis(started));
			return McpSchema.CallToolResult.builder().addTextContent(resultJson).isError(false).build();
		} catch (IllegalArgumentException | NoSuchElementException | ContentOptimizationException exception) {
			// 2. 参数错误（含内容优化被拒）、记录不存在、内容优化没拿到优化稿：原因都是业务写死的中文、不带内部信息，原样交给 agent
			log.warn("MCP 工具调用被拒绝 tool={} token={} argumentNames={} reason={} costMs={}",
					toolName, tokenName, arguments.keySet(), exception.getMessage(), elapsedMillis(started));
			return errorResult(exception.getMessage());
		} catch (LLMClientException exception) {
			// 3. 模型调用失败：按异常链分成连接、超时、格式三类给固定提示，不回传远端响应或模型原文
			String reason = describeModelFailure(exception);
			log.warn("MCP 工具调用模型失败 tool={} token={} reason={} exceptionType={} costMs={}",
					toolName, tokenName, reason, exception.getClass().getSimpleName(), elapsedMillis(started));
			return errorResult(reason);
		} catch (RuntimeException exception) {
			// 4. 其他异常可能带数据库地址等内部信息，只返回固定提示，原因和堆栈留在日志
			log.error("MCP 工具调用失败 tool={} token={} argumentNames={} costMs={}",
					toolName, tokenName, arguments.keySet(), elapsedMillis(started), exception);
			return errorResult(INTERNAL_ERROR_MESSAGE);
		}
	}

	/**
	 * 把业务结果写成 JSON 文本。
	 *
	 * @param result 业务结果
	 * @return JSON 文本
	 * @throws UncheckedIOException 结果无法写成 JSON，按未预期异常处理
	 */
	private String writeResult(Object result) {
		try {
			return objectMapper.writeValueAsString(result);
		} catch (JsonProcessingException exception) {
			throw new UncheckedIOException("工具结果无法写成 JSON", exception);
		}
	}

	/**
	 * 把模型调用失败归成 agent 能理解的固定原因，口径与项目、方案接口的模型失败提示一致。
	 *
	 * @param exception 模型调用异常
	 * @return 连接失败、超时、返回格式不对或通用失败的提示
	 */
	private String describeModelFailure(LLMClientException exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof SSLException || cause instanceof ConnectException) {
				return "无法连接模型网关，请稍后重试；持续失败请联系管理员检查模型渠道配置";
			}
			if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
				return "模型响应超时，请稍后重试或减少本次生成的数量";
			}
			if (cause instanceof JSONException || cause instanceof IllegalArgumentException) {
				return "模型返回的内容格式不符合要求，请重试";
			}
		}
		return "模型调用失败，请稍后重试；持续失败请联系管理员检查模型渠道配置";
	}

	/**
	 * @param message 给 agent 看的原因
	 * @return 标记为失败的调用结果
	 */
	private McpSchema.CallToolResult errorResult(String message) {
		return McpSchema.CallToolResult.builder().addTextContent(message).isError(true).build();
	}

	/**
	 * @param started 开始时的纳秒时间
	 * @return 到现在经过的毫秒数
	 */
	private long elapsedMillis(long started) {
		return (System.nanoTime() - started) / 1_000_000;
	}
}
