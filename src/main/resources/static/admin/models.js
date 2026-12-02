"use strict";
/** 模型列表页：查询、启停、删除模型渠道，以及在弹窗里新增和编辑渠道。依赖 shared/http.js、dom.js、async.js、dialog.js。 */
(() => {
    const error = document.getElementById("model-error");
    const request = window.AdminHttp.requestJson;
    const showError = message => { error.textContent = message; error.hidden = !message; };
    const {showMessage} = window.AdminDom;
    let page = 0, keyword = "", busy = false;
    const previous = document.getElementById("previous-page"), next = document.getElementById("next-page");
    const rows = document.getElementById("model-rows");
    async function load() {
        busy = true; previous.disabled = true; next.disabled = true; showError("");
        try {
            const result = await request("/llm-channels?page=" + page + "&size=20&keyword=" + encodeURIComponent(keyword));
            rows.replaceChildren();
            for (const c of result.items) {
                const row = document.createElement("tr");
                const values = [c.id, c.channelName, c.channelCode, c.providerCode, c.modelName, c.strategyBeanName, c.protocolType || "策略未注册", c.score, c.enabled ? "已启用" : "已停用"];
                for (const value of values) {
                    const cell = document.createElement("td"); cell.textContent = value;
                    row.append(cell);
                }
                const cell = document.createElement("td"), edit = document.createElement("button"), toggle = document.createElement("button");
                edit.className = "text-button"; edit.type = "button"; edit.textContent = "编辑"; edit.addEventListener("click", () => openModelDialog(c.id));
                toggle.className = "text-button"; toggle.type = "button"; toggle.textContent = c.enabled ? "停用" : "启用";
                toggle.addEventListener("click", async () => {
                    if (toggle.disabled) return; toggle.disabled = true; showError("");
                    try { await request("/llm-channels/" + c.id + "/enabled", {method: "PATCH", body: JSON.stringify({enabled: !c.enabled})}); await load(); }
                    catch (failure) { showError(failure.message); toggle.disabled = false; }
                });
                const remove = document.createElement("button");
                remove.className = "text-button"; remove.type = "button"; remove.textContent = "删除";
                remove.addEventListener("click", async () => {
                    if (remove.disabled) return;
                    const confirmed = await window.AdminDialogs.confirm({kicker:"删除模型渠道", title:"确定删除模型渠道「" + c.channelName + "」？",
                        message:"删除后不可恢复。", confirmText:"确认删除", destructive:true});
                    if (!confirmed) return;
                    remove.disabled = true; showError("");
                    try { await request("/llm-channels/" + c.id, {method: "DELETE"}); await load(); }
                    catch (failure) { showError(failure.message); remove.disabled = false; }
                });
                cell.append(edit, toggle, remove); row.append(cell); rows.append(row);
            }
            if (!result.items.length) {
                const row = document.createElement("tr"), cell = document.createElement("td");
                cell.colSpan = 10; cell.className = "table-message"; cell.textContent = keyword ? "没有匹配的模型渠道。" : "暂无模型渠道，点击“新增模型”添加配置。"; row.append(cell); rows.append(row);
            }
            document.getElementById("model-total").textContent = "共 " + result.total + " 个渠道 · 按优先级降序排列";
            document.getElementById("model-page").textContent = "第 " + (page + 1) + " 页";
            previous.disabled = page === 0; next.disabled = (page + 1) * 20 >= result.total;
        } catch (failure) { showError(failure.message); document.getElementById("model-total").textContent = "加载失败"; }
        finally { busy = false; }
    }
    document.getElementById("model-search").addEventListener("submit", event => { event.preventDefault(); if (!busy) { keyword = document.getElementById("keyword").value.trim(); page = 0; load(); } });
    previous.addEventListener("click", () => { if (!busy && page > 0) { page--; load(); } });
    next.addEventListener("click", () => { if (!busy) { page++; load(); } });

    // 新增、编辑模型的弹窗：原来是单独的「模型配置」页面，2026-12-02 用户要求改成列表页上的弹窗，不再单独占菜单
    const dialog = document.getElementById("model-dialog");
    const form = document.getElementById("model-form");
    const button = document.getElementById("save-model");
    const formRequests = window.AdminAsync.createRequestScope();
    let editingId = null, saving = false;
    const guard = window.AdminDialogs.guardForm(form, () => saving);

    /** 按选中的策略和模型调整表单：哪些生成参数可填、密钥获取页链接和协议说明。 */
    const syncStrategy = () => {
        const option = form.elements.strategyBeanName.selectedOptions[0];
        const protocol = option?.dataset.protocolType || "";
        for (const key of ["baseUrl", "modelName"]) form.elements[key].required = true;
        // 留空不发送随机性，填写由远端模型校验；仅保留明确不使用参数的策略限制。
        const searchModel = option?.value === "chatCompletionsApiOpenAiStrategy"
            && form.elements.modelName.value.trim() === "gpt-5-search-api";
        const generationParameters = Boolean(protocol) && !searchModel;
        form.elements.temperature.disabled = !generationParameters;
        form.elements.temperature.required = false;
        form.elements.maxTokens.disabled = !generationParameters;
        form.elements.maxTokens.required = generationParameters;
        document.getElementById("generation-help").textContent = !generationParameters
            ? "当前策略或模型不发送这些生成参数，因此不提供编辑。"
            : "随机性可留空，留空不发送；填写则由模型接口校验。输出上限会随请求发送。"
                + (protocol === "OPENAI_RESPONSES" ? "输出上限使用 max_output_tokens，可能包含推理 token。" : "");
        // 厂商策略提供密钥获取页，通用策略没有固定厂商时隐藏；只接受 https 地址
        const consoleUrl = option?.dataset.apiKeyConsoleUrl || "";
        const consoleLink = document.getElementById("api-key-console-link");
        document.getElementById("api-key-console").hidden = !consoleUrl.startsWith("https://");
        consoleLink.href = consoleUrl.startsWith("https://") ? consoleUrl : "#";
        consoleLink.textContent = consoleUrl;
        document.getElementById("protocol-help").textContent = "策略 Bean：" + (option?.value || "请选择调用策略") + " · 接口协议：" + (protocol || "—")
            + "。策略决定请求参数，模型和工具权限仍需实际验证。";
    };

    /**
     * 打开新增或编辑窗口：读调用策略，编辑时再读该渠道填进表单；读完才能保存，并记下此时内容供关闭前比较。
     * <p>读取失败时在窗口里提示，保存按钮保持不可用，关掉重开即重读。</p>
     * @param {number|null} id 要编辑的渠道 ID，新增时为 null
     */
    function openModelDialog(id) {
        editingId = id;
        document.getElementById("model-dialog-title").textContent = id ? "编辑模型配置" : "新增模型";
        document.getElementById("key-status").textContent = "远程渠道启用前需保存密钥。";
        form.elements.channelCode.readOnly = Boolean(id);
        button.disabled = true;
        guard.remember();
        dialog.showModal();
        // 焦点放在第一个可填的输入框（编辑时渠道编码只读，跳过它）；不放在右上角 ×，否则浏览器会在 × 上画默认聚焦框
        (id ? form.elements.channelName : form.elements.channelCode).focus();
        formRequests.run(async ({signal, isCurrent}) => {
            const [strategies, channel] = await Promise.all([request("/llm-channels/strategies", {signal}),
                id ? request("/llm-channels/" + id, {signal}) : Promise.resolve(null)]);
            if (!isCurrent()) return;
            fillStrategies(strategies);
            if (channel) fillChannel(channel);
            syncStrategy();
            guard.remember();
            button.disabled = false;
        }).catch(failure => showMessage("model-form-error", failure.message));
    }

    /** 把后端已注册的调用策略放进下拉框，默认选通用 Chat Completions 策略。 */
    function fillStrategies(strategies) {
        const select = form.elements.strategyBeanName;
        select.replaceChildren();
        for (const strategy of strategies) {
            const option = document.createElement("option");
            option.value = strategy.beanName; option.textContent = strategy.displayName + " · " + strategy.protocolName;
            option.dataset.protocolType = strategy.protocolType;
            option.dataset.apiKeyConsoleUrl = strategy.apiKeyConsoleUrl || "";
            select.append(option);
        }
        select.value = "chatCompletionsApiCommonStrategy";
    }

    /** 编辑时把已保存的渠道填进表单；密钥不回显，只提示是否已保存过。 */
    function fillChannel(channel) {
        for (const element of form.elements) {
            if (!element.name || !(element.name in channel)) continue;
            if (element.type === "checkbox") element.checked = Boolean(channel[element.name]);
            else element.value = channel[element.name] ?? "";
        }
        document.getElementById("key-status").textContent = channel.keyConfigured ? "已保存密钥，留空保留；填写新密钥可替换。" : "尚未保存密钥。";
    }

    /** 保存：成功后关窗刷新列表并提示渠道 ID（新增时清空查询回到第一页，编辑时留在当前页）；失败时在窗口里提示原因，已填内容保留。 */
    async function saveModel(event) {
        event.preventDefault(); if (button.disabled) return;
        const creating = !editingId;
        saving = true; button.disabled = true; button.textContent = "正在保存…"; showMessage("model-form-error");
        try {
            const saved = await request(creating ? "/llm-channels" : "/llm-channels/" + editingId,
                {method: creating ? "POST" : "PUT", body: JSON.stringify(readChannel())});
            saving = false;
            dialog.close();
            if (creating) { keyword = ""; page = 0; document.getElementById("keyword").value = ""; }
            await load();
            showMessage("model-success", "模型配置已保存，渠道 ID：" + saved.id);
        } catch (failure) { showMessage("model-form-error", failure.message); }
        finally { saving = false; button.disabled = false; button.textContent = "保存模型配置"; }
    }

    /** 读出表单内容并转成接口要的类型。 */
    function readChannel() {
        const channel = Object.fromEntries(new FormData(form));
        // 禁用字段不在 FormData 中，不把缺失值转换为 NaN 或 null。
        for (const key of ["score", "maxTokens"]) {
            if (key in channel) channel[key] = Number(channel[key]);
        }
        channel.temperature = "temperature" in channel && channel.temperature.trim() !== ""
            ? Number(channel.temperature) : null;
        channel.enabled = form.elements.enabled.checked;
        return channel;
    }

    form.elements.strategyBeanName.addEventListener("change", syncStrategy);
    form.elements.modelName.addEventListener("input", syncStrategy);
    form.addEventListener("submit", saveModel);
    document.getElementById("open-model-dialog").addEventListener("click", () => openModelDialog(null));
    // ×、取消、ESC、点窗口外面都走同一个判断：保存中不关，改过内容先确认；关掉即丢弃填写内容（含密钥），并停掉还没读完的请求
    for (const closer of dialog.querySelectorAll("[data-close-dialog]")) {
        // 关闭判断可能要先弹确认框，等结果出来再关
        closer.addEventListener("click", () => guard.canClose().then(allowed => { if (allowed) dialog.close(); }));
    }
    window.AdminDialogs.bind([dialog], {canClose: guard.canClose, onClose: () => {
        formRequests.cancel();
        form.reset();
        showMessage("model-form-error");
        editingId = null;
    }});
    load();
})();
