package org.huangry.colorful.geo.boot.domain.service.project;

import com.fasterxml.jackson.databind.JsonNode;
import org.huangry.colorful.geo.boot.application.project.ProjectInfoImportExportBusiness;
import org.huangry.colorful.geo.boot.application.project.model.ProjectImportResponse;
import org.huangry.colorful.geo.llm.domain.service.GeoLlmChannelService;
import org.huangry.colorful.geo.common.utils.JsonUtils;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.huangry.colorful.geo.boot.infrastructure.repository.ProjectInfoImportExportDao;
import org.huangry.colorful.geo.common.enums.project.ProjectInfoImportExportTable;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

import static org.huangry.colorful.geo.common.enums.project.ProjectInfoImportExportTable.*;
import static org.junit.jupiter.api.Assertions.*;
import org.huangry.colorful.geo.project.domain.service.GeoProjectInfoService;

/** 用生产 DDL 转换出的隔离 H2 表验证完整迁移及真实事务回滚；不代表 MySQL 或模型平台联调。 */
class ProjectInfoImportExportServiceTest {
    private final ProjectInfoImportExportBusiness files = new ProjectInfoImportExportBusiness();

    /** 完整迁移后全部外键、快照与报告证据指向新记录；渠道换成借来的新 ID，不关联目标环境的同编码渠道，凭据不出库。 */
    @Test
    void shouldRoundTripAllTablesAndRemapSnapshotsWithoutChannelCredentials() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        byte[] exported = source.business.exportProject(10);
        String json = new String(exported, StandardCharsets.UTF_8);
        assertFalse(json.contains("source-secret"));
        assertFalse(json.contains("must-not-leak"));
        assertFalse(json.contains("baseUrl"));
        assertFalse(json.contains("strategyBeanName"));
        assertFalse(json.contains("channel_id"));
        assertFalse(json.contains("source-request"));
        Fixture target = createFixture();
        target.jdbc.update("UPDATE geo_llm_channel SET id = 700 WHERE id = 7");
        ProjectImportResponse imported = target.business.importProject(exported);
        long projectId = Long.parseLong(imported.projectId());
        assertEquals(1, imported.counts().get("analyses"));
        assertFalse(imported.counts().containsKey(PLAN_CHANNEL.section));
        assertEquals(projectId, target.jdbc.queryForObject("SELECT project_id FROM geo_diagnosis_task", Long.class));
        // 目标环境有同编码渠道（ID 700）也不关联，回答、快照和报告证据统一使用借来的 ID
        long channelId = target.jdbc.queryForObject("SELECT channel_id FROM geo_diagnosis_task_result", Long.class);
        assertNotEquals(700, channelId);
        assertNull(target.jdbc.queryForObject("SELECT request_id FROM geo_diagnosis_task", String.class));
        long resultId = target.jdbc.queryForObject("SELECT id FROM geo_diagnosis_task_result", Long.class);
        assertEquals(resultId, target.jdbc.queryForObject("SELECT task_result_id FROM geo_diagnosis_report_result_analysis", Long.class));
        JsonNode snapshot = parseStored(target, "geo_diagnosis_task", "plan_snapshot");
        assertEquals(projectId, snapshot.path("project").path("id").asLong());
        assertEquals(channelId, snapshot.path("channels").get(0).path("id").asLong());
        JsonNode summary = parseStored(target, "geo_diagnosis_report", "summary");
        assertEquals(resultId, summary.path("evidence").get(0).path("resultId").asLong());
        assertEquals(channelId, summary.path("evidence").get(0).path("channelId").asLong());
        assertTrue(summary.path("issues").get(0).path("channelId").isNull());
        assertEquals("P1", summary.path("issues").get(0).path("id").asText());
        // 方案渠道不导入，其余七张表各一行；借号的临时渠道行已删除，渠道表只剩原有的一条
        for (ProjectInfoImportExportTable table : values()) {
            assertEquals(table == PLAN_CHANNEL ? 0 : 1, target.jdbc.queryForObject("SELECT COUNT(*) FROM " + table.table, Integer.class), table.section);
        }
        assertEquals(1, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_llm_channel", Integer.class));
        assertEquals("FAILED", target.jdbc.queryForObject("SELECT status FROM geo_diagnosis_task", String.class));
        assertEquals("SUCCEEDED", target.jdbc.queryForObject("SELECT status FROM geo_diagnosis_report", String.class));
        // 再次导出导入后的项目也必须满足文件契约，重复导入会生成第二份项目
        target.business.exportProject(projectId);
        target.business.importProject(exported);
        assertEquals(2, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_project_info", Integer.class));
    }

    /** 问题地域、报告语言、报告所在段与第 2 段进度随导出导入保留；已暂停的报告不会被后台自动领取，可以导出导入。 */
    @Test
    void shouldCarryQuestionRegionAndReportLanguageThroughExportAndImport() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        source.jdbc.update("UPDATE geo_diagnosis_plan_question SET region = '美国' WHERE id = 30");
        source.jdbc.update("UPDATE geo_diagnosis_report SET report_language = '英语', status = 'PAUSED', stage = 'CONTENT', "
                + "content_progress = '{\"steps\":[{\"key\":\"ADVICE\",\"status\":\"FAILED\"}]}'");
        Fixture target = createFixture();
        target.business.importProject(source.business.exportProject(10));
        assertEquals("美国", target.jdbc.queryForObject("SELECT region FROM geo_diagnosis_plan_question", String.class));
        assertEquals("英语", target.jdbc.queryForObject("SELECT report_language FROM geo_diagnosis_report", String.class));
        assertEquals("PAUSED", target.jdbc.queryForObject("SELECT status FROM geo_diagnosis_report", String.class));
        assertEquals("CONTENT", target.jdbc.queryForObject("SELECT stage FROM geo_diagnosis_report", String.class));
        assertTrue(target.jdbc.queryForObject("SELECT content_progress FROM geo_diagnosis_report", String.class).contains("\"FAILED\""));
    }

