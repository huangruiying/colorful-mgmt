"use strict";
/**
 * MCP 令牌页：列出和吊销令牌，在弹窗里新建令牌；新建成功后另开一个只读窗口，只显示这一次令牌明文和 agent 配置示例。
 * 依赖 shared/http.js、dom.js、format.js、dialog.js。令牌明文只留在这个只读窗口里，关窗即清空，不写进本地存储。
 */
(() => {
    const request = window.AdminHttp.requestJson;
    const {element, button, showMessage} = window.AdminDom;
    const {dateTime} = window.AdminFormat;
    const rows = document.getElementById("token-rows");

    /** 读取全部令牌并重画列表；新建的在前，已吊销的也列出，便于核对。 */
    async function loadTokens() {
        showMessage("token-error");
        try {
            const tokens = await request("/mcp-access-tokens");
            rows.replaceChildren(...tokens.map(tokenRow));
            if (!tokens.length) rows.append(emptyRow());
            const active = tokens.filter(token => !token.revokedAt).length;
            document.getElementById("token-total").textContent = "共 " + tokens.length + " 个，有效 " + active + " 个";
        } catch (failure) {
            showMessage("token-error", failure.message);
            document.getElementById("token-total").textContent = "加载失败";
        }
    }

    /**
     * @param {{id:number, tokenName:string, tokenPrefix:string, createdAt:string, lastUsedAt:?string, revokedAt:?string}} token 一个令牌
     * @return {HTMLTableRowElement} 一行令牌：名称、开头几位、创建时间、最后使用、状态；有效的可以吊销
     */
    function tokenRow(token) {
        const row = element("tr");
        const values = [token.tokenName, token.tokenPrefix + "…", dateTime(token.createdAt),
            token.lastUsedAt ? dateTime(token.lastUsedAt) : "未使用", token.revokedAt ? "已吊销" : "有效"];
        for (const value of values) row.append(element("td", null, value));
        const actions = element("td");
        if (!token.revokedAt) actions.append(button("吊销", event => revokeToken(token, event.currentTarget)));
        row.append(actions);
        return row;
    }

    /** @return {HTMLTableRowElement} 没有令牌时的提示行 */
    function emptyRow() {
        const row = element("tr"), cell = element("td", "table-message", "还没有令牌，点「+ 新建令牌」创建。");
        cell.colSpan = 6;
        row.append(cell);
        return row;
    }

    /**
     * 吊销令牌：先用站内确认框确认；吊销后用这个令牌的 agent 立即无法调用，不能恢复。
     * @param {{id:number, tokenName:string}} token 要吊销的令牌
     * @param {HTMLButtonElement} trigger 行内的「吊销」按钮，请求期间禁用
     */
    async function revokeToken(token, trigger) {
        if (trigger.disabled) return;
        const confirmed = await window.AdminDialogs.confirm({kicker:"吊销 MCP 令牌", title:"确定吊销令牌「" + token.tokenName + "」？",
            message:"吊销后，用这个令牌的 agent 立即无法调用，且不能恢复。", confirmText:"确认吊销", destructive:true});
        if (!confirmed) return;
        trigger.disabled = true;
        showMessage("token-error");
        showMessage("token-success");
        try {
            await request("/mcp-access-tokens/" + token.id + "/revoke", {method:"POST"});
            await loadTokens();
            showMessage("token-success", "令牌「" + token.tokenName + "」已吊销");
        } catch (failure) {
            showMessage("token-error", failure.message);
            trigger.disabled = false;
        }
    }

    // 新建令牌的窗口：只填名称；填了内容再关先确认，创建中不能关
    const dialog = document.getElementById("token-dialog");
    const form = document.getElementById("token-form");
    const submit = document.getElementById("create-token");
    let saving = false;
    const guard = window.AdminDialogs.guardForm(form, () => saving);

    /** 打开新建窗口，焦点放在名称输入框。 */
    function openTokenDialog() {
        guard.remember();
        dialog.showModal();
        form.elements.tokenName.focus();
    }

    /** 提交新建：成功后关掉新建窗口，打开只显示一次明文的窗口，再刷新列表；失败时在窗口里提示，已填名称保留。 */
    async function createToken(event) {
        event.preventDefault();
        if (saving) return;
        saving = true; submit.disabled = true; submit.textContent = "正在创建…";
        showMessage("token-form-error");
        try {
            const created = await request("/mcp-access-tokens", {method:"POST", body:JSON.stringify({tokenName:form.elements.tokenName.value})});
            saving = false;
            dialog.close();
            showCreatedToken(created);
            await loadTokens();
        } catch (failure) {
            showMessage("token-form-error", failure.message);
        } finally {
            saving = false; submit.disabled = false; submit.textContent = "创建令牌";
        }
    }

    // 只显示一次明文的只读窗口：直接关，不确认；关窗即清空明文
    const createdDialog = document.getElementById("token-created-dialog");

    /**
     * 显示刚创建的令牌明文和 agent 配置示例；地址取当前访问的站点。
     * @param {{token:{tokenName:string}, plainToken:string}} created 新建接口的结果
     */
    function showCreatedToken(created) {
        document.getElementById("token-created-title").textContent = "令牌「" + created.token.tokenName + "」已创建";
        document.getElementById("created-token").value = created.plainToken;
        document.getElementById("created-config").textContent = JSON.stringify({mcpServers:{"colorful-mgmt":{
            type:"http", url:window.location.origin + "/mcp", headers:{Authorization:"Bearer " + created.plainToken}}}}, null, 2);
        showMessage("copy-status");
        createdDialog.showModal();
        createdDialog.querySelector(".form-dialog-body").focus();
    }

    /** 关窗时清空明文，页面上不再留着令牌。 */
    function clearCreatedToken() {
        document.getElementById("created-token").value = "";
        document.getElementById("created-config").textContent = "";
        showMessage("copy-status");
    }

    /**
     * 复制到剪贴板；浏览器不允许时（如用 http 地址访问）选中文字，提示手动复制。
     * @param {string} targetId 要复制的输入框或配置示例的 id
     */
    async function copyText(targetId) {
        const target = document.getElementById(targetId);
        const text = target instanceof HTMLInputElement ? target.value : target.textContent;
        try {
            await navigator.clipboard.writeText(text);
            showMessage("copy-status", "已复制");
        } catch {
            selectText(target);
            showMessage("copy-status", "浏览器不允许自动复制，已选中内容，请按 Ctrl+C 复制");
        }
    }

    /** @param {HTMLElement} target 选中其中的全部文字，方便手动复制 */
    function selectText(target) {
        if (target instanceof HTMLInputElement) {
            target.select();
            return;
        }
        const range = document.createRange();
        range.selectNodeContents(target);
        const selection = window.getSelection();
        selection.removeAllRanges();
        selection.addRange(range);
    }

    document.getElementById("open-token-dialog").addEventListener("click", openTokenDialog);
    form.addEventListener("submit", createToken);
    // ×、取消、ESC、点窗口外面都走同一个判断：创建中不关，填了名称先确认
    for (const closer of dialog.querySelectorAll("[data-close-dialog]")) {
        closer.addEventListener("click", () => guard.canClose().then(allowed => { if (allowed) dialog.close(); }));
    }
    for (const copier of createdDialog.querySelectorAll("[data-copy-target]")) {
        copier.addEventListener("click", () => copyText(copier.dataset.copyTarget));
    }
    for (const closer of createdDialog.querySelectorAll("[data-close-created]")) {
        closer.addEventListener("click", () => createdDialog.close());
    }
    window.AdminDialogs.bind([dialog, createdDialog], {
        canClose: target => target === dialog ? guard.canClose() : true,
        onClose: target => {
            if (target === dialog) {
                form.reset();
                showMessage("token-form-error");
            } else {
                clearCreatedToken();
            }
        }
    });
    loadTokens();
})();
