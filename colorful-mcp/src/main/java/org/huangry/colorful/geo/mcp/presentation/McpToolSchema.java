package org.huangry.colorful.geo.mcp.presentation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <pre>
 * 一个 MCP 工具的入参格式（JSON Schema 的 object）构造器
 *
 * 负责：
 * - 按参数逐个写出类型、说明、取值范围、可选值和是否必填，生成工具注册时要的入参格式
 * - 对象数组的每一项也用本构造器描述
 *
 * 核心入口：
 * - object() 开始，链式调用各参数方法，McpToolSupport.tool(...) 注册时调用 toSchema()
 *
 * 约束：
 * - 说明是写给 agent 看的，要写清含义、单位和不填时的行为；agent 按它选参数
 * - SDK 在调用工具前会按这里的格式校验参数，缺必填、类型或范围不对时直接返回错误，不进入业务
 * </pre>
 */
public final class McpToolSchema {
	/**
	 * 列表类工具不填每页条数时的默认值，与后台列表页一致。
	 */
	static final int DEFAULT_PAGE_SIZE = 20;

	private final Map<String, Object> properties = new LinkedHashMap<>();
	private final List<String> required = new ArrayList<>();

	private McpToolSchema() {
	}

	/**
	 * @return 没有参数的入参格式，再链式添加参数
	 */
	public static McpToolSchema object() {
		return new McpToolSchema();
	}

	/**
	 * 添加一个必填的文本参数。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明
	 * @param maxLength   最大长度
	 * @return 本构造器
	 */
	public McpToolSchema requiredString(String name, String description, int maxLength) {
		return add(name, true, Map.of("type", "string", "description", description, "minLength", 1, "maxLength", maxLength));
	}

	/**
	 * 添加一个必填的长文本参数（如文章正文），不在入参格式里限制长度，由业务校验。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明
	 * @return 本构造器
	 */
	public McpToolSchema requiredText(String name, String description) {
		return add(name, true, Map.of("type", "string", "description", description, "minLength", 1));
	}

	/**
	 * 添加一个可不填的文本参数。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明
	 * @param maxLength   最大长度
	 * @return 本构造器
	 */
	public McpToolSchema optionalString(String name, String description, int maxLength) {
		return add(name, false, Map.of("type", "string", "description", description, "maxLength", maxLength));
	}

	/**
	 * 添加一个必填的记录 ID 参数（正整数）。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明，写明是哪种记录、从哪个工具取得
	 * @return 本构造器
	 */
	public McpToolSchema requiredId(String name, String description) {
		return add(name, true, Map.of("type", "integer", "description", description, "minimum", 1));
	}

	/**
	 * 添加一个可不填的记录 ID 参数（正整数），通常用作筛选条件。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明，包括不填时的含义
	 * @return 本构造器
	 */
	public McpToolSchema optionalId(String name, String description) {
		return add(name, false, Map.of("type", "integer", "description", description, "minimum", 1));
	}

	/**
	 * 添加一个必填的整数参数。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明
	 * @param minimum     最小值（含）
	 * @param maximum     最大值（含）
	 * @return 本构造器
	 */
	public McpToolSchema requiredInteger(String name, String description, int minimum, int maximum) {
		return add(name, true, Map.of("type", "integer", "description", description, "minimum", minimum, "maximum", maximum));
	}

	/**
	 * 添加一个可不填的整数参数；默认值只写进说明，由工具在不填时自己取用。
	 *
	 * @param name         参数名
	 * @param description  写给 agent 的说明，包括不填时的默认值
	 * @param minimum      最小值（含）
	 * @param maximum      最大值（含）
	 * @param defaultValue 不填时的默认值
	 * @return 本构造器
	 */
	public McpToolSchema optionalInteger(String name, String description, int minimum, int maximum, int defaultValue) {
		return add(name, false, Map.of("type", "integer", "description", description,
				"minimum", minimum, "maximum", maximum, "default", defaultValue));
	}

	/**
	 * 添加一个可不填的是否参数；默认值只写进说明，由工具在不填时自己取用。
	 *
	 * @param name         参数名
	 * @param description  写给 agent 的说明，包括不填时的默认值
	 * @param defaultValue 不填时的默认值
	 * @return 本构造器
	 */
	public McpToolSchema optionalBoolean(String name, String description, boolean defaultValue) {
		return add(name, false, Map.of("type", "boolean", "description", description, "default", defaultValue));
	}

	/**
	 * 添加一个可选值固定的必填文本参数。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明，逐个解释各可选值
	 * @param values      可选值
	 * @return 本构造器
	 */
	public McpToolSchema requiredEnum(String name, String description, List<String> values) {
		return add(name, true, Map.of("type", "string", "description", description, "enum", List.copyOf(values)));
	}

