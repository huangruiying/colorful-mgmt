"use strict";
/**
 * 管理页面共用的几个建元素、写提示的小函数，各页面不再各写一份。
 * <p>文字一律写进 textContent，不当作 HTML 解析；只操作调用方给的元素，不发请求，不保存状态。</p>
 * <p>各页面在头部同步加载本脚本，页面脚本和带 defer 的公共脚本（导航、人工接管）都在它之后执行，可以在脚本顶层直接取用。</p>
 */
(() => {
    /**
     * @param {string} id 元素 id
     * @return {HTMLElement|null} 页面上该 id 的元素，没有时为 null
     */
    function byId(id) {
        return document.getElementById(id);
    }

    /**
     * 新建一个元素，可同时给类名和文字。
     * @param {string} tag 标签名
     * @param {string|null} [className] 类名，没有时传 null 或不传
     * @param {*} [text] 文字内容，按纯文本写入；不传时元素为空
     * @return {HTMLElement} 新建的元素
     */
    function element(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text != null) node.textContent = text;
        return node;
    }

    /**
     * 新建一个普通按钮（type=button，不会提交所在表单），默认是表格行内的文字链接样式。
     * @param {string} text 按钮文字
     * @param {function(MouseEvent):void} onClick 点击时执行
     * @param {string} [className] 按钮样式，默认 text-button
     * @return {HTMLButtonElement} 新建的按钮
     */
    function button(text, onClick, className = "text-button") {
        const node = element("button", className, text);
        node.type = "button";
        node.addEventListener("click", onClick);
        return node;
    }

    /**
     * 把一句提示写进页面上已有的提示元素；文字为空时隐藏它。
     * @param {string} id 提示元素的 id
     * @param {string} [text] 提示文字，不传或为空字符串时清空并隐藏
     */
    function showMessage(id, text = "") {
        const node = byId(id);
        node.textContent = text;
        node.hidden = !text;
    }

    /**
     * 判断表格的一个文字列怎么排，免得长内容把短列挤成一字一行（2026-12-03 用户要求全站表格不挤）：
     * 有网址的是链接列，在任意字符处可断；最长的值超过 16 个字的是长文字列，可以换行但保底宽度；其余（模型、类型、状态等）是短列，不换行。
     * 对应样式在 styles/components.css 的 cell-url、cell-long、cell-short。
     * @param {Array<*>} values 这一列各行的值
     * @return {string} cell-url、cell-long 或 cell-short，作为这一列单元格的样式类
     */
    function columnClass(values) {
        const texts = values.map(value => String(value ?? ""));
        if (texts.some(text => /^https?:\/\//.test(text))) return "cell-url";
        return texts.some(text => text.length > 16) ? "cell-long" : "cell-short";
    }

    window.AdminDom = Object.freeze({byId, element, button, showMessage, columnClass});
})();
