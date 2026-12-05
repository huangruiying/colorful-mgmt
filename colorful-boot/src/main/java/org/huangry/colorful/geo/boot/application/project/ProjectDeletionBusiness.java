package org.huangry.colorful.geo.boot.application.project;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.diagnosis.domain.service.DiagnosisProjectDataDeleter;
import org.huangry.colorful.geo.project.domain.service.GeoProjectInfoService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * <pre>
 * 删除项目的应用用例：把项目连同它名下的全部诊断数据一起删除
 *
 * 负责：
 * - 在一个事务里按顺序锁定项目、删除项目的诊断数据、删除项目档案
 *
 * 核心入口：
 * - deleteProject(...)：项目列表页删除项目时由 MgmtProjectInfoController 调用
 *
 * 约束：
 * - 三步必须在同一事务，任一步失败全部回滚
 * - 同时用到项目和诊断两个模块，拆成子工程后放启动工程；项目模块自己不引用诊断
 *
 * 不负责：
 * - 项目的创建、查询和智能推荐（ProjectBusiness）
 * - 诊断数据的加锁与删除顺序（DiagnosisProjectDataDeleter）
 * </pre>
 */
@Service
public class ProjectDeletionBusiness {
    @Resource
    private GeoProjectInfoService projectService;
    @Resource
    private DiagnosisProjectDataDeleter diagnosisDataDeleter;

    /**
     * 删除项目及其全部诊断方案、任务、诊断结果、报告和回答分析，执行中的任务和报告一并删除。
     * <p>三步在同一事务：锁定项目、删除项目的诊断数据、删除项目档案；任一步失败全部回滚。
     * 不删除模型渠道、内容优化与发布记录。</p>
     *
     * @param projectId 项目 ID
     * @throws java.util.NoSuchElementException 项目不存在
     */
    @Transactional
    public void deleteProject(long projectId) {
        // 1. 先锁定项目并确认存在，删除期间新建方案会等待，随后因项目已删除被外键拒绝
        projectService.lockProject(projectId);
        // 2. 删除项目的诊断数据；这些数据通过外键引用项目，必须先于项目档案删除
        diagnosisDataDeleter.deleteProjectDiagnosisData(projectId);
        // 3. 最后删除项目档案
        projectService.deleteProject(projectId);
    }
}
