"use strict";
(() => {
    const version = "20261027-delete1";
    const request = window.AdminHttp.requestJson;
    const error = document.getElementById("project-error");
    const showError = message => { error.textContent = message; error.hidden = !message; };
    const form = document.getElementById("project-form");
    if (form) {
        form.addEventListener("submit", async event => {
            event.preventDefault();
            const button = document.getElementById("create-project");
            if (button.disabled) return;
            showError(""); button.disabled = true; button.textContent = "正在创建…";
            const project = Object.fromEntries(new FormData(form));
            for (const field of ["aliases", "competitors", "keywords"]) {
                project[field] = project[field].split(/\r?\n/).map(value => value.trim()).filter(Boolean);
            }
            try {
                const saved = await request("/projects", {method: "POST", body: JSON.stringify(project)});
                location.href = `./projects.html?v=${version}&created=${saved.id}`;
            } catch (failure) {
                showError(failure.message); button.disabled = false; button.textContent = "创建项目";
            }
        });
        return;
    }
    const {element, button} = window.AdminDom;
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
    const created = new URLSearchParams(location.search).get("created");
    if (/^\d+$/.test(created || "")) {
        const notice = document.getElementById("project-success"); notice.textContent = `项目创建成功，项目 ID：${created}`; notice.hidden = false;
    }
    loadProjects();
})();
