package org.huangry.colorful.geo.infrastructure.repository;

import org.huangry.colorful.geo.infrastructure.common.enums.ProjectInfoImportExportTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 模拟 JDBC 驱动返回值差异，验证迁移文件时间格式；不以 H2 的 Timestamp 行为代替 MySQL 边界。 */
class ProjectInfoImportExportDaoTest {
    /**
     * 提供相同日期时间的两种 JDBC 表示及数据库空值。
     * @return 驱动值和预期文件文本
     */
    static Stream<Arguments> databaseDateTimes() {
        LocalDateTime dateTime = LocalDateTime.of(2026, 10, 24, 12, 34, 56, 123000000);
        return Stream.of(Arguments.of(dateTime, dateTime.toString()),
                Arguments.of(Timestamp.valueOf(dateTime), dateTime.toString()), Arguments.of(null, null));
    }

    /**
     * 时间列无论由驱动表示为 Timestamp 或 LocalDateTime，均输出 ISO 本地时间文本，不改变精度或时区。
     * @param driverValue JDBC 返回的时间值
     * @param expectedText 预期文本，数据库空值时为空
     * @throws Exception 模拟 JDBC 调用失败
     */
    @ParameterizedTest
    @MethodSource("databaseDateTimes")
    void shouldExportBothJdbcDateTimeRepresentations(Object driverValue, String expectedText) throws Exception {
        // 1. 仅替换 JDBC 驱动边界，使用真实仓储读取和 JSON 转换逻辑
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet result = mock(ResultSet.class);
        ResultSetMetaData metadata = mock(ResultSetMetaData.class);
        when(result.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(2);
        when(metadata.getColumnLabel(1)).thenReturn("id");
        when(metadata.getColumnLabel(2)).thenReturn("created_at");
        when(result.getObject(1)).thenReturn(13L);
        when(result.getObject(2)).thenReturn(driverValue);
        doAnswer(invocation -> {
            invocation.<RowCallbackHandler>getArgument(1).processRow(result);
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class), any(Object[].class));
        ProjectInfoImportExportDao importExportDao = new ProjectInfoImportExportDao();
        ReflectionTestUtils.setField(importExportDao, "jdbcTemplate", jdbc);
        // 2. 检查文件值，不能仅验证没有异常而放过数组时间或精度变化
        var row = importExportDao.listProjectRows(ProjectInfoImportExportTable.PROJECT, 13).get(0);
        assertEquals(13, row.path("id").asLong());
        if (expectedText == null) {
            assertTrue(row.path("created_at").isNull());
        } else {
            assertTrue(row.path("created_at").isTextual());
            assertEquals(expectedText, row.path("created_at").asText());
        }
    }

    /**
     * 导出 SQL 不让数据库排序，数据库返回的行顺序打乱时，导出结果仍按来源 ID 升序。
     * <p>数据库排序会把整行大字段放进排序缓冲，单行超过 256 KiB 时 MySQL 报 1038，导出失败（项目 16 报告，2026-12-01）。</p>
     * @throws Exception 模拟 JDBC 调用失败
     */
    @Test
    void shouldSortExportRowsByIdWithoutDatabaseOrdering() throws Exception {
        // 1. 模拟数据库按 30、10、20 的顺序返回报告行，并记录实际执行的 SQL
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet result = mock(ResultSet.class);
        ResultSetMetaData metadata = mock(ResultSetMetaData.class);
        when(result.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(1);
        when(metadata.getColumnLabel(1)).thenReturn("id");
        when(result.getObject(1)).thenReturn(30L, 10L, 20L);
        doAnswer(invocation -> {
            RowCallbackHandler handler = invocation.getArgument(1);
            for (int row = 0; row < 3; row++) {
                handler.processRow(result);
            }
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class), any(Object[].class));
        ProjectInfoImportExportDao importExportDao = new ProjectInfoImportExportDao();
        ReflectionTestUtils.setField(importExportDao, "jdbcTemplate", jdbc);

        // 2. 读取一个项目的报告分区
        var rows = importExportDao.listProjectRows(ProjectInfoImportExportTable.REPORT, 16);

        // 3. SQL 不含排序子句，结果在程序内按 ID 升序排列
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowCallbackHandler.class), any(Object[].class));
        assertFalse(sql.getValue().toUpperCase(Locale.ROOT).contains("ORDER BY"), sql.getValue());
        assertEquals(List.of(10L, 20L, 30L), List.of(rows.get(0).path("id").asLong(),
                rows.get(1).path("id").asLong(), rows.get(2).path("id").asLong()));
    }
}
