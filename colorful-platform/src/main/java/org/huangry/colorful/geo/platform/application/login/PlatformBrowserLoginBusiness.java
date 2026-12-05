package org.huangry.colorful.geo.platform.application.login;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.platform.application.login.model.PlatformLoginStatusResponse;
import org.huangry.colorful.geo.platform.domain.service.login.PlatformBrowserLoginService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * <pre>
 * 平台浏览器登录的应用用例：查询各内容平台已保存的登录状态
 *
 * 负责：
 * - 调用登录领域服务读取各平台的已保存状态，转成只含状态和账号名的接口输出
 *
 * 核心入口：
 * - listPlatformLoginStatuses()：MCP 工具 list_platform_login_statuses 调用，agent 在建草稿前确认平台是否已登录
 *
 * 约束：
 * - 只读数据库里保存的结论，不访问平台网站、不打开浏览器
 *
 * 不负责：
 * - 登录、短信验证、扫码、主动检测（仍由管理页经 MgmtPlatformLoginController 直接调用领域服务，本次不改）
 * </pre>
 */
@Service
public class PlatformBrowserLoginBusiness {
    @Resource
    private PlatformBrowserLoginService loginService;

    /**
     * 各平台已保存的登录状态，按平台枚举顺序。
     *
     * @return 全部平台的登录状态，含未接入的平台
     */
    public List<PlatformLoginStatusResponse> listPlatformLoginStatuses() {
        return loginService.listPlatforms().stream()
                .map(platform -> new PlatformLoginStatusResponse(platform.platformType(), platform.platformName(),
                        platform.supported(), platform.status().name(), platform.accountName(), platform.lastCheckedAt()))
                .toList();
    }
}