    /** 地域、报告语言和报告所在段加入之前导出的文件没有这几列，仍可导入：地域为空即不分地域，报告语言与所在段由表默认值记为中文、判定段。 */
    @Test
    void shouldImportEarlierFileWithoutRegionOrReportLanguage() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        ObjectNode archive = files.parseArchive(source.business.exportProject(10));
        archive.get("questions").forEach(question -> ((ObjectNode) question).remove("region"));
        archive.get("reports").forEach(report -> ((ObjectNode) report).remove(List.of("report_language", "stage", "content_progress")));
        Fixture target = createFixture();
        target.business.importProject(JsonUtils.toPrettyBytes(archive));
        assertEquals(1, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_diagnosis_plan_question", Integer.class));
        assertNull(target.jdbc.queryForObject("SELECT region FROM geo_diagnosis_plan_question", String.class));
        assertEquals("中文", target.jdbc.queryForObject("SELECT report_language FROM geo_diagnosis_report", String.class));
        assertEquals("JUDGE", target.jdbc.queryForObject("SELECT stage FROM geo_diagnosis_report", String.class));
        assertNull(target.jdbc.queryForObject("SELECT content_progress FROM geo_diagnosis_report", String.class));
    }

    /** 已从当前方案删除的问题只恢复追溯标识，不作为新的当前问题出现。 */
    @Test
    void shouldReserveFreshHistoricalQuestionIdWithoutChangingCurrentPlan() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        source.jdbc.update("DELETE FROM geo_diagnosis_plan_question WHERE id = 30");
        Fixture target = createFixture();
        target.business.importProject(source.business.exportProject(10));
        assertEquals(0, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_diagnosis_plan_question", Integer.class));
        long questionId = target.jdbc.queryForObject("SELECT question_id FROM geo_diagnosis_task_result", Long.class);
        assertNotEquals(30, questionId);
        assertEquals(questionId, parseStored(target, "geo_diagnosis_task_result", "question_snapshot").path("id").asLong());
    }

