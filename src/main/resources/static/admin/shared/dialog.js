"use strict";
/** 原生 dialog 的关闭入口、滚动锁和表单弹窗的未保存确认；业务模块负责保存中的判断、子窗口与请求清理。 */
(() => {
    /**
     * 为一组窗口绑定 ESC、遮罩和关闭清理；按钮关闭仍使用原生 close，统一触发 onClose。
     * @param {HTMLDialogElement[]} dialogs 当前页面的窗口
     * @param {{canClose:function(HTMLDialogElement):boolean, onClose:function(HTMLDialogElement):void}} options 业务关闭条件和清理动作
     */
    function bind(dialogs, {canClose, onClose}) {
        for (const dialog of dialogs) {
            // ESC 由这里接管：Chrome 在一次拦下关闭之后、用户在页面上没有别的操作前，下一次 ESC 不让拦，窗口照关，
            // 「填了内容先确认」会因此失效（2026-12-02 实测）。在按键上处理就不受这个限制；输入法选字中按 ESC 是取消选字，不处理。
            dialog.addEventListener("keydown", event => {
                if (event.key !== "Escape" || event.isComposing || event.target.closest("dialog") !== dialog) {
                    return;
                }
                event.preventDefault();
                if (canClose(dialog)) {
                    dialog.close();
                }
            });
            // 焦点不在窗口里时 ESC 仍走浏览器的取消事件
            dialog.addEventListener("cancel", event => {
                if (!canClose(dialog)) {
                    event.preventDefault();
                }
            });
            dialog.addEventListener("click", event => {
                const bounds = dialog.getBoundingClientRect();
                const outside = event.clientX < bounds.left || event.clientX > bounds.right
                    || event.clientY < bounds.top || event.clientY > bounds.bottom;
                if (event.target === dialog && outside && canClose(dialog)) {
                    dialog.close();
                }
            });
            dialog.addEventListener("close", () => {
                // 原生 close 事件异步派发；同一窗口已重新打开时不清理新一轮读取。
                if (dialog.open) {
                    return;
                }
                // 子窗口的清理由业务决定；清理后再按实际打开的窗口恢复背景滚动。
                onClose(dialog);
                document.body.classList.toggle("task-dialog-open", dialogs.some(item => item.open));
            });
        }
    }

    /**
     * 新建、编辑资料的弹窗防止误关丢内容：记下表单填好初始值时的内容，关闭前有改动就先问是否放弃；保存中不允许关闭。
     * <p>只比较带 name 的输入框、下拉框和勾选框；不发请求，不改表单。</p>
     * @param {HTMLFormElement} form 弹窗里的表单
     * @param {function():boolean} isSaving 是否正在保存，保存中一律不关
     * @return {{remember:function():void, canClose:function():boolean}} remember 在表单填好初始值后调用；canClose 交给 bind 和窗口里的关闭按钮
     */
    function guardForm(form, isSaving) {
        let initial = "";
        const read = () => JSON.stringify([...form.elements].filter(field => field.name)
            .map(field => field.type === "checkbox" ? field.checked : field.value));
        return Object.freeze({
            remember() {
                initial = read();
            },
            canClose() {
                return !isSaving() && (read() === initial || window.confirm("填写的内容还没有保存，确定放弃吗？"));
            }
        });
    }
    window.AdminDialogs = Object.freeze({bind, guardForm});
})();
