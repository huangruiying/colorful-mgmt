package org.huangry.colorful.geo.application.project.model;

import lombok.Data;

/** 智能创建项目时请求推荐资料的输入：只有项目名称和官网地址，其余资料由模型推荐。 */
@Data
public class SuggestProjectProfileRequest {
    /** 项目或产品名称，必填，最多 200 字符。 */
    private String name;
    /** 官网或资料 URL，必填，HTTP(S) 地址；只作为数据交给模型，服务端不抓取。 */
    private String websiteUrl;
}