    /** 目标环境一个渠道都没有时照常导入：不同渠道各借一个不同的 ID，名称等展示资料保留，方案渠道不导入，渠道表不新增记录。 */
    @Test
    void shouldImportWithoutAnyTargetChannel() throws Exception {
        // 1. 来源文件的回答用渠道 TEST，报告判定改用另一个渠道 JUDGE；目标环境清空渠道表
        Fixture source = createFixture();
        seedProject(source, true);
        ObjectNode archive = files.parseArchive(source.business.exportProject(10));
        ((ObjectNode) archive.withArray(REPORT.section).get(0).get("judge_channel_snapshot")).put("channelCode", "JUDGE");
        Fixture target = createFixture();
        target.jdbc.update("DELETE FROM geo_llm_channel");

        // 2. 导入整份文件
        ProjectImportResponse imported = target.business.importProject(JsonUtils.toPrettyBytes(archive));

        // 3. 两个渠道的 ID 互不相同，展示资料保持文件原值；方案渠道和临时渠道行都不留下
        long answerChannelId = target.jdbc.queryForObject("SELECT channel_id FROM geo_diagnosis_task_result", Long.class);
        JsonNode judge = parseStored(target, "geo_diagnosis_report", "judge_channel_snapshot");
        assertNotEquals(answerChannelId, judge.path("id").asLong());
        assertEquals("JUDGE", judge.path("channelCode").asText());
        assertEquals("历史渠道", parseStored(target, "geo_diagnosis_task_result", "channel_snapshot").path("channelName").asText());
        assertEquals(1, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_project_info", Integer.class));
        assertEquals(0, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_diagnosis_plan_channel", Integer.class));
        assertEquals(0, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_llm_channel", Integer.class));
        assertFalse(imported.counts().containsKey(PLAN_CHANNEL.section));
    }

    /** 最后一张表违反字段约束时，前面七张表写入也必须全部回滚。 */
    @Test
    void shouldRollBackEveryTableWhenLastInsertFails() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        ObjectNode archive = files.parseArchive(source.business.exportProject(10));
        ((ObjectNode) archive.withArray(ANALYSIS.section).get(0)).put("brand_sentiment", "INVALID");
        Fixture target = createFixture();
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> target.business.importProject(JsonUtils.toPrettyBytes(archive)));
        for (ProjectInfoImportExportTable table : values()) {
            assertEquals(0, target.jdbc.queryForObject("SELECT COUNT(*) FROM " + table.table, Integer.class), table.section);
        }
        assertEquals(1, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_llm_channel", Integer.class));
    }

    /** 待执行及执行中的任务、报告都不能导出，篡改文件也不能绕过导入终态检查。 */
    @Test
    void shouldRejectActiveTasksReportsAndTamperedStatus() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        ObjectNode archive = files.parseArchive(source.business.exportProject(10));
        for (String state : List.of("PENDING", "RUNNING")) {
            source.jdbc.update("UPDATE geo_diagnosis_task SET status = ?", state);
            assertThrows(IllegalArgumentException.class, () -> source.business.exportProject(10));
            source.jdbc.update("UPDATE geo_diagnosis_task SET status = 'FAILED'");
            source.jdbc.update("UPDATE geo_diagnosis_report SET status = ?", state);
            assertThrows(IllegalArgumentException.class, () -> source.business.exportProject(10));
            source.jdbc.update("UPDATE geo_diagnosis_report SET status = 'SUCCEEDED'");
        }
        ((ObjectNode) archive.withArray(TASK.section).get(0)).put("status", "PENDING");
        assertThrows(IllegalArgumentException.class, () -> source.business.importProject(JsonUtils.toPrettyBytes(archive)));
    }

    /** 不含诊断数据的基础项目仍可独立迁移。 */
    @Test
    void shouldTransferProjectWithoutDiagnosisData() throws Exception {
        Fixture source = createFixture();
        seedProject(source, false);
        Fixture target = createFixture();
        ProjectImportResponse result = target.business.importProject(source.business.exportProject(10));
        assertEquals(0, result.counts().get("tasks"));
        assertEquals(1, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_project_info", Integer.class));
    }

    /** 重复 ID、悬空关联、跨任务分析与无效文件不得被悄悄忽略。 */
    @Test
    void shouldRejectInvalidVersionDuplicateIdsAndDanglingReferences() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        byte[] bytes = source.business.exportProject(10);
        ObjectNode version = files.parseArchive(bytes);
        version.put("version", 2);
        assertThrows(IllegalArgumentException.class, () -> source.business.importProject(JsonUtils.toPrettyBytes(version)));
        ObjectNode duplicate = files.parseArchive(bytes);
        duplicate.withArray(PLAN.section).add(duplicate.withArray(PLAN.section).get(0).deepCopy());
        assertThrows(IllegalArgumentException.class, () -> source.business.importProject(JsonUtils.toPrettyBytes(duplicate)));
        ObjectNode dangling = files.parseArchive(bytes);
        ((ObjectNode) dangling.withArray(RESULT.section).get(0)).put("task_id", "999");
        assertThrows(IllegalArgumentException.class, () -> source.business.importProject(JsonUtils.toPrettyBytes(dangling)));
        assertThrows(IllegalArgumentException.class, () -> files.parseArchive("{\"version\":1,\"version\":2}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class, () -> files.parseArchive("{} {}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class, () -> files.parseArchive(new byte[0]));
    }

    /** 超过 JavaScript 精确整数范围的来源标识以字符串传输，避免错误关联。 */
    @Test
    void shouldPreserveLargeIdsAsStrings() throws Exception {
        Fixture source = createFixture();
        seedProject(source, false);
        long id = 9007199254740993L;
        source.jdbc.update("UPDATE geo_project_info SET id = ? WHERE id = 10", id);
        ObjectNode archive = files.parseArchive(source.business.exportProject(id));
        assertTrue(archive.withArray(PROJECT.section).get(0).path("id").isTextual());
        assertEquals(Long.toString(id), archive.withArray(PROJECT.section).get(0).path("id").asText());
    }

    /** 快照与行外键不一致、或渠道快照夹带认证字段时，在写入之前拒绝文件。 */
    @Test
    void shouldRejectMismatchedSnapshotsAndInjectedCredentials() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        byte[] bytes = source.business.exportProject(10);
        Fixture target = createFixture();
        ObjectNode mismatch = files.parseArchive(bytes);
        ((ObjectNode) mismatch.withArray(TASK.section).get(0).path("plan_snapshot").path("project")).put("id", "999");
        assertThrows(IllegalArgumentException.class, () -> target.business.importProject(JsonUtils.toPrettyBytes(mismatch)));
        ObjectNode injected = files.parseArchive(bytes);
        ((ObjectNode) injected.withArray(RESULT.section).get(0).path("channel_snapshot")).put("apiKey", "synthetic-secret");
        assertThrows(IllegalArgumentException.class, () -> target.business.importProject(JsonUtils.toPrettyBytes(injected)));
        assertEquals(0, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_project_info", Integer.class));
    }

    /** 报告证据指向文件外结果时，禁止保留来源 ID，并回滚已插入的父表。 */
    @Test
    void shouldRollBackWhenReportEvidenceReferencesMissingResult() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        ObjectNode archive = files.parseArchive(source.business.exportProject(10));
        ((ObjectNode) archive.withArray(REPORT.section).get(0).path("summary").path("evidence").get(0)).put("resultId", "999");
        Fixture target = createFixture();
        assertThrows(IllegalArgumentException.class, () -> target.business.importProject(JsonUtils.toPrettyBytes(archive)));
        for (ProjectInfoImportExportTable table : values()) {
            assertEquals(0, target.jdbc.queryForObject("SELECT COUNT(*) FROM " + table.table, Integer.class), table.section);
        }
    }

    /** 同一渠道在来源环境改过编码时，导出的当前方案与历史任务各用原本的编码；导入时两个编码都不关联目标环境的同编码渠道。 */
    @Test
    void shouldKeepCurrentAndHistoricalChannelCodesSeparate() throws Exception {
        Fixture source = createFixture();
        seedProject(source, true);
        source.jdbc.update("UPDATE geo_llm_channel SET channel_code = 'CURRENT' WHERE id = 7");
        ObjectNode archive = files.parseArchive(source.business.exportProject(10));
        assertEquals("CURRENT", archive.withArray(PLAN_CHANNEL.section).get(0).path("channel_code").asText());
        assertEquals("TEST", archive.withArray(RESULT.section).get(0).path("channel_code").asText());
        Fixture target = createFixture();
        target.jdbc.update("INSERT INTO geo_llm_channel (id,channel_code,channel_name,provider_code,strategy_bean_name) VALUES (700,'CURRENT','当前渠道','MOCK','mock')");
        target.business.importProject(JsonUtils.toPrettyBytes(archive));
        assertEquals(0, target.jdbc.queryForObject("SELECT COUNT(*) FROM geo_diagnosis_plan_channel", Integer.class));
        long channelId = target.jdbc.queryForObject("SELECT channel_id FROM geo_diagnosis_task_result", Long.class);
        assertNotEquals(7, channelId);
        assertNotEquals(700, channelId);
        assertEquals(channelId, parseStored(target, "geo_diagnosis_report", "summary").path("evidence").get(0).path("channelId").asLong());
    }

    /**
     * 从生产 DDL 创建内存库，仅替换 H2 不支持的 MySQL 存储和 JSON 类型语法，保留外键及检查约束。
     * @return 带真实事务代理及应用入口的隔离测试环境
     * @throws Exception DDL 加载失败
     */
    private Fixture createFixture() throws Exception {
        var dataSource = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String ddl;
        try (var stream = new ClassPathResource("db/mysql/001_init.sql").getInputStream()) {
            ddl = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var statements = Pattern.compile("CREATE TABLE IF NOT EXISTS (\\w+) \\(.*?;", Pattern.DOTALL).matcher(ddl);
        Set<String> tables = new HashSet<>(Set.of("geo_llm_channel"));
        Arrays.stream(values()).forEach(table -> tables.add(table.table));
        while (statements.find()) {
            if (tables.contains(statements.group(1))) {
                jdbc.execute(statements.group().replaceAll("COMMENT\\s+'[^']*'", "")
                        .replaceAll("ENGINE=InnoDB.*?;", ";").replace("BIGINT UNSIGNED", "BIGINT")
                        .replaceAll("CHARACTER SET ascii COLLATE ascii_bin", "")
                        .replaceAll("\\bJSON\\b|\\bLONGTEXT\\b|\\bTEXT\\b", "VARCHAR(10000000)")
                        .replaceAll("ON UPDATE CURRENT_TIMESTAMP\\(3\\)", "")
                        .replaceAll("(?m)^\\s*KEY [^\\n]+\\n", "")
                        .replaceAll("UNIQUE KEY (\\w+)", "CONSTRAINT $1 UNIQUE")
                        .replaceAll(",\\s*\\)\\s*;", ") ;"));
            }
        }
        jdbc.update("INSERT INTO geo_llm_channel (id,channel_code,channel_name,provider_code,strategy_bean_name,base_url,api_key,model_name,score,enabled) VALUES (7,'TEST','历史渠道','MOCK','mock','https://example.test','source-secret','model-a',1,TRUE)");
        var importExportDao = new ProjectInfoImportExportDao();
        ReflectionTestUtils.setField(importExportDao, "jdbcTemplate", jdbc);
        var validator = new ProjectInfoImportExportValidator();
        ReflectionTestUtils.setField(validator, "projectService", new GeoProjectInfoService());
        ReflectionTestUtils.setField(validator, "channelService", new GeoLlmChannelService());
        var service = new ProjectInfoImportExportService();
        ReflectionTestUtils.setField(service, "importExportDao", importExportDao);
        ReflectionTestUtils.setField(service, "validator", validator);
        ProxyFactory proxy = new ProxyFactory(service);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(dataSource), new AnnotationTransactionAttributeSource()));
        var business = new ProjectInfoImportExportBusiness();
        ReflectionTestUtils.setField(business, "importExportService", proxy.getProxy());
        return new Fixture(jdbc, importExportDao, business);
    }

