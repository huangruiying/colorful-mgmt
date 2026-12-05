package org.huangry.colorful.geo.boot.infrastructure.config.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/**
 * <pre>
 * 后台页面字体文件的浏览器缓存设置
 *
 * 负责：
 * - 让浏览器把后台页面用的字体文件（思源黑体，两个文件共约 2.3MB）缓存 30 天，不必每打开一个页面就重新下载
 *
 * 核心入口：
 * - addResourceHandlers(...)：Spring MVC 启动时调用一次，登记字体目录的访问地址与缓存时间
 *
 * 约束：
 * - 只对字体目录生效；页面、脚本、样式等其他静态文件仍按安全配置的默认值不缓存，保证发版后立即看到新内容
 * - 字体文件名带版本号，更换字体文件时改文件名，浏览器才会取新文件
 * - 缓存只允许存在用户自己的浏览器里，不允许中间代理保存：字体目录要登录后才能访问
 *
 * 不负责：
 * - 字体目录是否需要登录（AdminSecurityConfig，本类不放行任何地址）
 * - 页面使用哪种字体（static/admin/styles/components.css 里的字体声明）
 * </pre>
 */
@Configuration
public class AdminFontCacheConfig implements WebMvcConfigurer {

    /** 字体文件的访问地址，对应 static/admin/vendor/fonts 目录。 */
    static final String FONT_URL_PATTERN = "/admin/vendor/fonts/**";

    /** 字体文件在类路径中的位置。 */
    private static final String FONT_LOCATION = "classpath:/static/admin/vendor/fonts/";

    /** 字体文件在浏览器里的缓存时间，单位天。 */
    private static final long FONT_CACHE_DAYS = 30;

    /**
     * 登记字体目录的访问地址，并给它单独设置浏览器缓存时间。
     * 这条登记比默认的静态文件登记更具体，字体请求由它处理；它写了缓存响应头后，安全配置就不再给这个响应加“不缓存”。
     *
     * @param registry Spring MVC 静态资源注册表
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(FONT_URL_PATTERN)
                .addResourceLocations(FONT_LOCATION)
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(FONT_CACHE_DAYS)).cachePrivate());
    }
}
