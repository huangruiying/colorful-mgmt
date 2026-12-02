"use strict";
/** 项目列表页：查询、删除项目，「查看信息」窗口；「+ 创建项目」打开的对话式创建窗口在 project-smart-create.js（2026-12-03 原来手填的创建窗口已删）。依赖 shared/http.js、dom.js、format.js、dialog.js。 */
(() => {
    const request = window.AdminHttp.requestJson;
    const error = document.getElementById("project-error");
    const showError = message => { error.textContent = message; error.hidden = !message; };
    const {element, button} = window.AdminDom;
    const time = window.AdminFormat.dateTime;
    let page = 0, keyword = "", loading = false;
    const rows = document.getElementById("project-rows");
    const previous = document.getElementById("previous-page");
    const next = document.getElementById("next-page");
    const detailDialog = document.getElementById("project-detail-dialog");
    // 「查看信息」逐项列出的资料：text 原样显示（多句的按原样一句一行），list 是数组、用顿号连成一段
    const DETAIL_FIELDS = [["industry", "行业/品类", "text"], ["coreFeatures", "核心功能", "text"], ["targetAudience", "目标用户群体", "text"],
        ["aliases", "别名/品牌名", "list"], ["competitors", "主要竞品", "list"], ["targetMarket", "目标市场", "text"], ["targetLanguage", "目标语言", "text"],
        ["sellingPoints", "核心卖点", "text"], ["pricing", "价格说明", "text"], ["keywords", "目标关键词", "list"]];
    /**
     * 在「查看信息」弹窗里列出项目已保存的全部资料，只读（2026-12-03 用户要求改成弹窗；两列排版参差、分组加圆点和标签又嫌有 AI 味，
     * 改为传统后台的描述表：左列字段名、右列内容；又嫌太普通，顶部加上和诊断报告抬头同款的主题横幅）。
     * 横幅里是「项目档案」、项目名称，以及项目 ID、创建时间和官网；正文没填的写“未填写”。
     * 打开时焦点放在正文上（可用键盘滚动），避免右上角关闭按钮出现焦点框。
     */
    function showDetail(project) {
        document.getElementById("detail-name").textContent = project.name;
        const site = element("a", null, project.websiteUrl);
        site.href = project.websiteUrl;
        site.target = "_blank";
        site.rel = "noopener noreferrer";
        document.getElementById("detail-meta").replaceChildren(...[["项目 ID", project.id], ["创建时间", time(project.createdAt)], ["官网", site]]
            .map(([label, value]) => {
                const item = element("div");
                const content = element("dd");
                content.append(value);
                item.append(element("dt", null, label), content);
                return item;
            }));
        const table = element("table", "detail-table");
        const body = element("tbody");
        for (const [key, label, kind] of DETAIL_FIELDS) body.append(detailRow(label, kind === "list" ? (project[key] || []).join("、") : project[key]));
        table.append(body);
        document.getElementById("detail-fields").replaceChildren(table);
        // 2026-12-03 用户要求「查看信息」也用弹窗，与创建窗口一致；只读，关窗不用确认
        detailDialog.showModal();
        const scroller = detailDialog.querySelector(".form-dialog-body");
        scroller.scrollTop = 0;
        scroller.focus();
    }
    /** @return {HTMLTableRowElement} 描述表的一行：左边字段名，右边内容；没填时是浅灰的“未填写” */
    function detailRow(label, value) {
        const row = element("tr");
        const head = element("th", null, label);
        head.scope = "row";
        const text = typeof value === "string" ? value.trim() : "";
        row.append(head, element("td", text ? null : "detail-empty", text || "未填写"));
        return row;
    }
    async function loadProjects() {
        loading = true; previous.disabled = true; next.disabled = true; showError("");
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
        if (loading) return;
        // 站内确认框（2026-12-03 替代浏览器自带的确认框）
        const confirmed = await window.AdminDialogs.confirm({kicker:"删除项目", title:`确定删除项目 #${project.id}「${project.name}」？`,
            message:"将同时删除该项目的诊断方案、诊断任务、诊断结果、诊断报告和回答分析，执行中的任务和报告也会被删除，删除后无法恢复。\n如需保留，请先在“数据导入导出”中导出。",
            confirmText:"确认删除", destructive:true});
        if (!confirmed) return;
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
    for (const closer of detailDialog.querySelectorAll("[data-close-detail]")) closer.addEventListener("click", () => detailDialog.close());
    window.AdminDialogs.bind([detailDialog], {canClose: () => true, onClose: () => {}});

    /** 新项目创建后：清空查询条件回到第一页刷新，并提示新项目的 ID。 */
    async function showCreatedProject(saved) {
        keyword = ""; page = 0; document.getElementById("keyword").value = "";
        await loadProjects();
        const notice = document.getElementById("project-success");
        notice.textContent = `项目创建成功，项目 ID：${saved.id}`; notice.hidden = false;
    }

    // 创建窗口（project-smart-create.js）创建成功后派发这个事件
    document.addEventListener("project-created", event => showCreatedProject(event.detail));
    loadProjects();
})();
