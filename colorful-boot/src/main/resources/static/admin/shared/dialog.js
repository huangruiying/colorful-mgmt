"use strict";
/**
 * 原生 dialog 的关闭入口、滚动锁、表单弹窗的未保存确认，以及全站统一的确认框；业务模块负责保存中的判断、子窗口与请求清理。
 * <p>确认框（confirm）替代浏览器自带的 window.confirm（2026-12-03 用户要求全站弹窗统一主题样式）：它不会卡住页面，
 * 调用方要等它返回的结果再往下走，所以 bind 的关闭判断也可以返回 Promise。</p>
 */
(() => {
    /**
     * 为一组窗口绑定 ESC、遮罩和关闭清理；按钮关闭仍使用原生 close，统一触发 onClose。
     * <p>canClose 可以直接返回 true/false，也可以返回 Promise（例如先弹确认框问是否放弃）；结果为 true 才关闭。</p>
     * @param {HTMLDialogElement[]} dialogs 当前页面的窗口
     * @param {{canClose:function(HTMLDialogElement):(boolean|Promise<boolean>), onClose:function(HTMLDialogElement):void}} options 业务关闭条件和清理动作
     */
    function bind(dialogs, {canClose, onClose}) {
        // 关闭判断可能要等确认框，先拦下浏览器的默认关闭，有了结果再决定关不关；等结果期间重复按 ESC 或点外面不重复询问
        const pending = new Set();
        const requestClose = dialog => {
            if (pending.has(dialog)) return;
            pending.add(dialog);
            Promise.resolve(canClose(dialog)).then(allowed => {
                pending.delete(dialog);
                if (allowed && dialog.open) dialog.close();
            }, () => pending.delete(dialog));
        };
        for (const dialog of dialogs) {
            // ESC 由这里接管：Chrome 在一次拦下关闭之后、用户在页面上没有别的操作前，下一次 ESC 不让拦，窗口照关，
            // 「填了内容先确认」会因此失效（2026-12-02 实测）。在按键上处理就不受这个限制；输入法选字中按 ESC 是取消选字，不处理。
            dialog.addEventListener("keydown", event => {
                if (event.key !== "Escape" || event.isComposing || event.target.closest("dialog") !== dialog) {
                    return;
                }
                event.preventDefault();
                requestClose(dialog);
            });
            // 焦点不在窗口里时 ESC 仍走浏览器的取消事件，同样先拦下再按判断结果关闭
            dialog.addEventListener("cancel", event => {
                event.preventDefault();
                requestClose(dialog);
            });
            dialog.addEventListener("click", event => {
                const bounds = dialog.getBoundingClientRect();
                const outside = event.clientX < bounds.left || event.clientX > bounds.right
                    || event.clientY < bounds.top || event.clientY > bounds.bottom;
                if (event.target === dialog && outside) {
                    requestClose(dialog);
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
     * @param {function():Promise<boolean>} [askDiscard] 询问是否放弃，默认弹站内确认框；测试时可换成替身
     * @return {{remember:function():void, canClose:function():Promise<boolean>}} remember 在表单填好初始值后调用；canClose 交给 bind 和窗口里的关闭按钮
     */
    function guardForm(form, isSaving, askDiscard = confirmDiscard) {
        let initial = "";
        const read = () => JSON.stringify([...form.elements].filter(field => field.name)
            .map(field => field.type === "checkbox" ? field.checked : field.value));
        return Object.freeze({
            remember() {
                initial = read();
            },
            async canClose() {
                if (isSaving()) return false;
                return read() === initial || askDiscard();
            }
        });
    }

    /** @return {Promise<boolean>} 问用户是否放弃没保存的内容 */
    function confirmDiscard() {
        return confirm({kicker:"未保存", title:"放弃填写的内容？", message:"填写的内容还没有保存，关闭后会丢失。",
            confirmText:"放弃", cancelText:"继续填写", destructive:true});
    }

    /**
     * 站内确认框，替代浏览器自带的 window.confirm：顶部主题横幅写操作名和问题，下面是说明，底部「取消」和确认按钮。
     * <p>按 ESC、点「取消」或点窗口外面都算不确认；destructive 为 true 时确认按钮用红色（删除等不可恢复的操作），
     * 并且打开时焦点落在「取消」上，免得一按回车就删掉。可以在别的弹窗打开时调用，确认框叠在最上层；关闭后从页面上移除。</p>
     * @param {{kicker?:string, title:string, message?:string, confirmText?:string, cancelText?:string, destructive?:boolean}} options
     *        kicker 横幅上的小字（操作名，如“删除项目”），title 要确认的问题，message 补充说明（可换行）
     * @return {Promise<boolean>} 点了确认为 true，其余为 false
     */
    function confirm({kicker = "请确认", title, message = "", confirmText = "确定", cancelText = "取消", destructive = false}) {
        return new Promise(resolve => {
            const create = (tag, className, text) => {
                const node = document.createElement(tag);
                if (className) node.className = className;
                if (text != null) node.textContent = text;
                return node;
            };
            const dialog = create("dialog", "confirm-dialog");
            dialog.setAttribute("aria-labelledby", "confirm-dialog-title");
            const banner = create("div", "dialog-banner");
            const heading = create("h2", null, title);
            heading.id = "confirm-dialog-title";
            banner.append(create("p", "dialog-kicker", kicker), heading);
            const cancel = create("button", "refresh-button", cancelText);
            const accept = create("button", destructive ? "danger-button" : "primary-button", confirmText);
            cancel.type = accept.type = "button";
            const actions = create("div", "confirm-actions");
            actions.append(cancel, accept);
            dialog.append(banner);
            if (message) dialog.append(create("p", "confirm-message", message));
            dialog.append(actions);

            let result = false;
            const finish = value => {
                result = value;
                if (dialog.open) dialog.close();
            };
            cancel.addEventListener("click", () => finish(false));
            accept.addEventListener("click", () => finish(true));
            // ESC：拦下默认关闭，按不确认处理；这里总是会关，不受 Chrome 连续拦截 ESC 的限制
            dialog.addEventListener("cancel", event => {
                event.preventDefault();
                finish(false);
            });
            dialog.addEventListener("click", event => {
                const bounds = dialog.getBoundingClientRect();
                const outside = event.clientX < bounds.left || event.clientX > bounds.right
                    || event.clientY < bounds.top || event.clientY > bounds.bottom;
                if (event.target === dialog && outside) finish(false);
            });
            dialog.addEventListener("close", () => {
                dialog.remove();
                resolve(result);
            }, {once:true});
            document.body.append(dialog);
            dialog.showModal();
            (destructive ? cancel : accept).focus();
        });
    }

    window.AdminDialogs = Object.freeze({bind, guardForm, confirm});
})();
