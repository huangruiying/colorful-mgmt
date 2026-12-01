package org.huangry.colorful.geo.infrastructure.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.infrastructure.common.enums.ProjectInfoImportExportTable;
import org.huangry.colorful.geo.infrastructure.common.utils.JsonUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.huangry.colorful.geo.infrastructure.common.enums.ProjectInfoImportExportTable.*;

/**
 * <pre>
 * 项目导入导出的数据库读写：读出一个项目在八张表里的数据，或把导入文件逐行写成新记录
 *
 * 负责：
 * - 按白名单字段读取一个项目的关联行，时间转成本地时间文本，JSON 列转成 JSON 值，按 ID 升序返回
 * - 导入时逐行插入并取回新生成的 ID；为历史数据里的渠道借渠道表的自增 ID，不留下渠道记录
 *
 * 核心入口：
 * - listProjectRows(...)：导出时领域服务在只读事务里逐表调用
 * - listChannelCodes()：导出时领域服务把渠道 ID 换成渠道编码
 * - reserveChannelId()、insertArchiveRow(...)、deleteReservedQuestion(...)：导入事务内由领域服务调用
 *
 * 约束：
 * - 表名和字段只取自 {@link ProjectInfoImportExportTable}，SQL 值全部参数绑定
 * - 读取项目数据不在 SQL 里排序，取回后在程序内按 ID 排序（原因见说明）
 *
 * 不负责：
 * - 事务、文件校验、ID 映射和幂等键清理（ProjectInfoImportExportService）
 *
 * 说明：
 * - MySQL 对 ORDER BY 做文件排序时会把整行连同大字段放进排序缓冲（sort_buffer_size，默认 256 KiB），
 *   单行放不下即报 1038 Out of sort memory；本机项目 16 有一份报告单行约 254 KiB，导出因此失败（2026-12-01）
 * - 程序内排序只多一份行引用列表，行数据本来就要全部读进内存生成文件；单项目文件上限 50 MiB
 * </pre>
 */
@Repository
public class ProjectInfoImportExportDao {
	@Resource
	private JdbcTemplate jdbcTemplate;

	/**
	 * 从同一个事务快照读取项目关联行；任务同时按方案和历史项目筛选，交叉归属由上层拒绝。
	 * <p>行按来源 ID 升序返回，排序在程序内完成，不让数据库对含大字段的整行排序。</p>
	 *
	 * @param table     固定迁移表
	 * @param projectId 来源项目 ID
	 * @return 按 ID 升序的固定字段数据行，JSON 列已恢复为 JSON 值
	 */
	public ArrayNode listProjectRows(ProjectInfoImportExportTable table, long projectId) {
		// 1. 按表确定固定的项目归属条件，不接受请求传入表名或筛选表达式
		String condition = buildProjectCondition(table);
		Object[] parameters = buildProjectParameters(table, projectId);

		// 2. 将项目 ID 作为绑定值执行，只读取迁移白名单字段；不写 ORDER BY，单行超过排序缓冲时数据库会拒绝排序
		ArrayNode rows = readRows("SELECT " + String.join(",", table.columns) + " FROM " + table.table
				+ " WHERE " + condition, parameters);

		// 3. 在程序内按来源 ID 升序排列，导出文件顺序与原先数据库排序一致
		return sortRowsById(rows);
	}

	/**
	 * 仅查询渠道标识和编码，认证信息不会进入迁移链路。
	 *
	 * @return 渠道 ID 与编码
	 */
	public Map<Long, String> listChannelCodes() {
		Map<Long, String> channels = new LinkedHashMap<>();
		jdbcTemplate.query("SELECT id, channel_code FROM geo_llm_channel ORDER BY id", (RowCallbackHandler) result -> {
			channels.put(result.getLong("id"), result.getString("channel_code"));
		});
		return channels;
	}