	/**
	 * 添加一个可选值固定的可不填文本参数，通常用作状态筛选。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明，逐个解释各可选值和不填时的含义
	 * @param values      可选值
	 * @return 本构造器
	 */
	public McpToolSchema optionalEnum(String name, String description, List<String> values) {
		return add(name, false, Map.of("type", "string", "description", description, "enum", List.copyOf(values)));
	}

	/**
	 * 添加一个可不填、每项取固定可选值的文本数组参数。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明，逐个解释各可选值和不填时的含义
	 * @param values      每项的可选值
	 * @return 本构造器
	 */
	public McpToolSchema optionalEnumArray(String name, String description, List<String> values) {
		return add(name, false, Map.of("type", "array", "description", description,
				"items", Map.of("type", "string", "enum", List.copyOf(values))));
	}

	/**
	 * 添加一个必填的文本数组参数，至少一项。
	 *
	 * @param name          参数名
	 * @param description   写给 agent 的说明
	 * @param maxItems      最多几项
	 * @param itemMaxLength 每项最大长度
	 * @return 本构造器
	 */
	public McpToolSchema requiredStringArray(String name, String description, int maxItems, int itemMaxLength) {
		return add(name, true, Map.of("type", "array", "description", description, "minItems", 1, "maxItems", maxItems,
				"items", Map.of("type", "string", "minLength", 1, "maxLength", itemMaxLength)));
	}

	/**
	 * 添加一个可不填的文本数组参数。
	 *
	 * @param name          参数名
	 * @param description   写给 agent 的说明，包括不填时的含义
	 * @param maxItems      最多几项
	 * @param itemMaxLength 每项最大长度
	 * @return 本构造器
	 */
	public McpToolSchema optionalStringArray(String name, String description, int maxItems, int itemMaxLength) {
		return add(name, false, Map.of("type", "array", "description", description, "maxItems", maxItems,
				"items", Map.of("type", "string", "minLength", 1, "maxLength", itemMaxLength)));
	}

	/**
	 * 添加一个必填的记录 ID 数组参数，至少一项。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明，写明是哪种记录、从哪里取得
	 * @param maxItems    最多几项
	 * @return 本构造器
	 */
	public McpToolSchema requiredIdArray(String name, String description, int maxItems) {
		return add(name, true, Map.of("type", "array", "description", description, "minItems", 1, "maxItems", maxItems,
				"items", Map.of("type", "integer", "minimum", 1)));
	}

	/**
	 * 添加一个可不填的对象数组参数；每项的字段用另一个构造器描述。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明，包括不填时的含义
	 * @param maxItems    最多几项
	 * @param item        每一项的格式
	 * @return 本构造器
	 */
	public McpToolSchema optionalObjectArray(String name, String description, int maxItems, McpToolSchema item) {
		return add(name, false, Map.of("type", "array", "description", description, "maxItems", maxItems,
				"items", item.toSchema()));
	}

	/**
	 * 添加一个必填的对象数组参数，至少一项；每项的字段用另一个构造器描述。
	 *
	 * @param name        参数名
	 * @param description 写给 agent 的说明
	 * @param maxItems    最多几项
	 * @param item        每一项的格式
	 * @return 本构造器
	 */
	public McpToolSchema requiredObjectArray(String name, String description, int maxItems, McpToolSchema item) {
		return add(name, true, Map.of("type", "array", "description", description, "minItems", 1, "maxItems", maxItems,
				"items", item.toSchema()));
	}

	/**
	 * 添加分页参数 page、size，与后台列表接口一致：页码从 0 开始，每页 1 到 100 条，不填为 20 条。
	 *
	 * @return 本构造器
	 */
	public McpToolSchema paging() {
		optionalInteger("page", "页码，从 0 开始；不填为 0", 0, Integer.MAX_VALUE, 0);
		return optionalInteger("size", "每页条数，1 到 100；不填为 " + DEFAULT_PAGE_SIZE, 1, 100, DEFAULT_PAGE_SIZE);
	}

	/**
	 * @return 工具注册时要的入参格式
	 */
	Map<String, Object> toSchema() {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "object");
		schema.put("properties", new LinkedHashMap<>(properties));
		if (! required.isEmpty()) {
			schema.put("required", List.copyOf(required));
		}
		return schema;
	}

	/**
	 * 记下一个参数的格式。
	 *
	 * @param name       参数名
	 * @param isRequired 是否必填
	 * @param property   参数格式
	 * @return 本构造器
	 */
	private McpToolSchema add(String name, boolean isRequired, Map<String, Object> property) {
		properties.put(name, property);
		if (isRequired) {
			required.add(name);
		}
		return this;
	}
}