    /**
     * 建立一个有报告证据和原始响应的最小完整项目，标识故意与目标自增值不同。
     * @param fixture 测试库
     * @param withDiagnosis 是否建立诊断链路
     */
    private void seedProject(Fixture fixture, boolean withDiagnosis) {
        fixture.jdbc.update("INSERT INTO geo_project_info (id,name,website_url,industry,core_features,target_audience,aliases,competitors,keywords) VALUES (10,'迁移项目','https://example.test','软件','功能','用户','[]','[]','[]')");
        if (!withDiagnosis) {
            return;
        }
        fixture.jdbc.update("INSERT INTO geo_diagnosis_plan (id,name,project_id,repeat_count) VALUES (20,'诊断方案',10,1)");
        fixture.jdbc.update("INSERT INTO geo_diagnosis_plan_question (id,plan_id,question_text,source,intent,brand_scope,language,sort_order) VALUES (30,20,'测试问题','MANUAL','AWARENESS','BRAND','zh',0)");
        fixture.jdbc.update("INSERT INTO geo_diagnosis_plan_channel (id,plan_id,channel_id) VALUES (40,20,7)");
        ObjectNode question = JsonNodeFactory.instance.objectNode().put("id", 30).put("sortOrder", 0).put("text", "测试问题")
                .put("source", "MANUAL").put("intent", "AWARENESS").put("brandScope", "BRAND").put("language", "zh");
        ObjectNode channel = JsonNodeFactory.instance.objectNode().put("id", 7).put("channelCode", "TEST")
                .put("channelName", "历史渠道").put("modelName", "model-a").put("baseUrl", "https://example.test")
                .put("strategyBeanName", "mock").put("baseUrlDigest", "source-digest").put("apiKey", "must-not-leak");
        ObjectNode plan = JsonNodeFactory.instance.objectNode().put("version", 1).put("planId", 20).put("planName", "诊断方案");
        plan.putObject("project").put("id", 10).put("name", "迁移项目");
        plan.putArray("questions").add(question);
        plan.putArray("channels").add(channel);
        fixture.jdbc.update("INSERT INTO geo_diagnosis_task (id,request_id,plan_id,project_id,plan_snapshot,status) VALUES (50,'source-request',20,10,?,'FAILED')", plan.toString());
        fixture.jdbc.update("INSERT INTO geo_diagnosis_task_result (id,task_id,question_id,question_sort_order,question_snapshot,channel_id,channel_snapshot,repeat_index,status,answer_text,citations,usage_info,raw_response) VALUES (60,50,30,0,?,7,?,1,'SUCCEEDED','回答正文','[]','{\"total_tokens\":10}','{\"id\":\"vendor-non-numeric\"}')", question.toString(), channel.toString());
        fixture.jdbc.update("INSERT INTO geo_diagnosis_report (id,task_id,status,judge_channel_snapshot,summary) VALUES (70,50,'SUCCEEDED',?,?)", channel.toString(), "{\"evidence\":[{\"resultId\":60,\"channelId\":7}],\"issues\":[{\"id\":\"P1\",\"channelId\":null}]}");
        fixture.jdbc.update("INSERT INTO geo_diagnosis_report_result_analysis (id,report_id,task_result_id,status,brand_sentiment,brands,points,sources) VALUES (80,70,60,'SUCCEEDED','NEUTRAL','[]','[]','[]')");
    }

    /**
     * 读取测试库的 JSON 列，只接收测试中固定表列名。
     * @param fixture 测试环境
     * @param table 表名
     * @param column JSON 字段
     * @return JSON 值
     */
    private JsonNode parseStored(Fixture fixture, String table, String column) {
        return files.parseArchive(fixture.jdbc.queryForObject("SELECT " + column + " FROM " + table, String.class).getBytes(StandardCharsets.UTF_8));
    }

    /** 单个内存数据库及其仓储和应用入口，不连接应用实际数据库。 */
    private record Fixture(JdbcTemplate jdbc, ProjectInfoImportExportDao importExportDao, ProjectInfoImportExportBusiness business) { }
}