	/**
	 * 借渠道表的自增序列取一个新 ID，随即删除临时行，渠道表不留下记录；在调用者的导入事务中执行。
	 * <p>取到的 ID 不对应任何渠道；MySQL 8 起自增值持久化，删除后也不会再分给以后新建的渠道。导入的历史数据只用它区分不同模型。</p>
	 *
	 * @return 新取得的渠道 ID
	 */
	public long reserveChannelId() {
		// 1. 插入只为取号的临时行：编码随机，避免与已有编码冲突；停用、无地址、无密钥
		String code = "import-reserved-" + UUID.randomUUID();
		GeneratedKeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("INSERT INTO geo_llm_channel"
					+ " (channel_code, channel_name, provider_code, strategy_bean_name, enabled) VALUES (?, ?, ?, ?, FALSE)", new String[]{"id"});
			statement.setString(1, code);
			statement.setString(2, code);
			statement.setString(3, "IMPORT");
			statement.setString(4, "none");
			return statement;
		}, key);
		// 2. 取不到生成的 ID 时中止整次导入，不能编造标识
		if (key.getKey() == null) {
			throw new IllegalStateException("导入未取得渠道标识");
		}
		// 3. 立即删除临时行，只留下取得的 ID
		long id = key.getKey().longValue();
		jdbcTemplate.update("DELETE FROM geo_llm_channel WHERE id = ?", id);
		return id;
	}

	/**
	 * 按白名单写入一行并获取新 ID；保留历史时间，不写入来源主键，其余字段按行内值原样写入。
	 * <p>早期文件缺少的可缺省列（{@link ProjectInfoImportExportTable#OPTIONAL_COLUMNS}）不写，由数据库默认值补上。</p>
	 *
	 * @param table 固定迁移表
	 * @param row   已校验及映射的行
	 * @return 新生成的数据库 ID
	 */
	public long insertArchiveRow(ProjectInfoImportExportTable table, ObjectNode row) {
		// 1. 排除来源主键和文件中缺省的后加列，按显式字段构造参数化插入语句；后加列可能非空带默认值，写入空值会失败
		var columns = table.columns.stream().filter(column -> ! column.equals("id"))
				.filter(column -> row.has(column) || ! ProjectInfoImportExportTable.OPTIONAL_COLUMNS.contains(column)).toList();
		String placeholders = columns.stream().map(column -> "?").collect(Collectors.joining(","));
		String sql = "INSERT INTO " + table.table + " (" + String.join(",", columns) + ") VALUES (" + placeholders + ")";
		GeneratedKeyHolder key = new GeneratedKeyHolder();
		// 2. 在调用者事务中绑定列值并写入，只申请生成的主键列
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement(sql, new String[]{"id"});
			for (int index = 0; index < columns.size(); index++) {
				statement.setObject(index + 1, columnValue(columns.get(index), row.get(columns.get(index))));
			}
			return statement;
		}, key);
		// 3. 生成标识缺失时中止整次导入，不能回退使用来源 ID
		if (key.getKey() == null) {
			throw new IllegalStateException("导入未取得新记录标识");
		}
		return key.getKey().longValue();
	}

	/**
	 * 删除为历史问题预留 ID 的临时行；仅在当前导入事务内使用，不改变当前方案问题。
	 *
	 * @param questionId 本事务刚生成的历史问题 ID
	 */
	public void deleteReservedQuestion(long questionId) {
		jdbcTemplate.update("DELETE FROM geo_diagnosis_plan_question WHERE id = ?", questionId);
	}

	/**
	 * 给出某张迁移表属于来源项目的筛选条件；任务同时按所属方案和历史项目归属匹配。
	 *
	 * @param table 固定迁移表
	 * @return WHERE 条件，占位符全部绑定来源项目 ID
	 */
	private static String buildProjectCondition(ProjectInfoImportExportTable table) {
		String plans = "SELECT id FROM geo_diagnosis_plan WHERE project_id = ?";
		String tasks = "SELECT id FROM geo_diagnosis_task WHERE project_id = ? OR plan_id IN (" + plans + ")";
		return switch (table) {
			case PROJECT -> "id = ?";
			case PLAN -> "project_id = ?";
			case QUESTION, PLAN_CHANNEL -> "plan_id IN (" + plans + ")";
			case TASK -> "project_id = ? OR plan_id IN (" + plans + ")";
			case RESULT, REPORT -> "task_id IN (" + tasks + ")";
			case ANALYSIS -> "report_id IN (SELECT id FROM geo_diagnosis_report WHERE task_id IN (" + tasks + "))";
		};
	}

	/**
	 * 按筛选条件中的占位符个数给出绑定值，与 {@link #buildProjectCondition} 一一对应。
	 *
	 * @param table     固定迁移表
	 * @param projectId 来源项目 ID
	 * @return 每个占位符对应的来源项目 ID
	 */
	private static Object[] buildProjectParameters(ProjectInfoImportExportTable table, long projectId) {
		return switch (table) {
			case TASK, RESULT, REPORT, ANALYSIS -> new Object[]{projectId, projectId};
			default -> new Object[]{projectId};
		};
	}

	/**
	 * 执行内部固定查询，时间转换为不依赖 JVM 时区的本地日期时间。
	 *
	 * @param sql        内部白名单生成的 SQL
	 * @param parameters 绑定值
	 * @return 文件行数组
	 */
	private ArrayNode readRows(String sql, Object[] parameters) {
		ArrayNode rows = JsonNodeFactory.instance.arrayNode();
		jdbcTemplate.query(sql, (RowCallbackHandler) result -> {
			ObjectNode row = rows.addObject();
			var metadata = result.getMetaData();
			for (int index = 1; index <= metadata.getColumnCount(); index++) {
				Object value = result.getObject(index);
				if (value instanceof Timestamp timestamp) {
					value = timestamp.toLocalDateTime().toString();
				} else if (value instanceof LocalDateTime dateTime) {
					// MySQL 驱动可直接返回 LocalDateTime，与 Timestamp 统一为本地时间文本
					value = dateTime.toString();
				}
				String column = metadata.getColumnLabel(index).toLowerCase(Locale.ROOT);
				row.set(column, JSON_COLUMNS.contains(column) && value instanceof String json
						? JsonUtils.readTree(json) : JsonUtils.toTree(value));
			}
		}, parameters);
		return rows;
	}

	/**
	 * 按来源 ID 升序重排导出行，代替 SQL 排序，使导出文件的行顺序保持稳定。
	 *
	 * @param rows 数据库返回的行，每行都含白名单字段 id
	 * @return 按 id 升序排列的新数组
	 */
	private static ArrayNode sortRowsById(ArrayNode rows) {
		List<JsonNode> sorted = new ArrayList<>(rows.size());
		rows.forEach(sorted::add);
		sorted.sort(Comparator.comparingLong(row -> row.path("id").asLong()));
		return JsonNodeFactory.instance.arrayNode().addAll(sorted);
	}

	/**
	 * 按声明的列类型转换绑定值，不解释文件中的类型名或 SQL 表达式。
	 *
	 * @param column 白名单字段
	 * @param value  文件字段值
	 * @return JDBC 绑定值
	 */
	private Object columnValue(String column, JsonNode value) {
		if (value == null || value.isNull()) {
			return null;
		}
		if (JSON_COLUMNS.contains(column)) {
			return value.toString();
		}
		if (column.endsWith("_at")) {
			return Timestamp.valueOf(LocalDateTime.parse(value.asText()));
		}
		if (value.isIntegralNumber()) {
			return value.longValue();
		}
		if (value.isBoolean()) {
			return value.booleanValue();
		}
		return value.asText();
	}
}
