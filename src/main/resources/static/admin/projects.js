"use strict";
/** 项目列表页：查询、查看、删除项目，以及在弹窗里创建项目。依赖 shared/http.js、dom.js、format.js、dialog.js。 */
(() => {
    const request = window.AdminHttp.requestJson;
    const error = document.getElementById("project-error");
    const showError = message => { error.textContent = message; error.hidden = !message; };
    const {element, button, showMessage} = window.AdminDom;
    const time = window.AdminFormat.dateTime;
    let page = 0, keyword = "", loading = false;
    const rows = document.getElementById("project-rows");
    const previous = document.getElementById("previous-page");
    const next = document.getElementById("next-page");
    const detail = document.getElementById("project-detail");
    const labels = {id: "项目 ID", name: "项目／产品名称", websiteUrl: "官网或资料 URL", industry: "行业／品类", coreFeatures: "核心功能", targetAudience: "目标用户群体", aliases: "别名／品牌名", competitors: "主要竞品", targetMarket: "目标市场", targetLanguage: "目标语言", sellingPoints: "核心卖点", pricing: "价格说明", keywords: "目标关键词"};
    function showDetail(project) {
        document.getElementById("detail-name").textContent = project.name;
        const fields = document.getElementById("detail-fields"); fields.replaceChildren();
        for (const [key, label] of Object.entries(labels)) {
            const group = document.createElement("div"), term = document.createElement("dt"), value = document.createElement("dd");
            term.textContent = label; value.textContent = Array.isArray(project[key]) ? project[key].join("\n") || "未填写" : project[key] || "未填写";
            group.append(term, value); fields.append(group);
        }
        detail.hidden = false; detail.scrollIntoView({behavior: "smooth", block: "start"});
    }
    async function loadProjects() {
        loading = true; previous.disabled = true; next.disabled = true; showError(""); detail.hidden = true;
        try {
            const result = await request(`/projects?page=${page}&size=20&keyword=${encodeURIComponent(keyword)}`);
            rows.replaceChildren(...result.items.map(projectRow));
            if (!result.items.length) {
                const cell = element("td", "table-message", keyword ? "没有匹配的项目，请调整名称关键词。" : "暂无项目，点击“创建项目”保存第一份基础档案。");
                cell.colSpan = 6;
                const row = element("tr");
                row.append(cell);
                rows.append(row);
            }
            document.getElementById("project-total").textContent = `共 ${result.total} 个项目`;
            document.getElementById("project-page").textContent = `第 ${page + 1} 页`;
            previous.disabled = page === 0; next.disabled = (page + 1) * 20 >= result.total;
        } catch (failure) { showError(failure.message); document.getElementById("project-total").textContent = "加载失败"; }
        finally { loading = false; }
    }
    /** 列表里的一行项目：ID、名称、行业、资料链接、创建时间，以及查看信息和删除。 */
    function projectRow(project) {
        const row = element("tr");
        for (const value of [project.id, project.name, project.industry]) row.append(element("td", null, value));
        const source = element("a", null, "查看资料");
        source.href = project.websiteUrl;
        source.target = "_blank";
        source.rel = "noopener noreferrer";
        const sourceCell = element("td");
        sourceCell.append(source);
        const action = element("td");
        const remove = button("删除", () => deleteProject(project, remove));
        action.append(button("查看信息", () => showDetail(project)), remove);
        row.append(sourceCell, element("td", null, time(project.createdAt)), action);
        return row;
    }
    /** 二次确认后删除项目及其全部诊断数据；执行中的任务和报告也会被删除，删除后回到当前页刷新。 */
    async function deleteProject(project, button) {
        const message = `确定删除项目 #${project.id}（${project.name}）吗？\n将同时删除该项目的诊断方案、诊断任务、诊断结果、诊断报告和回答分析，执行中的任务和报告也会被删除，删除后无法恢复。\n如需保留，请先在“数据导入导出”中导出。`;
        if (loading || !window.confirm(message)) return;
        button.disabled = true; showError("");
        const notice = document.getElementById("project-success");
        try {
            await request(`/projects/${encodeURIComponent(project.id)}`, {method: "DELETE"});
            // 删除的是当前页最后一条时回到上一页，避免停留在空页
            if (rows.children.length === 1 && page > 0) page--;
            await loadProjects();
            notice.textContent = `项目 #${project.id}（${project.name}）及其诊断数据已删除`; notice.hidden = false;
        } catch (failure) { showError(`删除失败：${failure.message}`); button.disabled = false; }
    }
    document.getElementById("project-search").addEventListener("submit", event => {
        event.preventDefault(); if (loading) return; keyword = document.getElementById("keyword").value.trim(); page = 0; loadProjects();
    });
    previous.addEventListener("click", () => { if (!loading && page > 0) { page--; loadProjects(); } });
    next.addEventListener("click", () => { if (!loading) { page++; loadProjects(); } });
    document.getElementById("close-detail").addEventListener("click", () => { detail.hidden = true; });

    // 创建项目弹窗：原来是单独的「项目创建」页面，2026-12-02 用户要求改成列表页上的弹窗，不再单独占菜单
    const dialog = document.getElementById("project-dialog");
    const form = document.getElementById("project-form");
    const submit = document.getElementById("create-project");
    let creating = false;
    const guard = window.AdminDialogs.guardForm(form, () => creating);

    /** 打开空白的创建窗口，记下此时的内容，关闭前据此判断有没有填过。 */
    function openCreateDialog() {
        guard.remember();
        dialog.showModal();
        form.elements.name.focus();
    }

    /** 提交创建：成功后关窗，清空查询条件回到第一页刷新，并提示新项目的 ID；失败时在窗口里提示原因，已填内容保留。 */
    async function createProject(event) {
        event.preventDefault();
        if (creating) return;
        creating = true; submit.disabled = true; submit.textContent = "正在创建…"; showMessage("project-form-error");
        try {
            const saved = await request("/projects", {method: "POST", body: JSON.stringify(readProject())});
            creating = false;
            dialog.close();
            keyword = ""; page = 0; document.getElementById("keyword").value = "";
            await loadProjects();
            const notice = document.getElementById("project-success");
            notice.textContent = `项目创建成功，项目 ID：${saved.id}`; notice.hidden = false;
        } catch (failure) { showMessage("project-form-error", failure.message); }
        finally { creating = false; submit.disabled = false; submit.textContent = "创建项目"; }
    }

    /** 读出表单内容；别名、竞品、关键词按行拆成列表，去掉空行。 */
    function readProject() {
        const project = Object.fromEntries(new FormData(form));
        for (const field of ["aliases", "competitors", "keywords"]) {
            project[field] = project[field].split(/\r?\n/).map(value => value.trim()).filter(Boolean);
        }
        return project;
    }

    document.getElementById("open-project-dialog").addEventListener("click", openCreateDialog);
    form.addEventListener("submit", createProject);
    // ×、取消、ESC、点窗口外面都走同一个判断：保存中不关，填过内容先确认；关掉即丢弃填写内容
    for (const closer of dialog.querySelectorAll("[data-close-dialog]")) {
        closer.addEventListener("click", () => { if (guard.canClose()) dialog.close(); });
    }
    window.AdminDialogs.bind([dialog], {canClose: guard.canClose, onClose: () => { form.reset(); showMessage("project-form-error"); }});
    loadProjects();
})();
