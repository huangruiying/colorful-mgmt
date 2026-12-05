package org.huangry.colorful.geo.content.infrastructure.client.publish.strategy.browser.baijiahao;

import org.huangry.colorful.geo.browser.infrastructure.client.playwright.PlaywrightBrowserComponent;
import org.huangry.colorful.geo.content.infrastructure.client.publish.strategy.browser.PublicationBrowserProperties;
import org.huangry.colorful.geo.common.exceptions.content.PublicationClientException;
import org.huangry.colorful.geo.platform.infrastructure.repository.PlatformBrowserLoginDao;
import org.huangry.colorful.geo.platform.infrastructure.repository.entity.PlatformBrowserLoginEntity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 验证未保存或失效的百家号数据库登录态不会触发草稿创建。 */
class BaijiahaoBrowserClientTest {

	/** 没有百家号登录记录时，不应启动浏览器。 */
	@Test
	void 未保存登录态应拒绝创建草稿() {
		PlatformBrowserLoginDao loginDao = mock(PlatformBrowserLoginDao.class);
		PlaywrightBrowserComponent browser = mock(PlaywrightBrowserComponent.class);
		BaijiahaoBrowserClient client = new BaijiahaoBrowserClient(loginDao, browser, new PublicationBrowserProperties());

		PublicationClientException exception = assertThrows(PublicationClientException.class,
				() -> client.createDraft("标题", "正文"));

		assertEquals("百家号浏览器未登录或登录态不可用，请先在浏览器登录管理中登录", exception.getMessage());
		verifyNoInteractions(browser);
	}

	/** 已失效记录即使保留 storageState，也不能再次用于发布。 */
	@Test
	void 已失效登录态应拒绝创建草稿() {
		PlatformBrowserLoginDao loginDao = mock(PlatformBrowserLoginDao.class);
		PlatformBrowserLoginEntity saved = new PlatformBrowserLoginEntity();
		saved.setLoginStatus("EXPIRED");
		saved.setStorageState("{\"cookies\":[]}");
		when(loginDao.findByPlatform("BAIJIAHAO")).thenReturn(saved);
		PlaywrightBrowserComponent browser = mock(PlaywrightBrowserComponent.class);
		BaijiahaoBrowserClient client = new BaijiahaoBrowserClient(loginDao, browser, new PublicationBrowserProperties());

		assertThrows(PublicationClientException.class, () -> client.createDraft("标题", "正文"));

		verifyNoInteractions(browser);
	}
}
