package org.huangry.colorful.geo.project.domain.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.common.model.PageQuery;
import org.huangry.colorful.geo.project.infrastructure.repository.GeoProjectInfoDao;
import org.huangry.colorful.geo.project.infrastructure.repository.entity.GeoProjectInfoEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.net.URI;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * <pre>
 * 项目基础档案领域服务：校验并保存项目资料，提供列表查询，以及删除项目时锁定项目和删除档案这一行
 *
 * 负责：
 * - 创建项目：校验必填资料、长度、列表和官网地址后保存
 * - 列表查询与计数：按名称筛选，最新创建的在前
 * - 删除项目用例中属于项目档案的两步：锁定项目、删除档案行
 * - 官网地址的校验规则，创建项目、智能推荐和项目数据导入共用
 *
 * 核心入口：
 * - createProject(...)、listProjects(...)、countProjects(...)：项目列表页操作时由 ProjectBusiness 调用
 * - lockProject(...)、deleteProject(...)：ProjectDeletionBusiness.deleteProject 在同一事务里先后调用
 * - validateProjectWebsiteUrl(...)：ProjectBusiness 智能推荐前、ProjectInfoImportExportValidator 校验导入文件时调用
 * - 继承的 getById(...)、listByIds(...)：DiagnosisPlanBusiness 取方案所属项目的名称、取制题用的项目资料时调用
 *
 * 约束：
 * - lockProject、deleteProject 必须在调用方事务内执行，行锁持有到事务结束
 *
 * 不负责：
 * - 删除项目名下的诊断数据（DiagnosisProjectDataDeleter，由 ProjectDeletionBusiness 调用）
 * - 调用模型推荐资料（ProjectProfileSuggestService）
 * - 执行分析任务
 * </pre>
 */
@Service
@Slf4j
public class GeoProjectInfoService extends ServiceImpl<GeoProjectInfoDao, GeoProjectInfoEntity> {

    /** 校验并持久化项目；返回数据库生成的 ID 与时间，失败则回滚。 */
    @Transactional
    public GeoProjectInfoEntity createProject(GeoProjectInfoEntity project) {
        // 1. 校验必填资料及长度，确保档案可作为后续任务的基础输入。
        validateProject(project);
        // 2. 新建记录的标识与时间由数据库生成，JSON 列由类型处理器负责。
        project.setId(null);
        project.setCreatedAt(null);
        project.setUpdatedAt(null);
        if (!save(project)) throw new IllegalStateException("项目创建失败");
        // 3. 回读数据库生成的标识及时间。
        return getById(project.getId());
    }

    /**
     * 项目列表查询，可按名称筛选，最新创建的在前。
     *
     * @param pageQuery 已校验的分页参数及项目名称关键词
     * @return 当前页项目
     */
    public List<GeoProjectInfoEntity> listProjects(PageQuery pageQuery) {
        return list(buildProjectQuery(pageQuery.keyword()).orderByDesc(GeoProjectInfoEntity::getId)
                .last(pageQuery.limitClause()));
    }

    /** 使用与列表相同的筛选条件统计项目数量。 */
    public long countProjects(String keyword) {
        return count(buildProjectQuery(keyword));
    }

    /** 绑定名称查询参数；用户输入不拼入 SQL。 */
    private LambdaQueryWrapper<GeoProjectInfoEntity> buildProjectQuery(String keyword) {
        return new LambdaQueryWrapper<GeoProjectInfoEntity>().like(keyword != null && !keyword.isBlank(),
                GeoProjectInfoEntity::getName, keyword);
    }

