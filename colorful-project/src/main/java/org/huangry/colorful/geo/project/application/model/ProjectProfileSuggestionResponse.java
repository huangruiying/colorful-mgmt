package org.huangry.colorful.geo.project.application.model;

import lombok.Data;

import java.util.List;

/**
 * 智能创建项目时模型推荐的资料候选：项目档案除名称、官网外十个字段，每个字段一组可单独采用的候选。
 * <p>只是推荐，不代表事实已核验，也没有保存；页面点选后按创建项目的格式提交。某个字段没有候选时为空数组。</p>
 */
@Data
public class ProjectProfileSuggestionResponse {
    /** 行业或品类，页面选中后用顿号连成一段。 */
    private List<String> industry;
    /** 核心功能，每条一句，页面选中后每条一行。 */
    private List<String> coreFeatures;
    /** 目标用户群体及需求，每条一句，页面选中后每条一行。 */
    private List<String> targetAudience;
    /** 别名、简称、中英文名，不含项目名称本身。 */
    private List<String> aliases;
    /** 主要竞品的品牌名。 */
    private List<String> competitors;
    /** 目标市场（国家或地区），页面选中后用顿号连成一段。 */
    private List<String> targetMarket;
    /** 目标语言，页面选中后用顿号连成一段。 */
    private List<String> targetLanguage;
    /** 核心卖点，每条一句，页面选中后每条一行。 */
    private List<String> sellingPoints;
    /** 价格或收费方式，每条一句，页面选中后每条一行。 */
    private List<String> pricing;
    /** 用户可能向 AI 助手提出的问题或关键词。 */
    private List<String> keywords;
}
