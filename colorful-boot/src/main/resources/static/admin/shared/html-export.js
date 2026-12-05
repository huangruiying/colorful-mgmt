"use strict";
/**
 * 把一段页面内容保存为可离线打开的独立 HTML 文件；内容、文件名和导出网页需要的交互脚本由业务模块决定。
 * <p>不请求业务接口。唯一会读取的是页面样式里声明的字体文件（站内静态文件）：导出网页脱离站点后加载不到它，
 * 要把文件内容写进网页，导出的网页才和系统里显示同样的字体。</p>
 */
(() => {
    /**
     * 生成独立网页并触发浏览器下载：内联当前页面的样式和字体，去掉无法在导出网页中使用的按钮。
     * @param {HTMLElement} content 要导出的完整内容；导出的是副本，页面上的内容不受影响
     * @param {{title:string, bodyClass:string, script?:string}} options title 同时作为网页标题和下载文件名；
     *     bodyClass 让页面样式在导出网页中同样生效；script 为导出网页需要的交互脚本源码，内联到正文末尾，不传则是纯静态网页
     * @return {Promise<void>} 交给浏览器下载后完成；字体文件读取失败时以该错误拒绝，不下载缺字体的网页
     */
    async function downloadPage(content, {title, bodyClass, script}) {
        // 1. 先取样式：其中的字体文件要读进来，读不到就在这里失败，后面不再组装
        const styles = await collectPageStyles();

        // 2. 复制内容并去掉按钮：按钮的点击处理在系统页面的脚本里，导出网页中点击不会有反应
        const copy = content.cloneNode(true);
        copy.querySelectorAll("button").forEach(button => button.remove());

        // 3. 用独立文档组装网页，标题与正文经 DOM 序列化转义，不拼接 HTML 字符串
        const page = document.implementation.createHTMLDocument(title);
        const charset = page.createElement("meta");
        charset.setAttribute("charset", "UTF-8");
        const viewport = page.createElement("meta");
        viewport.name = "viewport";
        viewport.content = "width=device-width, initial-scale=1";
        const style = page.createElement("style");
        style.textContent = styles;
        page.head.prepend(charset, viewport);
        page.head.append(style);
        page.body.className = bodyClass;
        // 导出的网页沿用页面当前选的那套配色（见 shared/theme-preview.js）；选原来的藏青金时页面上没有这个属性
        if (document.documentElement.dataset.theme) page.documentElement.dataset.theme = document.documentElement.dataset.theme;
        page.body.append(page.importNode(copy, true));
        // 交互脚本由调用方写死在代码中，不含接口返回的内容
        if (script) {
            const scriptNode = page.createElement("script");
            scriptNode.textContent = script;
            page.body.append(scriptNode);
        }

        // 4. 以文件形式下载；部分浏览器在点击后才异步读取文件，下载地址延后释放
        const html = "<!doctype html>\n" + page.documentElement.outerHTML;
        const url = URL.createObjectURL(new Blob([html], {type:"text/html;charset=utf-8"}));
        const link = document.createElement("a");
        link.href = url;
        link.download = title + ".html";
        document.body.append(link);
        link.click();
        link.remove();
        setTimeout(() => URL.revokeObjectURL(url));
    }

    /**
     * @return {Promise<string>} 当前页面已加载的全部样式规则文本；导出网页脱离站点打开，外链样式无法加载，需要内联。
     *     字体声明里的字体文件地址换成文件内容本身
     */
    async function collectPageStyles() {
        const rules = [];
        for (const sheet of document.styleSheets) {
            for (const rule of sheet.cssRules) {
                rules.push(rule instanceof CSSFontFaceRule ? await embedFontFiles(rule, sheet.href) : rule.cssText);
            }
        }
        return rules.join("\n");
    }

    /**
     * 把一条字体声明里引用的字体文件读出来，换成写在网页里的数据地址。
     * 读的是站内静态文件，不是业务接口，所以不走只处理 JSON 接口的 AdminHttp.requestJson。
     * @param {CSSFontFaceRule} rule 字体声明
     * @param {string|null} sheetUrl 声明所在样式文件的地址，字体文件的相对地址按它解析；写在页面里的样式为 null，按页面地址解析
     * @return {Promise<string>} 字体文件已写进去的声明文本；声明里没有文件地址或已经是数据地址时原样返回
     * @throws {Error} 字体文件读不到；登录过期时请求会被转到登录页，也按读不到处理，避免把登录页当成字体写进去
     */
    async function embedFontFiles(rule, sheetUrl) {
        let text = rule.cssText;
        for (const [reference, , address] of rule.cssText.matchAll(/url\(\s*(["']?)([^"')]+)\1\s*\)/g)) {
            if (address.startsWith("data:")) continue;
            const response = await fetch(new URL(address, sheetUrl || document.baseURI), {credentials:"same-origin"});
            if (!response.ok || response.redirected) throw new Error("字体文件读取失败，请刷新页面后重试");
            text = text.replace(reference, 'url("' + await readAsDataUrl(await response.blob()) + '")');
        }
        return text;
    }

    /**
     * @param {Blob} blob 文件内容
     * @return {Promise<string>} 可以直接写进网页的数据地址（data: 开头）
     */
    function readAsDataUrl(blob) {
        return new Promise((resolve, reject) => {
            const reader = new FileReader();
            reader.onload = () => resolve(reader.result);
            reader.onerror = () => reject(new Error("字体文件读取失败，请刷新页面后重试"));
            reader.readAsDataURL(blob);
        });
    }

    window.AdminHtmlExport = Object.freeze({downloadPage});
})();
