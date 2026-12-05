package org.huangry.colorful.geo.platform.application.login.model;

import java.time.LocalDateTime;

/**
 * <pre>
 * 一个内容平台在本系统里保存的浏览器登录状态
 *
 * 约束：
 * - 只是已保存的结论，不代表此刻平台上的会话一定有效；不含登录会话、Cookie 等凭据
 * </pre>
 *
 * @param platformType 平台标识，与发布、预发布接口里的平台取值一致
 * @param platformName 平台中文名
 * @param supported 本系统是否接入了该平台的浏览器登录
 * @param status 登录状态：NOT_SUPPORTED 未接入，NOT_LOGGED_IN 未登录，LOGGED_IN 已登录，EXPIRED 登录已失效
 * @param accountName 已登录的平台账号名，未登录时为 null
 * @param lastCheckedAt 最后一次确认登录状态的时间，从未确认时为 null
 */
public record PlatformLoginStatusResponse(
        String platformType,
        String platformName,
        boolean supported,
        String status,
        String accountName,
        LocalDateTime lastCheckedAt) {
}
