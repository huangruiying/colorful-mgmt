"use strict";
/** 只读展示格式；不转换接口数据，不修改存储时间或时区。 */
(() => {
    /**
     * 全站统一的时间写法“2026-12-01 09:43:00”：按浏览器本地时区、24 小时制，月日时分秒补足两位，不显示毫秒。
     * 接口返回的不带时区的时间（如“2026-12-01T09:43:00.123456”）按本地时间理解，显示的数字与原文一致。
     * @param {string|Date|null|undefined} value 接口返回的时间字符串或 Date
     * @return {string} 格式化后的时间；缺失或无法识别时为“—”，不显示 1970 或 Invalid Date
     */
    function dateTime(value) {
        if (value == null || value === "") {
            return "—";
        }
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) {
            return "—";
        }
        const pad = number => String(number).padStart(2, "0");
        return date.getFullYear() + "-" + pad(date.getMonth() + 1) + "-" + pad(date.getDate())
            + " " + pad(date.getHours()) + ":" + pad(date.getMinutes()) + ":" + pad(date.getSeconds());
    }
    window.AdminFormat = Object.freeze({dateTime});
})();
