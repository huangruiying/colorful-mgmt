"use strict";
/** 管理后台唯一导航定义；根据现有页面路径渲染菜单、高亮、面包屑和退出入口，不参与业务请求。导航文字按纯文本写入，依赖 shared/dom.js。 */
(() => {
    const {element, button} = window.AdminDom;
    // 品牌名和平台名称只在这里定义。品牌名在侧栏里是毛笔字图形（见 components.css 的 .brand-wordmark），这里的文字给读屏用，
    // 诊断报告抬头的「出具方」也取它。原来叫「船亿汇」，2026-12-01 用户要求去掉「汇」
    const brandName = "船亿";
    const platformName = "内容运营工作台";
    // 分组的 icon 是图标名，图形在 styles.css 的 [data-icon] 规则里；页面项不带图标，当前页面由左侧金线标出。
    // 新建、编辑类表单做成所在列表页上的弹窗，不单独占菜单（2026-12-02 用户要求，项目创建、模型配置因此移除）
    const groups = [
        {title:"项目管理", icon:"project", pages:[
            {file:"projects.html", title:"项目列表"}
        ]},
        {title:"资产诊断", icon:"diagnosis", pages:[
            {file:"diagnose.html", title:"诊断方案"},
            {file:"diagnosis-tasks.html", title:"诊断任务"},
            {file:"history-report.html", title:"诊断报告"}
        ]},
        {title:"内容投放", icon:"content", pages:[
            {file:"contents.html", title:"内容优化记录"},
            {file:"publications.html", title:"发布记录"},
            {file:"effect-recovery.html", title:"效果回收"}
        ]},
        {title:"基础配置", icon:"settings", pages:[
            {file:"project-info-import-export.html", title:"数据导入导出"},
            {file:"models.html", title:"模型列表"},
            {file:"prompt-templates.html", title:"提示词管理"},
            {file:"browser-login.html", title:"浏览器登录管理"},
            {file:"mcp-access-tokens.html", title:"MCP 令牌"}
        ]}
    ];

    /** 创建装饰图形：不含文字，不进入屏幕阅读器的链接名称；传入图标名时由样式按名称画出图形。 */
    function decoration(className, iconName) {
        const node = element("span", className);
        node.setAttribute("aria-hidden", "true");
        if (iconName) node.setAttribute("data-icon", iconName);
        return node;
    }

    /** 创建站内页面链接；页面路径保持原值，仅资源发布版本统一维护。 */
    function pageLink(page, className) {
        const link = element("a", className);
        link.href = "./" + page.file + "?v=20261126-navy1";
        return link;
    }

    /** 只展开当前页面所属分组，其他分组仍由原生 details 控制，不引入额外导航状态。 */
    function renderGroup(group, currentFile) {
        const selected = group.pages.some(page => page.file === currentFile);
        const details = element("details", "navigation-group" + (selected ? " active" : ""));
        details.open = selected;
        const summary = element("summary", "navigation-group-label");
        summary.append(decoration("navigation-icon", group.icon), element("span", null, group.title), decoration("navigation-caret", "chevron"));
        const items = element("div", "navigation-subitems");
        for (const page of group.pages) {
            const active = page.file === currentFile;
            const link = pageLink(page, "navigation-item" + (active ? " active" : ""));
            if (active) link.setAttribute("aria-current", "page");
            link.append(element("span", null, page.title));
            items.append(link);
        }
        details.append(summary, items);
        return details;
    }

    /** 渲染当前页面的导航和面包屑；页面标题、正文和业务脚本由原页面保留。 */
    function render(sidebar, currentFile) {
        // 品牌区：左边是 Logo，右边上面是品牌名、下面是平台名称。
        // 品牌名暂用思源黑体的文字（2026-12-01 用户要求先看看效果）；换回毛笔字时把 element("span", "brand-text", brandName) 改回 decoration("brand-wordmark")
        const brand = pageLink({file:"contents.html"}, "brand");
        brand.setAttribute("aria-label", brandName + " " + platformName + "首页");
        brand.append(decoration("brand-logo"), element("span", "brand-text", brandName), element("strong", "brand-name", platformName));
        const nav = element("nav", "navigation");
        nav.setAttribute("aria-label", "功能菜单");
        nav.append(...groups.map(group => renderGroup(group, currentFile)));
        sidebar.replaceChildren(brand, nav);

        const group = groups.find(group => group.pages.some(page => page.file === currentFile));
        const breadcrumb = document.querySelector(".breadcrumb");
        if (group && breadcrumb) {
            const page = group.pages.find(page => page.file === currentFile);
            breadcrumb.replaceChildren(document.createTextNode(group.title + " "), element("span", null, "/"), document.createTextNode(" "), element("strong", null, page.title));
        }
        renderLogout(document.querySelector(".topbar-label"));
    }

    /** 在顶栏右侧放置退出按钮；页面没有顶栏时不渲染。 */
    function renderLogout(topbarLabel) {
        if (!topbarLabel) return;
        topbarLabel.append(button("退出", logout, "logout-button"));
    }

    /** 以表单提交退出，服务端清除会话后跳转登录页；退出属于写操作，需附带跨站令牌。 */
    function logout() {
        const form = element("form");
        form.method = "post";
        form.action = "../logout";
        const token = element("input");
        token.type = "hidden";
        token.name = "_csrf";
        token.value = window.AdminHttp.csrfToken();
        form.append(token);
        document.body.append(form);
        form.submit();
    }

    const sidebar = document.querySelector("[data-admin-navigation]");
    if (sidebar) render(sidebar, window.location.pathname.split("/").pop());
    window.AdminNavigation = Object.freeze({render, brandName});
})();
