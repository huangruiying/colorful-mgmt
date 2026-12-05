package org.huangry.colorful.geo.platform.application.login;

import org.huangry.colorful.geo.platform.application.login.model.PlatformLoginStatusResponse;
import org.huangry.colorful.geo.platform.domain.service.login.PlatformBrowserLoginService;
import org.huangry.colorful.geo.common.enums.platform.PlatformBrowserLoginStatus;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 登录状态查询只转出平台、状态、账号名和最后确认时间，不带登录方式等页面专用信息。 */
class PlatformBrowserLoginBusinessTest {

    /** 已保存的状态按平台顺序转成接口输出，状态写枚举名。 */
    @Test
    void shouldConvertSavedLoginStatuses() {
        PlatformBrowserLoginService loginService = mock(PlatformBrowserLoginService.class);
        LocalDateTime checkedAt = LocalDateTime.of(2026, 12, 3, 9, 0);
        when(loginService.listPlatforms()).thenReturn(List.of(
                new PlatformBrowserLoginService.PlatformLoginView("ZHIHU", "知乎", true, PlatformBrowserLoginStatus.LOGGED_IN,
                        "账号A", checkedAt, true, List.of("SCAN"), List.of()),
                new PlatformBrowserLoginService.PlatformLoginView("WEIBO", "微博", false, PlatformBrowserLoginStatus.NOT_SUPPORTED,
                        null, null, false, List.of(), List.of())));
        PlatformBrowserLoginBusiness business = new PlatformBrowserLoginBusiness();
        ReflectionTestUtils.setField(business, "loginService", loginService);

        List<PlatformLoginStatusResponse> statuses = business.listPlatformLoginStatuses();

        assertEquals(List.of(
                new PlatformLoginStatusResponse("ZHIHU", "知乎", true, "LOGGED_IN", "账号A", checkedAt),
                new PlatformLoginStatusResponse("WEIBO", "微博", false, "NOT_SUPPORTED", null, null)), statuses);
    }
}
