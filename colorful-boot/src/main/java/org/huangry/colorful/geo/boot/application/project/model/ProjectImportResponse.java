package org.huangry.colorful.geo.boot.application.project.model;

import java.util.Map;

/**
 * <pre>
 * 项目文件导入结果：新项目 ID、名称和各分区实际写入的行数
 *
 * 约束：
 * - 不返回完整文件或渠道资料
 * </pre>
 * @param projectId 新项目 ID，字符串避免浏览器整数精度损失
 * @param projectName 项目名称
 * @param counts 各文件分区写入数量，不包含历史问题的临时 ID 预留行；方案渠道不导入，没有这一项
 */
public record ProjectImportResponse(String projectId, String projectName, Map<String, Integer> counts) { }
