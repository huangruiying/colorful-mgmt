package org.huangry.colorful.geo.boot.application.llm;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.diagnosis.domain.service.GeoDiagnosisPlanService;
import org.huangry.colorful.geo.llm.domain.service.GeoLlmChannelService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;

/**
 * <pre>
 * 删除模型渠道的应用用例：模型还被诊断方案使用时拒绝，没有使用才删除
 *
 * 负责：
 * - 在一个事务里按顺序确认渠道存在、确认没有诊断方案在用、删除渠道
 *
 * 核心入口：
 * - deleteChannel(...)：模型列表页删除模型时由 MgmtLlmChannelController 调用
 *
 * 约束：
 * - 同时用到大模型和诊断两个模块，拆成子工程后放启动工程；大模型模块自己不引用诊断
 *
 * 不负责：
 * - 渠道的保存、查询和启停（LlmChannelBusiness）
 * - 怎么统计方案对渠道的使用（GeoDiagnosisPlanService）
 * </pre>
 */
@Service
public class LlmChannelDeletionBusiness {
    @Resource
    private GeoLlmChannelService channelService;
    @Resource
    private GeoDiagnosisPlanService planService;

    /**
     * 删除模型渠道，只删除 geo_llm_channel 中这一条记录；仍被诊断方案引用时拒绝，需先从方案中移除。
     * <p>检查与删除在同一事务。历史诊断结果和报告保存的是渠道快照，删除后仍可查看，
     * 但重试这些任务时会因渠道不存在而失败。</p>
     *
     * @param id 模型渠道 ID
     * @throws NoSuchElementException 渠道不存在
     * @throws IllegalArgumentException 渠道仍被诊断方案引用，消息带方案数量
     */
    @Transactional
    public void deleteChannel(long id) {
        // 1. 确认渠道存在，避免对不存在的记录返回成功
        if (channelService.getById(id) == null) throw new NoSuchElementException("模型渠道不存在");
        // 2. 方案仍在使用时拒绝删除，不悄悄修改用户的诊断方案
        long planCount = planService.countPlansUsingChannel(id);
        if (planCount > 0) {
            throw new IllegalArgumentException("该模型正被 " + planCount + " 个诊断方案使用，请先从方案中移除");
        }
        // 3. 删除渠道记录
        channelService.removeById(id);
    }
}
