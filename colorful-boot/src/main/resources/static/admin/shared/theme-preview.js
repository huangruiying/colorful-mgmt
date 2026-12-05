"use strict";
/**
 * 配色选择（临时）：顶栏右侧放一个「配色」按钮，点开列出几套候选配色，点哪个整站就换成哪个，供用户在真实页面上比较。
 * 选定后连同 styles/theme-preview.css 一起删除，或者按用户的决定留作正式功能。
 * <p>按钮对所有登录的人都可见。所选配色只记在这台电脑这个浏览器里，不影响别人；不请求接口，不改任何数据。
 * 浏览器里没记过选择时用默认配色「墨黑正红」浅色版（用户 2026-12-01 选定）。</p>
 * <p>本脚本在页面头部同步加载：先把所选配色写到 &lt;html data-theme&gt;，页面第一次显示就是所选配色，不会先闪一下原配色。
 * 配色名与 styles/theme-preview.css 里的变量块一一对应，深色版在配色名后加 -dark。</p>
 */
(() => {
    const STORE_KEY = "admin-theme-preview";
    const DEFAULT_STATE = Object.freeze({palette:"crimson", dark:false});
    // 每项：配色名、显示名、主深色、浅色版的点缀色、深色版的点缀色；后三个只用来画选项上的小色块。
    // 第一项是原来的配色（不写 data-theme），没有深色版
    const palettes = Object.freeze([
        ["", "原来的藏青金", "#10233f", "#b89b5e", null],
        // 取自 Logo 的藏青和白，2026-12-01 加
        ["chuanyi", "船亿", "#0d2151", "#3f74d9", "#7ea2ec"],
        ["bronze", "古铜金", "#372c2e", "#de9e48", "#de9e48"],
        ["azure", "明蓝暖橙", "#1e7ab4", "#e67235", "#fce786"],
        ["indigo", "藏蓝紫黄", "#082340", "#6f63ad", "#fcf201"],
        ["graphite", "石墨青蓝", "#363538", "#408697", "#52d6f4"],
        ["mint", "靛蓝薄荷", "#2e3047", "#3bba9c", "#3bba9c"],
        ["violet", "炭灰亮紫", "#2d3032", "#9615db", "#c58cf0"],
        ["crimson", "墨黑正红", "#19171a", "#e9322e", "#ee4b47"],
        ["coral", "深灰珊瑚", "#2c2b30", "#f58f7c", "#f58f7c"]
    ]);

    // 1. 页面还没开始画之前，先把上次选的配色写上
    let state = readState();
    applyTheme();
    // 2. 页面内容就绪后放上「配色」按钮
    document.addEventListener("DOMContentLoaded", showPicker);

    /** @return {{palette:string, dark:boolean}} 浏览器里记的选择；没记过、内容损坏或配色名已不存在时为默认配色 */
    function readState() {
        try {
            const saved = JSON.parse(localStorage.getItem(STORE_KEY)) || {};
            const known = palettes.some(([key]) => key === saved.palette);
            return known ? {palette:saved.palette, dark:Boolean(saved.palette) && Boolean(saved.dark)} : {...DEFAULT_STATE};
        } catch (error) {
            return {...DEFAULT_STATE};
        }
    }

    /** 记下当前选择；选原来的藏青金也要记，否则下次打开会回到默认配色。 */
    function saveState() {
        localStorage.setItem(STORE_KEY, JSON.stringify(state));
    }

    /** 把所选配色写到 <html data-theme>；选的是原来的藏青金时去掉这个属性，预览样式不再生效。 */
    function applyTheme() {
        if (state.palette) document.documentElement.dataset.theme = state.palette + (state.dark ? "-dark" : "");
        else delete document.documentElement.dataset.theme;
    }

    /**
     * 「配色」按钮和点开后的配色列表：左列是浅色内容区的版本，右列是整页深色的版本，点一个选项整站立即换成它。
     * 平时放在顶栏右侧；弹窗打开时页面其余部分点不了，所以挪到最上层弹窗的右下角，弹窗关闭后挪回顶栏。
     */
    function showPicker() {
        const picker = element("div", null);
        picker.id = "theme-picker";
        const toggle = element("button", "theme-picker-toggle");
        toggle.type = "button";
        toggle.setAttribute("aria-haspopup", "true");
        toggle.append(element("span", "theme-picker-dot"), element("span", null, "配色"));
        const menu = element("div", "theme-picker-menu");
        menu.setAttribute("role", "group");
        menu.setAttribute("aria-label", "选择整体配色");
        menu.hidden = true;
        menu.append(element("span", "theme-picker-heading", "浅色内容区"), element("span", "theme-picker-heading", "整页深色"));
        const options = [];
        for (const [key, name, primary, lightAccent, darkAccent] of palettes) {
            menu.append(option(key, false, name, primary, lightAccent));
            // 原来的藏青金没有深色版，右列留空
            menu.append(darkAccent ? option(key, true, name, primary, darkAccent) : element("span", null));
        }
        picker.append(toggle, menu);

        /**
         * 列表里的一个选项：小色块加名称，点击即选用。
         * @param {string} key 配色名，空字符串是原来的藏青金
         * @param {boolean} dark 是否深色版
         * @param {string} name 显示名
         * @param {string} primary 主深色，画色块用
         * @param {string} accent 点缀色，画色块用
         * @return {HTMLButtonElement} 选项按钮
         */
        function option(key, dark, name, primary, accent) {
            const node = element("button", "theme-picker-option");
            node.type = "button";
            const swatch = element("span", "theme-picker-swatch"), chip = element("i");
            // 色块左边是主深色；右边浅色版是浅底，深色版是略浅一点的同色底；中间一个点缀色的圆点
            swatch.style.background = "linear-gradient(90deg, " + primary + " 0 42%, " + (dark ? "color-mix(in srgb, " + primary + " 84%, white)" : "#f5f4f1") + " 42%)";
            chip.style.background = accent;
            swatch.append(chip);
            node.append(swatch, element("span", null, name));
            node.addEventListener("click", () => { state = {palette:key, dark:Boolean(key) && dark}; applyTheme(); saveState(); refresh(); });
            options.push({node, key, dark});
            return node;
        }

        /** 标出当前选中的选项。 */
        function refresh() {
            for (const item of options) item.node.setAttribute("aria-pressed", String(item.key === state.palette && item.dark === state.dark));
        }

        /** 展开或收起配色列表。 */
        function setOpen(open) {
            menu.hidden = !open;
            toggle.setAttribute("aria-expanded", String(open));
        }

        /** 有弹窗打开时放进最上层的弹窗；否则放在顶栏右侧「退出」的前面，页面没有顶栏时放在页面上。 */
        function place() {
            const dialogs = document.querySelectorAll("dialog[open]");
            const host = dialogs.length ? dialogs[dialogs.length - 1] : document.querySelector(".topbar-label") || document.body;
            if (picker.parentNode === host) return;
            setOpen(false);
            if (host.matches(".topbar-label")) host.prepend(picker);
            else host.append(picker);
        }

        toggle.addEventListener("click", () => setOpen(menu.hidden));
        // 点到别处时收起列表；选配色时不收起，方便连着点几个比较
        document.addEventListener("click", event => { if (!picker.contains(event.target)) setOpen(false); });
        refresh();
        setOpen(false);
        place();
        // 弹窗打开或关闭时 open 属性会变，跟着重新安放按钮
        new MutationObserver(place).observe(document.body, {attributes:true, attributeFilter:["open"], subtree:true});
    }

    /**
     * @param {string} tag 标签名
     * @param {string|null} className 类名，没有时为 null
     * @param {string} [text] 文字内容
     * @return {HTMLElement} 新建的元素
     */
    function element(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text != null) node.textContent = text;
        return node;
    }
})();
