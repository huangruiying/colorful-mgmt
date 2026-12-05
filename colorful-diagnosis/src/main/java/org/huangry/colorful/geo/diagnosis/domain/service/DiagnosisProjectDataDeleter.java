package org.huangry.colorful.geo.diagnosis.domain.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisPlanChannelDao;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisPlanDao;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisPlanQuestionDao;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisReportDao;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisReportResultAnalysisDao;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisTaskDao;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.GeoDiagnosisTaskResultDao;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisPlanChannelEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisPlanEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisPlanQuestionEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisReportEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisReportResultAnalysisEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisTaskEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisTaskResultEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * <pre>
 * 删除项目时清理该项目的全部诊断数据：诊断方案、方案问题、方案渠道、诊断任务、诊断结果、诊断报告和回答分析
 *
 * 负责：
 * - 锁定项目下的方案和任务，阻止删除期间并发新建任务或生成报告
 * - 按外键依赖顺序删除七张诊断表中属于该项目的行
 *
 * 核心入口：
 * - deleteProjectDiagnosisData(...)：项目列表页删除项目时，ProjectDeletionBusiness.deleteProject 锁定项目之后调用
 *
 * 约束：
 * - 必须在调用方事务内执行，行锁持有到事务结束；任一步失败随调用方事务整体回滚
 * - 任务按“执行时属于该项目”和“来自该项目当前的方案”两条路径归属，与项目导出范围一致
 * - 不论任务和报告是否仍在执行都删除；后台执行器写回时因记录不存在而失败，由执行器记录中断日志
 *
 * 不负责：
 * - 锁定和删除项目档案本身（GeoProjectInfoService）
 * - 模型渠道、内容优化与发布记录，这些不随项目删除
 * </pre>
 */
@Component
@Slf4j
public class DiagnosisProjectDataDeleter {
    @Resource
    private GeoDiagnosisPlanDao planDao;
    @Resource
    private GeoDiagnosisPlanQuestionDao questionDao;
    @Resource
    private GeoDiagnosisPlanChannelDao planChannelDao;
    @Resource
    private GeoDiagnosisTaskDao taskDao;
    @Resource
    private GeoDiagnosisTaskResultDao taskResultDao;
    @Resource
    private GeoDiagnosisReportDao reportDao;
    @Resource
    private GeoDiagnosisReportResultAnalysisDao reportResultAnalysisDao;

    /**
     * 删除项目的全部诊断数据，不论任务和报告是否仍在执行。
     * <p>写入：删除回答分析、诊断报告、诊断结果、诊断任务、方案问题、方案渠道、诊断方案七张表中属于该项目的行；
     * 任务按项目 ID 或所属方案筛选，与项目导出口径一致。在调用方事务内执行，任一步失败随调用方整体回滚。</p>
     * <p>后台正在执行的任务或报告写回时因记录不存在而失败，由执行器记录中断日志。</p>
     *
     * @param projectId 已由调用方锁定的项目 ID
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteProjectDiagnosisData(long projectId) {
        // 1. 项目已由调用方锁定，这里依次锁定方案和任务，删除期间新建任务或报告会等待并因外键失效被拒绝
        List<Long> planIds = lockPlanIds(projectId);
        List<Long> taskIds = lockTaskIds(projectId, planIds);

        // 2. 先删任务及其下的结果、报告、回答分析，再删方案及其子表，满足外键依赖
        deleteTasks(taskIds);
        deletePlans(planIds);
        log.info("删除项目的诊断数据完成 projectId={}, planCount={}, taskCount={}", projectId, planIds.size(), taskIds.size());
    }

    /**
     * 锁定项目下的诊断方案，阻止并发新建任务挂到这些方案。
     *
     * @param projectId 项目 ID
     * @return 项目下的方案 ID，没有方案时为空列表
     */
    private List<Long> lockPlanIds(long projectId) {
        return planDao.selectList(new LambdaQueryWrapper<GeoDiagnosisPlanEntity>()
                        .select(GeoDiagnosisPlanEntity::getId).eq(GeoDiagnosisPlanEntity::getProjectId, projectId)
                        .last("FOR UPDATE"))
                .stream().map(GeoDiagnosisPlanEntity::getId).toList();
    }

    /**
     * 锁定项目的诊断任务，阻止并发生成报告或重新发起任务。
     *
     * @param projectId 项目 ID
     * @param planIds 项目下的方案 ID
     * @return 执行时属于该项目或来自其方案的任务 ID，没有任务时为空列表
     */
    private List<Long> lockTaskIds(long projectId, List<Long> planIds) {
        // 方案可改挂其他项目，任务按执行时项目和当前所属方案两条路径归属，与导出范围一致
        return taskDao.selectList(new LambdaQueryWrapper<GeoDiagnosisTaskEntity>()
                        .select(GeoDiagnosisTaskEntity::getId)
                        .eq(GeoDiagnosisTaskEntity::getProjectId, projectId)
                        .or(!planIds.isEmpty(), query -> query.in(GeoDiagnosisTaskEntity::getPlanId, planIds))
                        .last("FOR UPDATE"))
                .stream().map(GeoDiagnosisTaskEntity::getId).toList();
    }

    /**
     * 删除任务及其下的回答分析、诊断报告和诊断结果。
     *
     * @param taskIds 待删除的任务 ID
     */
    private void deleteTasks(List<Long> taskIds) {
        if (taskIds.isEmpty()) {
            return;
        }
        // 1. 回答分析挂在报告下：先找出这些任务的报告，按报告删回答分析，再删报告
        List<Long> reportIds = reportDao.selectList(new LambdaQueryWrapper<GeoDiagnosisReportEntity>()
                        .select(GeoDiagnosisReportEntity::getId).in(GeoDiagnosisReportEntity::getTaskId, taskIds))
                .stream().map(GeoDiagnosisReportEntity::getId).toList();
        if (!reportIds.isEmpty()) {
            reportResultAnalysisDao.delete(new LambdaQueryWrapper<GeoDiagnosisReportResultAnalysisEntity>()
                    .in(GeoDiagnosisReportResultAnalysisEntity::getReportId, reportIds));
            reportDao.deleteByIds(reportIds);
        }
        // 2. 报告与被分析的结果属于同一任务，回答分析删完后诊断结果不再被引用，可直接删除
        taskResultDao.delete(new LambdaQueryWrapper<GeoDiagnosisTaskResultEntity>()
                .in(GeoDiagnosisTaskResultEntity::getTaskId, taskIds));
        // 3. 最后删除任务本身
        taskDao.deleteByIds(taskIds);
    }

    /**
     * 删除诊断方案及其问题、渠道关联；渠道配置本身保留。
     *
     * @param planIds 待删除的方案 ID
     */
    private void deletePlans(List<Long> planIds) {
        if (planIds.isEmpty()) {
            return;
        }
        // 先删方案的问题和渠道关联，再删方案，满足外键依赖
        questionDao.delete(new LambdaQueryWrapper<GeoDiagnosisPlanQuestionEntity>()
                .in(GeoDiagnosisPlanQuestionEntity::getPlanId, planIds));
        planChannelDao.delete(new LambdaQueryWrapper<GeoDiagnosisPlanChannelEntity>()
                .in(GeoDiagnosisPlanChannelEntity::getPlanId, planIds));
        planDao.deleteByIds(planIds);
    }
}
