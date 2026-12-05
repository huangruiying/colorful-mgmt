package org.huangry.colorful.geo.presentation.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

/**
 * <pre>
 * 一次 MCP 工具调用的参数读取器：按参数名取出文本、记录 ID、整数、数组，不填时用默认值
 *
 * 负责：
 * - 把 agent 传来的 JSON 参数转成业务方法要的 Java 类型；对象数组用 Spring 的 ObjectMapper 转成业务模型
 *
 * 核心入口：
 * - McpToolSupport 调用工具前创建，工具的处理函数里按参数名读取
 *
 * 约束：
 * - SDK 已按工具的入参格式校验过必填、类型和范围；这里只处理 JSON 数字的 Java 类型差异，类型仍不对时抛
 *   IllegalArgumentException，由 McpToolSupport 转成 agent 能看懂的错误；提示里不带内部类名
 * </pre>
 */
public final class McpToolArguments {
    private final Map<String, Object> values;
    private final ObjectMapper objectMapper;

    /**
     * @param values agent 传来的参数，没有参数时为空
     * @param objectMapper 把对象数组转成业务模型用的 Spring JSON 配置
     */
    McpToolArguments(Map<String, Object> values, ObjectMapper objectMapper) {
        this.values = values == null ? Map.of() : values;
        this.objectMapper = objectMapper;
    }

    /**
     * 读取可不填的文本参数。
     *
     * @param name 参数名
     * @return 参数值，不填时为 null
     * @throws IllegalArgumentException 参数不是文本
     */
    public String optionalString(String name) {
        Object value = values.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("参数 " + name + " 必须是文本");
        }
        return text;
    }

    /**
     * 读取必填的文本参数。
     *
     * @param name 参数名
     * @return 参数值
     * @throws IllegalArgumentException 没有填写或不是文本
     */
    public String requiredString(String name) {
        String text = optionalString(name);
        if (text == null) {
            throw new IllegalArgumentException("缺少参数 " + name);
        }
        return text;
    }

    /**
     * 读取可不填的记录 ID。
     *
     * @param name 参数名
     * @return 记录 ID，不填时为 null
     * @throws IllegalArgumentException 参数不是整数
     */
    public Long optionalId(String name) {
        Object value = values.get(name);
        return value == null ? null : toLong(name, value);
    }

    /**
     * 读取必填的记录 ID。
     *
     * @param name 参数名
     * @return 记录 ID
     * @throws IllegalArgumentException 没有填写或不是整数
     */
    public long requiredId(String name) {
        Long id = optionalId(name);
        if (id == null) {
            throw new IllegalArgumentException("缺少参数 " + name);
        }
        return id;
    }

    /**
     * 读取可不填的整数参数。
     *
     * @param name 参数名
     * @param defaultValue 不填时的默认值
     * @return 参数值，不填时为默认值
     * @throws IllegalArgumentException 参数不是整数，或超出 int 范围
     */
    public int optionalInt(String name, int defaultValue) {
        Object value = values.get(name);
        if (value == null) {
            return defaultValue;
        }
        long number = toLong(name, value);
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("参数 " + name + " 超出范围");
        }
        return (int) number;
    }

    /** @return 分页参数 page，不填为 0；范围由 McpToolSchema.paging() 声明、业务的分页对象再次校验 */
    public int page() {
        return optionalInt("page", 0);
    }

    /** @return 分页参数 size，不填为 20 */
    public int pageSize() {
        return optionalInt("size", McpToolSchema.DEFAULT_PAGE_SIZE);
    }

    /**
     * 读取必填的整数参数。
     *
     * @param name 参数名
     * @return 参数值
     * @throws IllegalArgumentException 没有填写、不是整数或超出 int 范围
     */
    public int requiredInt(String name) {
        if (values.get(name) == null) {
            throw new IllegalArgumentException("缺少参数 " + name);
        }
        return optionalInt(name, 0);
    }

    /**
     * 读取可不填的是否参数。
     *
     * @param name 参数名
     * @param defaultValue 不填时的默认值
     * @return 参数值，不填时为默认值
     * @throws IllegalArgumentException 参数不是 true 或 false
     */
    public boolean optionalBoolean(String name, boolean defaultValue) {
        Object value = values.get(name);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Boolean flag)) {
            throw new IllegalArgumentException("参数 " + name + " 必须是 true 或 false");
        }
        return flag;
    }

    /**
     * 读取文本数组参数。
     *
     * @param name 参数名
     * @return 各项文本，不填时为 null
     * @throws IllegalArgumentException 参数不是数组，或某一项不是文本
     */
    public List<String> optionalStringList(String name) {
        Object value = values.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof List<?> items) || items.stream().anyMatch(item -> !(item instanceof String))) {
            throw new IllegalArgumentException("参数 " + name + " 必须是文本数组");
        }
        return items.stream().map(String.class::cast).toList();
    }

    /**
     * 读取记录 ID 数组参数。
     *
     * @param name 参数名
     * @return 各项 ID，不填时为 null
     * @throws IllegalArgumentException 参数不是数组，或某一项不是整数
     */
    public List<Long> optionalIdList(String name) {
        Object value = values.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof List<?> items)) {
            throw new IllegalArgumentException("参数 " + name + " 必须是整数数组");
        }
        return items.stream().map(item -> toLong(name, item)).toList();
    }

    /**
     * 读取对象数组参数并转成业务模型；格式不对时用调用方给的说明提示 agent 怎么改。
     *
     * @param name 参数名
     * @param type 每一项的业务模型
     * @param formatHint 格式不对时给 agent 的说明，如“每项需要 text、intent、brandScope”
     * @param <T> 业务模型类型
     * @return 转换后的各项，不填时为 null
     * @throws IllegalArgumentException 参数不是数组，或某一项无法转成业务模型
     */
    public <T> List<T> optionalObjectList(String name, Class<T> type, String formatHint) {
        Object value = values.get(name);
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(value, objectMapper.getTypeFactory().constructCollectionType(List.class, type));
        } catch (IllegalArgumentException exception) {
            // Jackson 的原因里带内部类名，换成写给 agent 的格式说明
            throw new IllegalArgumentException("参数 " + name + " 格式不对：" + formatHint, exception);
        }
    }

    /**
     * 把 JSON 数字转成 long；JSON 整数按大小可能解析成 Integer、Long 或 BigInteger，带小数部分的不接受。
     *
     * @param name 参数名，用于提示
     * @param value 参数值
     * @return 整数值
     * @throws IllegalArgumentException 不是整数或超出 long 范围
     */
    private long toLong(String name, Object value) {
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                || Math.abs(number.doubleValue()) > Long.MAX_VALUE) {
            throw new IllegalArgumentException("参数 " + name + " 必须是整数");
        }
        return number.longValue();
    }
}
