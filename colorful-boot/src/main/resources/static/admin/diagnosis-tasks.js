"use strict";
(() => {
    const {byId, element, button, showMessage} = window.AdminDom;
    const createDialog = byId("create-task-dialog"), detailDialog = byId("task-detail-dialog");
    const answerDialog = byId("answer-dialog"), informationDialog = byId("information-dialog");
    let frozenSnapshot = null;
    let restarting = false;
    const labels = {PENDING:"待执行", RUNNING:"执行中", SUCCEEDED:"成功", PARTIAL_FAILED:"部分失败", FAILED:"失败"};
    // 冻结配置里问题的来源、意图、品牌范围各用一张表：意图和品牌范围都有 COMPARISON，共用一张会把品牌范围也显示成意图的叫法
    const sourceLabels = {MANUAL:"手动添加", GENERATED:"模型生成"};
    const intentLabels = {RECOMMENDATION:"推荐", PROBLEM_SOLVING:"解决问题", COMPARISON:"对比", PURCHASE:"购买", TECHNICAL:"技术", AWARENESS:"认知"};
    const scopeLabels = {NON_BRAND:"非品牌问题", BRAND:"品牌问题", COMPARISON:"竞品比较"};
    let page = 0, resultPage = 0, taskId = null, preview = null, channels = [], creating = false;
    let answerId = null, answerStatus = null;
    const request = window.AdminHttp.requestJson;
    const allItems = window.AdminPagination.listAll;
    const time = window.AdminFormat.dateTime;
    const answerRequests = window.AdminAsync.createRequestScope();
    const previewRequests = window.AdminAsync.createRequestScope();
    const createRequests = window.AdminAsync.createRequestScope();
    let memorySubmission = null;
    const pendingKey = "diagnosis-task-pending-create";
    const active = status => status === "PENDING" || status === "RUNNING";
    const fail = error => showMessage(answerDialog.open ? "answer-error" : detailDialog.open ? "detail-error" : "task-error", error.message);
    const listPoller = window.AdminAsync.createPoller(readTaskList, error => showMessage("task-error", error.message));
    const detailPoller = window.AdminAsync.createPoller(readTaskDetail, fail);
    const loadList = listPoller.refresh, refreshDetail = detailPoller.refresh;
    function statusBadge(status) {
        const span = element("span", "task-status", labels[status] || status);
        span.dataset.status = status;
        return span;
    }
    function overview(target, fields) {
        target.replaceChildren();
        for (const [label, value, wide] of fields) {
            const item = element("div", wide ? "wide" : null);
            item.append(element("span", null, label), element("strong", null, value));
            target.append(item);
        }
    }
    function emptyRow(rows, columns, text) {
        const cell = rows.insertRow().insertCell();
        cell.colSpan = columns;
        cell.className = "table-message";
        cell.textContent = text;
    }
    /** 完整读取方案与渠道；创建窗口读取取消后，不再更新选项和发起按钮。 */
    async function loadOptions({signal} = {}) {
        const [plans, models] = await Promise.all([allItems("/diagnosis/plans", {signal}), allItems("/llm/channels", {signal})]);
        signal?.throwIfAborted();
        channels = models;
        const selected = byId("filter-plan").value;
        byId("filter-plan").replaceChildren(new Option("全部方案", ""));
        byId("create-plan").replaceChildren(new Option("请选择方案", ""));
        for (const plan of plans) {
            const label = plan.name + " · " + (plan.projectName || "项目不可用");
            byId("filter-plan").add(new Option(label, plan.id));
            byId("create-plan").add(new Option(label, plan.id));
        }
        byId("filter-plan").value = selected;
        byId("new-task").disabled = !plans.length;
        if (!plans.length) showMessage("task-success", "请先在「诊断方案」创建并保存问题集合。");
    }
    /** 读取当前筛选页；旧页请求不得覆盖新筛选，只有进行中的任务需要继续轮询。 */
    async function readTaskList(ticket) {
        const query = new URLSearchParams({page, size:10});
        if (byId("filter-plan").value) query.set("planId", byId("filter-plan").value);
        if (byId("filter-status").value) query.set("status", byId("filter-status").value);
        const result = await request("/diagnosis/tasks?" + query, {signal:ticket.signal});
        if (!ticket.isCurrent()) return false;
        showMessage("task-error", "");
        const rows = byId("task-list");
        rows.replaceChildren();
        if (!result.items.length) emptyRow(rows, 7, "暂无诊断任务，点击「发起诊断」执行已保存的方案。");
        for (const task of result.items) {
            const row = rows.insertRow();
            row.insertCell().textContent = "#" + task.id;
            const planCell = row.insertCell();
            planCell.textContent = task.planName;
            planCell.append(element("small", "task-secondary", task.projectName));
            row.insertCell().append(statusBadge(task.status));
            row.insertCell().textContent = (task.progress.succeeded + task.progress.failed) + " / " + task.progress.total;
            row.insertCell().textContent = task.progress.succeeded + " / " + task.progress.failed;
            row.insertCell().textContent = time(task.createdAt);
            row.insertCell().append(button("查看", () => openDetail(task.id).catch(fail)));
        }
        byId("task-page-info").textContent = "第 " + (page + 1) + " 页 · 共 " + result.total + " 个任务";
        byId("task-previous").disabled = page === 0;
        byId("task-next").disabled = (page + 1) * 10 >= result.total;
        return result.items.some(task => active(task.status));
    }
    /** 打开创建窗口；重复打开以最后一次读取为准，已有提交幂等规则不变。 */
    const openCreate = () => createRequests.run(async ticket => {
        await loadOptions({signal:ticket.signal});
        if (!ticket.isCurrent()) return;
        preview = null;
        previewRequests.cancel();
        byId("create-submit").disabled = true;
        byId("create-task-form").reset();
        showMessage("create-error", "");
        overview(byId("create-preview"), [["本轮配置", "请选择一个已保存的方案", true]]);
        createDialog.showModal();
        document.body.classList.add("task-dialog-open");
    });
    /** 切换方案时取消旧预览，只有当前窗口当前方案可恢复提交按钮。 */
    const loadPreview = () => previewRequests.run(async ticket => {
        const id = byId("create-plan").value;
        preview = null;
        byId("create-submit").disabled = true;
        showMessage("create-error", "");
        if (!id) {
            overview(byId("create-preview"), [["本轮配置", "请选择方案", true]]);
            return;
        }
        const detail = await request("/diagnosis/plans/" + id, {signal:ticket.signal});
        if (!ticket.isCurrent() || !createDialog.open) return;
        preview = detail;
        const count = detail.questions.length * detail.channelIds.length * detail.repeatCount;
        overview(byId("create-preview"), [["关联项目", detail.projectName], ["问题数量", detail.questions.length + " 个"],
            ["重复执行次数", detail.repeatCount + " 次"], ["被测渠道", detail.channelIds.map(channelId =>
                channels.find(channel => channel.id === channelId)?.channelName || "不可用渠道 #" + channelId).join("、"), true],
            ["预计调用次数", count + " 次", true]]);
        byId("create-submit").disabled = count === 0;
    });
    // 网络结果不确定时保留提交标识；刷新后再次提交同一方案也不会重复创建。
    function submissionId(planId) {
        let saved = memorySubmission;
        try {
            const stored = JSON.parse(sessionStorage.getItem(pendingKey));
            if (stored?.requestId) saved = stored;
        } catch { /* 存储不可读时继续使用本页的提交标识。 */ }
        if (saved?.planId === planId && saved.requestId) return saved.requestId;
        const requestId = typeof crypto.randomUUID === "function" ? crypto.randomUUID()
            : Array.from(crypto.getRandomValues(new Uint8Array(16)), value => value.toString(16).padStart(2, "0")).join("");
        memorySubmission = {planId, requestId};
        try { sessionStorage.setItem(pendingKey, JSON.stringify(memorySubmission)); } catch { /* 存储不可用时本页仍复用同一提交。 */ }
        return requestId;
    }
    async function createTask(event) {
        event.preventDefault();
        if (creating || !preview || preview.id !== Number(byId("create-plan").value)) return;
        creating = true;
        byId("create-submit").disabled = true;
        byId("create-plan").disabled = true;
        showMessage("create-error", "");
        try {
            const task = await request("/diagnosis/tasks", {method:"POST", body:JSON.stringify({planId:preview.id, requestId:submissionId(preview.id)})});
            memorySubmission = null;
            try { sessionStorage.removeItem(pendingKey); } catch { /* 创建成功不受浏览器存储权限影响。 */ }
            createDialog.close();
            page = 0;
            showMessage("task-success", "任务 #" + task.id + " 已创建，共 " + task.progress.total + " 次诊断，后台将按顺序执行。");
            try {
                await loadList();
                await openDetail(task.id);
            } catch (error) {
                showMessage("task-error", "任务已创建，页面刷新失败：" + error.message);
            }
        } catch (error) {
            showMessage("create-error", error.message);
        } finally {
            creating = false;
            byId("create-submit").disabled = !preview;
            byId("create-plan").disabled = false;
        }
    }
    /** 切换任务前清理旧详情与回答读取，再展示该任务的进度和结果。 */
    async function openDetail(id) {
        detailPoller.stop();
        answerRequests.cancel();
        taskId = id;
        resultPage = 0;
        answerId = null;
        frozenSnapshot = null;
        byId("view-snapshot").disabled = true;
        showMessage("detail-error", "");
        byId("result-status").value = "";
        byId("result-channel").replaceChildren(new Option("全部渠道", ""));
        byId("task-detail-title").textContent = "查看诊断任务 #" + id;
        byId("restart-task").hidden = true;
        byId("report-task").hidden = true;
        byId("restart-note").hidden = true;
        byId("task-overview").replaceChildren();
        byId("channel-progress").replaceChildren();
        byId("result-list").replaceChildren();
        detailDialog.showModal();
        document.body.classList.add("task-dialog-open");
        await refreshDetail();
    }
    /** 一轮读取任务与结果；子窗口阅读期间保留列表，关闭或换页使整轮读取失效。 */
    async function readTaskDetail(ticket) {
        if (!detailDialog.open) return false;
        const id = taskId;
        const task = await request("/diagnosis/tasks/" + id, {signal:ticket.signal});
        if (!ticket.isCurrent() || !detailDialog.open || taskId !== id) return false;
        showMessage("detail-error", "");
        byId("restart-task").hidden = !["FAILED", "PARTIAL_FAILED"].includes(task.status);
        // 已结束且有成功回答的任务可生成报告，与报告服务端校验一致
        byId("report-task").hidden = !["SUCCEEDED", "PARTIAL_FAILED"].includes(task.status);
        byId("restart-note").hidden = byId("restart-task").hidden;
        byId("restart-task").disabled = restarting;
        overview(byId("task-overview"), [["诊断方案", task.planName], ["关联项目", task.projectName], ["任务状态", labels[task.status]],
            ["诊断进度", (task.progress.succeeded + task.progress.failed) + " / " + task.progress.total],
            ["成功/失败", task.progress.succeeded + " / " + task.progress.failed], ["创建时间", time(task.createdAt)],
            ["开始/结束", time(task.startedAt) + " / " + time(task.finishedAt), true]]);
        const channelValue = byId("result-channel").value;
        byId("result-channel").replaceChildren(new Option("全部渠道", ""));
        byId("channel-progress").replaceChildren();
        for (const channel of task.channels) {
            byId("result-channel").add(new Option(channel.channelName, channel.channelId));
            byId("channel-progress").append(element("div", "channel-progress-item",
                channel.channelName + "：成功 " + channel.progress.succeeded + "，失败 " + channel.progress.failed + "，共 " + channel.progress.total + " 次"));
        }
        byId("result-channel").value = channelValue;
        frozenSnapshot = task.snapshot;
        byId("view-snapshot").disabled = !frozenSnapshot;
        byId("detail-refresh-note").textContent = active(task.status) ? "每 3 秒刷新进度，关闭页面不影响后台执行。"
            : task.status === "SUCCEEDED" ? "本轮已全部成功。" : "本轮已结束；可点击「重新发起」重做非成功结果，成功回答保留。";
        // 阅读子弹窗期间保留回答列表节点与滚动位置，关闭后继续刷新。
        if (!answerDialog.open && !informationDialog.open) await loadResults(id, ticket);
        if (!ticket.isCurrent() || !detailDialog.open || taskId !== id) return false;
        if (answerDialog.open && answerId != null && active(answerStatus) && !informationDialog.open) await loadAnswer(answerId, false);
        return ticket.isCurrent() && detailDialog.open && active(task.status);
    }
    /** 使用本轮详情读取的取消信号，结果筛选变化时旧页不再回填。 */
    async function loadResults(id, ticket) {
        const query = new URLSearchParams({page:resultPage, size:20});
        if (byId("result-status").value) query.set("status", byId("result-status").value);
        if (byId("result-channel").value) query.set("channelId", byId("result-channel").value);
        const result = await request("/diagnosis/tasks/" + id + "/results?" + query, {signal:ticket.signal});
        if (!ticket.isCurrent() || !detailDialog.open || taskId !== id) return;
        const rows = byId("result-list");
        rows.replaceChildren();
        if (!result.items.length) emptyRow(rows, 5, "当前筛选条件下暂无诊断结果。");
        for (const sample of result.items) {
            const row = rows.insertRow();
            row.insertCell().textContent = (sample.questionSortOrder + 1) + ". " + sample.questionText;
            row.insertCell().textContent = sample.channelName + " · 第 " + sample.repeatIndex + " 次";
            row.insertCell().append(statusBadge(sample.status));
            row.insertCell().textContent = sample.durationMs == null ? "—" : sample.durationMs + " ms";
            row.insertCell().append(button("查看回答", () => loadAnswer(sample.id, true).catch(fail)));
        }
        byId("result-page-info").textContent = "第 " + (resultPage + 1) + " 页 · 共 " + result.total + " 条诊断结果";
        byId("result-previous").disabled = resultPage === 0;
        byId("result-next").disabled = (resultPage + 1) * 20 >= result.total;
    }
    /** 展示当前任务的回答及元数据；旧读取取消且不得回填，只有回答正文使用 Markdown。 */
    const loadAnswer = (id, scroll) => answerRequests.run(async ticket => {
        const owner = taskId;
        answerId = id;
        if (scroll) {
            answerStatus = null;
            byId("answer-content").textContent = "正在读取回答…";
            byId("answer-title").textContent = "回答详情";
            showMessage("answer-error", "");
            if (!answerDialog.open) answerDialog.showModal();
        }
        const result = await request("/diagnosis/tasks/" + owner + "/results/" + id, {signal:ticket.signal});
        if (!ticket.isCurrent() || !detailDialog.open || !answerDialog.open || informationDialog.open || taskId !== owner || answerId !== id) return;
        showMessage("answer-error", "");
        answerStatus = result.status;
        const content = byId("answer-content");
        content.replaceChildren();
        byId("answer-title").textContent = result.channelName + " · 第 " + result.repeatIndex + " 次回答";
        const state = element("p");
        state.append(statusBadge(result.status));
        const body = element("div", "answer-body");
        // 失败原因保留原文；只有模型回答正文使用公共 Markdown 展示。
        if (result.status === "FAILED") body.textContent = result.errorMessage || "本次诊断失败";
        else MarkdownView.render(body, result.answerText || "本次诊断尚未返回回答。");
        content.append(element("p", null, result.questionText), state, body);
        content.append(element("p", "help", "实际模型：" + (result.modelName || "接口未提供") + " · 耗时："
            + (result.durationMs == null ? "—" : result.durationMs + " ms") + " · 结束原因：" + (result.finishReason || "接口未提供")));
        if (result.status === "SUCCEEDED") content.append(element("h4", null, "接口返回的引用"), citationList(result.citations));
        for (const [label, value] of [["查看 Token 用量", result.usageInfo], ["查看原始响应", result.rawResponse]]) {
            content.append(button(label, () => openInformation(label, value, label.includes("Token") ? "usage" : "raw")));
        }
        if (scroll) answerDialog.querySelector(".task-dialog-body").scrollTop = 0;
    });
    /**
     * 回答附带的引用：只有网页地址做成链接（新窗口打开），其余只显示文字。
     * @param {{url:string, title:string}[]|undefined} citations 接口返回的结构化引用
     * @return {HTMLElement} 引用列表；没有引用时是一句说明
     */
    function citationList(citations) {
        if (!citations?.length) return element("p", "help", "接口未返回结构化引用。");
        const list = element("ul");
        for (const citation of citations) {
            const item = element("li");
            let url;
            try { url = new URL(citation.url); } catch { url = null; }
            if (url && ["http:", "https:"].includes(url.protocol)) {
                const link = element("a", null, citation.title || citation.url);
                link.href = url.href;
                link.target = "_blank";
                link.rel = "noopener noreferrer";
                item.append(link);
            } else {
                item.textContent = citation.title || citation.url || "引用信息";
            }
            list.append(item);
        }
        return list;
    }
    // 只读详情统一使用文本节点，模型响应及项目资料不会作为 HTML 执行。
    function displayValue(value) {
        if (value == null || value === "") return "未提供";
        if (Array.isArray(value)) return value.map(displayValue).join("、") || "未提供";
        if (typeof value === "object") return JSON.stringify(value, null, 2);
        return String(value);
    }
    function detailTable(title, headers, rows) {
        const section = element("section", "readonly-section");
        const wrap = element("div", "table-scroll");
        const table = element("table", "readonly-table");
        table.dataset.columns = headers.length;
        const head = table.createTHead().insertRow();
        headers.forEach(label => {
            const cell = element("th", null, label);
            cell.scope = "col";
            head.append(cell);
        });
        const body = table.createTBody();
        // 两列的「配置项/冻结值」表按比例分宽；多列的表（诊断问题、Token 用量）按内容定类，免得来源、意图这些短列被长问题挤成一字一行
        const kinds = headers.map((label, index) => headers.length > 2 ? window.AdminDom.columnClass(rows.map(values => displayValue(values[index]))) : "");
        rows.forEach(values => {
            const row = body.insertRow();
            values.forEach((value, index) => {
                const cell = row.insertCell();
                cell.textContent = displayValue(value);
                if (kinds[index]) cell.className = kinds[index];
            });
        });
        if (!rows.length) emptyRow(body, headers.length, "暂无数据");
        wrap.append(table);
        section.append(element("h3", null, title), wrap);
        return section;
    }
    // 快照展示实际冻结值；零值保留，不用当前可变配置替代历史配置。
    function renderSnapshot(content, snapshot) {
        const project = snapshot.project || {};
        content.append(detailTable("本轮概览", ["配置项", "冻结值"], [["诊断方案", snapshot.planName], ["每个问题重复执行次数", snapshot.repeatCount],
            ["问题数量", snapshot.questions?.length ?? 0], ["模型渠道数量", snapshot.channels?.length ?? 0]]));
        const projectFields = {name:"项目名称", websiteUrl:"官网", industry:"行业", coreFeatures:"核心功能", targetAudience:"目标用户", targetMarket:"目标市场",
            targetLanguage:"目标语言", sellingPoints:"主要卖点", pricing:"价格信息", aliases:"品牌别名", competitors:"竞争对手", keywords:"关键词"};
        content.append(detailTable("项目资料", ["资料项", "冻结值"], Object.entries(projectFields).map(([key, label]) => [label, project[key]])));
        // 地域为空或旧任务快照没有地域时，显示为不分地域
        content.append(detailTable("诊断问题", ["序号", "问题", "来源", "意图", "品牌范围", "语言", "地域"], (snapshot.questions || []).map((question, index) =>
            [index + 1, question.text, sourceLabels[question.source] || question.source, intentLabels[question.intent] || question.intent,
                scopeLabels[question.brandScope] || question.brandScope, question.language, question.region || "不分地域"])));
        for (const channel of snapshot.channels || []) {
            content.append(detailTable("模型配置 · " + (channel.channelName || "未命名渠道"), ["配置项", "冻结值"], [
                ["渠道名称", channel.channelName], ["渠道编码", channel.channelCode], ["供应商", channel.providerCode], ["模型", channel.modelName],
                ["协议", {OPENAI_CHAT_COMPLETIONS:"Chat Completions 接口", OPENAI_RESPONSES:"Responses 接口"}[channel.protocolType] || channel.protocolType],
                ["策略 Bean", channel.strategyBeanName], ["接口地址", channel.baseUrl],
                ["随机性（temperature）", channel.temperature ?? "未设置，使用模型默认值"], ["最大输出 Token", channel.maxTokens ?? "未设置，使用模型默认值"]]));
        }
    }
    // 厂商用量字段保留完整路径，避免把缓存、推理等子项误算为总量。
    function usageRows(value, path = []) {
        const names = {prompt_tokens:"输入 Token（Chat）", input_tokens:"输入 Token（原生）", completion_tokens:"输出 Token（Chat）", output_tokens:"输出 Token（原生）",
            total_tokens:"总 Token", cached_tokens:"缓存命中 Token", reasoning_tokens:"推理 Token", audio_tokens:"音频 Token", text_tokens:"文本 Token",
            image_tokens:"图片 Token", usage_source:"用量来源", usage_semantic:"用量格式", claude_cache_creation_1_h_tokens:"写入缓存 Token（1 小时）",
            claude_cache_creation_5_m_tokens:"写入缓存 Token（5 分钟）", accepted_prediction_tokens:"接受预测 Token", rejected_prediction_tokens:"拒绝预测 Token",
            prompt_tokens_details:"输入明细（Chat）", input_tokens_details:"输入明细（原生）", completion_tokens_details:"输出明细（Chat）", output_tokens_details:"输出明细（原生）"};
        return Object.entries(value).flatMap(([key, item]) => {
            const parts = [...path, key];
            if (item && typeof item === "object" && !Array.isArray(item)) return usageRows(item, parts);
            return [[parts.map(part => names[part] || part).join("/"), item, parts.join(".")]];
        });
    }
    function openInformation(title, value, type) {
        const content = byId("information-content");
        content.replaceChildren();
        byId("information-title").textContent = title;
        byId("information-note").textContent = type === "snapshot" ? "只读 · 创建任务时冻结的配置，后续修改不会改变本轮数据。"
            : type === "usage" ? "只读 · 按模型接口实际返回展示，子项不重复计入总量。" : "只读 · 服务端保存的原始响应，JSON 已格式化。";
        let parsed = value;
        if (typeof value === "string") {
            try { parsed = JSON.parse(value); } catch { /* 非 JSON 响应保留原文。 */ }
        }
        if (parsed == null) content.append(element("p", "help", "接口未提供此信息。"));
        else if (type === "snapshot") renderSnapshot(content, parsed);
        else if (type === "usage" && typeof parsed === "object" && !Array.isArray(parsed)) content.append(detailTable("Token 用量明细", ["指标", "用量", "接口字段"], usageRows(parsed)));
        else content.append(element("pre", "response-json", typeof parsed === "string" ? parsed : JSON.stringify(parsed, null, 2)));
        informationDialog.showModal();
        content.scrollTop = 0;
    }
    byId("new-task").addEventListener("click", () => openCreate().catch(fail));
    byId("report-task").addEventListener("click", () => {
        if (taskId != null) location.href = "./history-report.html?v=20261017-report1&diagnosisTaskId=" + taskId;
    });
    byId("restart-task").addEventListener("click", async () => {
        if (restarting || taskId == null) return;
        const id = taskId;
        restarting = true;
        byId("restart-task").disabled = true;
        showMessage("detail-error", "");
        try {
            await request("/diagnosis/tasks/" + id + "/restart", {method:"POST"});
            showMessage("task-success", "任务 #" + id + " 的非成功结果已重新排队，成功回答保留。");
            if (detailDialog.open && taskId === id) {
                resultPage = 0;
                byId("result-status").value = "";
                await refreshDetail();
            }
            await loadList();
        } catch (error) {
            if (detailDialog.open && taskId === id) showMessage("detail-error", error.message);
            else fail(error);
        } finally {
            restarting = false;
            byId("restart-task").disabled = false;
        }
    });
    byId("create-plan").addEventListener("change", () => loadPreview().catch(error => showMessage("create-error", error.message)));
    byId("create-task-form").addEventListener("submit", createTask);
    byId("close-create").addEventListener("click", () => { if (!creating) createDialog.close(); });
    byId("close-detail").addEventListener("click", () => detailDialog.close());
    window.AdminDialogs.bind([createDialog, detailDialog, answerDialog, informationDialog], {
        canClose:dialog => dialog !== createDialog || !creating,
        onClose:dialog => {
            if (dialog === detailDialog) {
                detailPoller.stop();
                answerRequests.cancel();
                informationDialog.close();
                answerDialog.close();
                taskId = null;
                answerId = null;
            }
            if (dialog === answerDialog) {
                answerRequests.cancel();
                informationDialog.close();
                answerId = null;
            }
            if (dialog === createDialog) {
                createRequests.cancel();
                previewRequests.cancel();
            }
        }
    });
    byId("close-answer").addEventListener("click", () => answerDialog.close());
    byId("close-information").addEventListener("click", () => informationDialog.close());
    byId("view-snapshot").addEventListener("click", () => openInformation("本轮冻结配置", frozenSnapshot, "snapshot"));
    byId("task-filters").addEventListener("submit", event => {
        event.preventDefault();
        page = 0;
        showMessage("task-error", "");
        loadList().catch(fail);
    });
    byId("task-previous").addEventListener("click", () => {
        if (page > 0) page--;
        loadList().catch(fail);
    });
    byId("task-next").addEventListener("click", () => {
        page++;
        loadList().catch(fail);
    });
    byId("result-filters").addEventListener("submit", event => {
        event.preventDefault();
        resultPage = 0;
        refreshDetail();
    });
    byId("result-previous").addEventListener("click", () => {
        if (resultPage > 0) resultPage--;
        refreshDetail();
    });
    byId("result-next").addEventListener("click", () => {
        resultPage++;
        refreshDetail();
    });
    window.addEventListener("pagehide", () => {
        listPoller.stop();
        detailPoller.stop();
        answerRequests.cancel();
        previewRequests.cancel();
        createRequests.cancel();
    });
    // 浏览器后退恢复页面时重读仍打开的视图，避免停留在被取消的“正在读取”。
    window.addEventListener("pageshow", event => {
        if (!event.persisted) return;
        loadList();
        if (detailDialog.open) refreshDetail();
        if (answerDialog.open && answerId != null) loadAnswer(answerId, false).catch(fail);
        if (createDialog.open && byId("create-plan").value) loadPreview().catch(error => showMessage("create-error", error.message));
    });
    Promise.all([loadOptions(), loadList()]).catch(fail);
})();
