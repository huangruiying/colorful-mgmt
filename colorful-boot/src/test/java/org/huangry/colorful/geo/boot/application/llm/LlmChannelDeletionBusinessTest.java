package org.huangry.colorful.geo.boot.application.llm;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.huangry.colorful.geo.diagnosis.domain.service.GeoDiagnosisPlanService;
import org.huangry.colorful.geo.llm.domain.service.GeoLlmChannelService;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisPlanChannelDao;
import org.huangry.colorful.geo.llm.infrastructure.repository.GeoLlmChannelDao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 删除模型渠道：用生产 DDL 转换出的隔离 H2 表和真实 Mapper 验证“被诊断方案使用时拒绝、没被使用才删除”，
 * 另用替身验证渠道不存在时不查方案。不代表 MySQL 实例联调。
 */
class LlmChannelDeletionBusinessTest {
    /** 删除渠道涉及的渠道表、方案渠道表，以及方案渠道外键指向的方案表和项目表。 */
    private static final List<String> TABLES = List.of("geo_llm_channel", "geo_project_info", "geo_diagnosis_plan",
            "geo_diagnosis_plan_channel");
    private JdbcTemplate jdbc;
    private LlmChannelDeletionBusiness business;

    /**
     * 每个用例使用独立内存库：渠道 7 被两个诊断方案使用，渠道 8 没有方案使用。
     * @throws Exception 建表或 Mapper 初始化失败
     */
    @BeforeEach
    void createDatabase() throws Exception {
        var dataSource = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(dataSource);
        createTables();
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(dataSource);
        factory.setConfiguration(new MybatisConfiguration());
        var session = new SqlSessionTemplate(factory.getObject());
        session.getConfiguration().addMapper(GeoLlmChannelDao.class);
        session.getConfiguration().addMapper(GeoDiagnosisPlanChannelDao.class);
        var channelService = new GeoLlmChannelService();
        ReflectionTestUtils.setField(channelService, "baseMapper", session.getMapper(GeoLlmChannelDao.class));
        var planService = new GeoDiagnosisPlanService();
        ReflectionTestUtils.setField(planService, "channelDao", session.getMapper(GeoDiagnosisPlanChannelDao.class));
        business = createBusiness(channelService, planService);
        jdbc.update("INSERT INTO geo_llm_channel (id,channel_code,channel_name,provider_code,strategy_bean_name,base_url,api_key,model_name,score,enabled) VALUES (7,'USED','在用渠道','MOCK','mock','https://example.test','secret','model-a',1,TRUE)");
        jdbc.update("INSERT INTO geo_llm_channel (id,channel_code,channel_name,provider_code,strategy_bean_name,base_url,api_key,model_name,score,enabled) VALUES (8,'UNUSED','闲置渠道','MOCK','mock','https://example.test','secret','model-b',1,TRUE)");
        jdbc.update("INSERT INTO geo_project_info (id,name,website_url,industry,core_features,target_audience,aliases,competitors,keywords) VALUES (10,'项目','https://example.test','软件','功能','用户','[]','[]','[]')");
        jdbc.update("INSERT INTO geo_diagnosis_plan (id,name,project_id,repeat_count) VALUES (100,'方案一',10,1)");
        jdbc.update("INSERT INTO geo_diagnosis_plan (id,name,project_id,repeat_count) VALUES (101,'方案二',10,1)");
        jdbc.update("INSERT INTO geo_diagnosis_plan_channel (id,plan_id,channel_id) VALUES (200,100,7)");
        jdbc.update("INSERT INTO geo_diagnosis_plan_channel (id,plan_id,channel_id) VALUES (201,101,7)");
    }

    /** 被两个诊断方案使用的渠道不能删除，提示方案数量，渠道和方案的关联都还在。 */
    @Test
    void shouldRejectDeletingChannelUsedByPlans() {
        var error = assertThrows(IllegalArgumentException.class, () -> business.deleteChannel(7));

        assertEquals("该模型正被 2 个诊断方案使用，请先从方案中移除", error.getMessage());
        assertEquals(2, count("geo_llm_channel"));
        assertEquals(2, count("geo_diagnosis_plan_channel"));
    }

    /** 没被任何方案使用的渠道直接删除，在用的渠道和方案关联不受影响。 */
    @Test
    void shouldDeleteChannelNotUsedByPlans() {
        business.deleteChannel(8);

        assertEquals(List.of(7L), jdbc.queryForList("SELECT id FROM geo_llm_channel", Long.class));
        assertEquals(2, count("geo_diagnosis_plan_channel"));
    }

    /** 删除不存在的渠道返回不存在，不查方案也不删除。 */
    @Test
    void shouldRejectDeletingMissingChannelWithoutCheckingPlans() {
        var channelService = mock(GeoLlmChannelService.class);
        var planService = mock(GeoDiagnosisPlanService.class);
        when(channelService.getById(99L)).thenReturn(null);

        assertThrows(NoSuchElementException.class, () -> createBusiness(channelService, planService).deleteChannel(99));

        verifyNoInteractions(planService);
        verify(channelService, never()).removeById(anyLong());
    }

    /** 模拟 Spring 字段注入：渠道领域服务和诊断方案服务。 */
    private LlmChannelDeletionBusiness createBusiness(GeoLlmChannelService channelService, GeoDiagnosisPlanService planService) {
        var target = new LlmChannelDeletionBusiness();
        ReflectionTestUtils.setField(target, "channelService", channelService);
        ReflectionTestUtils.setField(target, "planService", planService);
        return target;
    }

    /**
     * 统计表内行数。
     * @param table 测试内固定的表名
     * @return 行数
     */
    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    /**
     * 将生产初始化 DDL 中涉及的表转换为 H2 可执行语句；保留主键、唯一约束及外键。
     * @throws Exception 读取 DDL 失败
     */
    private void createTables() throws Exception {
        String ddl;
        try (var stream = new ClassPathResource("db/mysql/001_init.sql").getInputStream()) {
            ddl = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var statements = Pattern.compile("CREATE TABLE IF NOT EXISTS (\\w+) \\(.*?;", Pattern.DOTALL).matcher(ddl);
        Set<String> tables = Set.copyOf(TABLES);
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
    }
}