    /**
     * 锁定待删除的项目并确认它存在，阻止并发新建方案挂到该项目；删除项目用例的第一步。
     * <p>行锁持有到调用方事务结束，必须在 ProjectDeletionBusiness.deleteProject 的事务内调用。</p>
     *
     * @param projectId 项目 ID
     * @throws NoSuchElementException 项目不存在
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockProject(long projectId) {
        // 加行锁读取项目，锁持有到调用方事务结束
        GeoProjectInfoEntity project = getOne(new LambdaQueryWrapper<GeoProjectInfoEntity>()
                .select(GeoProjectInfoEntity::getId).eq(GeoProjectInfoEntity::getId, projectId).last("FOR UPDATE"));
        // 项目不存在时拒绝，调用方不再继续删除诊断数据
        if (project == null) {
            throw new NoSuchElementException("项目不存在");
        }
    }

    /**
     * 删除项目档案这一行，只写 geo_project_info；删除项目用例的最后一步。
     * <p>项目名下的诊断数据由 ProjectDeletionBusiness.deleteProject 在同一事务里先行删除，本方法不处理；
     * 仍有诊断方案引用该项目时因外键约束失败，随调用方事务整体回滚。</p>
     *
     * @param projectId 已锁定的项目 ID
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteProject(long projectId) {
        removeById(projectId);
        log.info("删除项目完成 projectId={}", projectId);
    }

    /**
     * 校验并规范化项目必填资料、URL 与可选配置，防止无效资料或超长字段落库。
     * @param project 待保存项目资料
     * @throws IllegalArgumentException 必填项、长度、列表或地址不符合要求
     */
    private void validateProject(GeoProjectInfoEntity project) {
        // 1. 必填项为空或超过字段容量时，拒绝创建不完整档案。
        project.setName(validateText(project.getName(), "项目名称", 200, true));
        project.setWebsiteUrl(validateText(project.getWebsiteUrl(), "官网或资料 URL", 2048, true));
        project.setIndustry(validateText(project.getIndustry(), "行业或品类", 200, true));
        project.setCoreFeatures(validateText(project.getCoreFeatures(), "核心功能", 5000, true));
        project.setTargetAudience(validateText(project.getTargetAudience(), "目标用户群体", 5000, true));
        // 2. URL 只保存 HTTP(S) 资料地址，不在创建时抓取远程页面。
        validateProjectWebsiteUrl(project.getWebsiteUrl());
        // 3. 可选字段保留空值，列表统一为空数组并限制单项长度。
        project.setTargetMarket(validateText(project.getTargetMarket(), "目标市场", 200, false));
        project.setTargetLanguage(validateText(project.getTargetLanguage(), "目标语言", 100, false));
        project.setSellingPoints(validateText(project.getSellingPoints(), "核心卖点", 5000, false));
        project.setPricing(validateText(project.getPricing(), "价格说明", 2000, false));
        project.setAliases(validateEntries(project.getAliases(), "别名或品牌名"));
        project.setCompetitors(validateEntries(project.getCompetitors(), "主要竞品"));
        project.setKeywords(validateEntries(project.getKeywords(), "目标关键词"));
    }

    /** 返回去除首尾空白的字段；必填空值与超长内容返回明确输入错误。 */
    private String validateText(String value, String label, int maxLength, boolean required) {
        String text = value == null ? null : value.strip();
        if (required && (text == null || text.isEmpty())) throw new IllegalArgumentException("请填写" + label);
        if (text != null && text.length() > maxLength) throw new IllegalArgumentException(label + "最多 " + maxLength + " 字符");
        return text;
    }

    /** 校验可选列表，每项最多 200 字符，最多 50 项，去除重复值。 */
    private List<String> validateEntries(List<String> entries, String label) {
        if (entries == null) return List.of();
        if (entries.size() > 50) throw new IllegalArgumentException(label + "最多 50 项");
        return entries.stream().map(value -> validateText(value, label, 200, true)).distinct().toList();
    }

    /**
     * 项目创建与迁移共用的资料地址校验，不访问远程页面。
     * @param value 官网或资料地址
     * @throws IllegalArgumentException 地址不是有效的 HTTP(S) 地址
     */
    public void validateProjectWebsiteUrl(String value) {
        try {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException();
            }
            URI uri = URI.create(value);
            // 两个入口采用同一协议和主机边界，不允许文件绕过页面输入约束
            if (uri.getHost() == null || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("官网或资料 URL 必须是有效的 HTTP(S) 地址");
        }
    }
}
