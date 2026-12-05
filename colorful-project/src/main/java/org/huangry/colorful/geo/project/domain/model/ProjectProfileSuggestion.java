package org.huangry.colorful.geo.project.domain.model;

import java.util.List;

/**
 * <pre>
 * 智能创建项目时，模型按名称和官网推荐的各项资料候选
 *
 * 负责：
 * - 承载项目档案除名称、官网外十个字段的候选，每个字段是一组可单独采用的短语或句子
 *
 * 约束：
 * - 只是推荐，不代表事实已核验；用户在页面上点选、补充后，才作为创建项目的资料提交
 * - 候选已去空白、去重并限制条数；某个字段没有可用候选时为空列表，不为 null
 * </pre>
 *
 * @param industry 行业或品类，页面选中后用顿号连成一段
 * @param coreFeatures 核心功能，每条一句，页面选中后每条一行
 * @param targetAudience 目标用户群体及需求，每条一句，页面选中后每条一行
 * @param aliases 别名、简称、中英文名，不含项目名称本身
 * @param competitors 主要竞品的品牌名
 * @param targetMarket 目标市场（国家或地区），页面选中后用顿号连成一段
 * @param targetLanguage 目标语言，页面选中后用顿号连成一段
 * @param sellingPoints 核心卖点，每条一句，页面选中后每条一行
 * @param pricing 价格或收费方式，每条一句，页面选中后每条一行
 * @param keywords 用户可能向 AI 助手提出的问题或关键词
 */
public record ProjectProfileSuggestion(
        List<String> industry,
        List<String> coreFeatures,
        List<String> targetAudience,
        List<String> aliases,
        List<String> competitors,
        List<String> targetMarket,
        List<String> targetLanguage,
        List<String> sellingPoints,
        List<String> pricing,
        List<String> keywords) {

    /** 保存各字段的不可变副本；null 视为没有候选。 */
    public ProjectProfileSuggestion {
        industry = copy(industry);
        coreFeatures = copy(coreFeatures);
        targetAudience = copy(targetAudience);
        aliases = copy(aliases);
        competitors = copy(competitors);
        targetMarket = copy(targetMarket);
        targetLanguage = copy(targetLanguage);
        sellingPoints = copy(sellingPoints);
        pricing = copy(pricing);
        keywords = copy(keywords);
    }

    /**
     * @param values 一个字段的候选
     * @return 不可变副本，null 时为空列表
     */
    private static List<String> copy(List<String> values) {
        return values == null ? List.of() : List.copyOf(values);
    }
}
