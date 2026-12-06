"use strict";
/** 内容工作台：优化稿入库后，在预发布弹窗确认最终稿并创建逐平台草稿。 */
(() => {
    const publishStatusLabels = window.PublishStatus.labels;
    const requestJson = window.AdminHttp.requestJson;
    const formatDate = window.AdminFormat.dateTime;
    const {button} = window.AdminDom;
    const {appendDraftEntry, appendWebLink} = window.UrlUtils;
    const pageSize = 20;
    let currentPage = 0;
    let currentDetail = null;
    let selectedRecordId = null;
    let checkedRecordId = null;
    /** 预发布在后台执行，详情弹窗里有未完成记录时定时刷新；记录停在“预发布中”待核对时最多刷新 15 分钟。 */
    const pendingPublishStatuses = ["INITIALIZED", "PRE_PUBLISHING"];
    const publishPollIntervalMillis = 3000;
    const publishPollLimitMillis = 15 * 60 * 1000;
    let publishPollTimer = null;
    let publishPollStartedAt = 0;

    const recordRows = document.querySelector("#record-rows");
    const pageNotice = document.querySelector("#page-notice");
    const optimizeDialog = document.querySelector("#optimize-dialog");
    const detailDialog = document.querySelector("#detail-dialog");
    const platformDialog = document.querySelector("#platform-dialog");

    document.querySelector("#open-optimize").addEventListener("click", () => optimizeDialog.showModal());
    document.querySelector("#optimize-form").addEventListener("submit", submitOptimization);
    document.querySelector("#submit-prepublish").addEventListener("click", submitPrePublish);
    // 详情弹窗关闭即停止刷新，下次打开重新计时
    detailDialog.addEventListener("close", () => {
        clearTimeout(publishPollTimer);
        publishPollStartedAt = 0;
    });
    document.querySelector("#prepublish-selected").addEventListener("click", () => openPlatformSelection(checkedRecordId));
    document.querySelector("#select-all-platforms").addEventListener("click", () => togglePlatformSelection(true));
    document.querySelector("#clear-platforms").addEventListener("click", () => togglePlatformSelection(false));
    document.querySelector("#previous-page").addEventListener("click", () => loadContentRecords(currentPage - 1));
    document.querySelector("#next-page").addEventListener("click", () => loadContentRecords(currentPage + 1));
    document.querySelectorAll("[data-close]").forEach(closer => closer.addEventListener("click", () => {
        document.getElementById(closer.dataset.close).close();
    }));
    loadContentRecords(0);

    /** 分页加载摘要，正文只在用户查看详情时读取。 */
    async function loadContentRecords(page) {
        try {
            const result = await requestJson(`/content/optimize/list?page=${page}&size=${pageSize}`);
            currentPage = page;
            checkedRecordId = null;
            document.querySelector("#prepublish-selected").disabled = true;
            renderContentRows(result.items || []);
            document.querySelector("#record-total").textContent = `共 ${result.total} 篇`;
            document.querySelector("#page-label").textContent = `第 ${page + 1} 页`;
            document.querySelector("#previous-page").disabled = page === 0;
            document.querySelector("#next-page").disabled = (page + 1) * pageSize >= result.total;
            hideMessage(pageNotice);
        } catch (error) {
            showMessage(pageNotice, `内容列表加载失败：${error.message}`, "error");
            if (recordRows.querySelector(".table-message")) {
                showEmptyRows("暂时无法读取内容记录，请刷新页面重试。");
            }
        }
    }

    /** 列表只展示发布概览，单篇的草稿链接留在详情里。 */
    function renderContentRows(records) {
        if (records.length === 0) {
            showEmptyRows("暂无内容记录，请点击“新建优化”开始。");
            return;
        }
        recordRows.replaceChildren(...records.map(record => {
            const row = document.createElement("tr");
            const selectCell = document.createElement("td");
            const checkbox = document.createElement("input");
            checkbox.type = "checkbox";
            checkbox.className = "record-checkbox";
            checkbox.setAttribute("aria-label", `选择内容：${record.title}`);
            checkbox.addEventListener("change", () => {
                document.querySelectorAll(".record-checkbox").forEach(input => {
                    if (input !== checkbox) input.checked = false;
                });
                checkedRecordId = checkbox.checked ? record.id : null;
                document.querySelector("#prepublish-selected").disabled = checkedRecordId === null;
            });
            selectCell.append(checkbox);
            const titleCell = document.createElement("td");
            titleCell.className = "record-title";
            titleCell.textContent = record.title;
            const id = document.createElement("small");
            id.className = "record-id";
            id.textContent = `记录 #${record.id}`;
            titleCell.append(id);

            const statusCell = document.createElement("td");
            statusCell.textContent = record.publishRecordCount ? "查看各平台状态" : "待预发布";
            const draftCell = document.createElement("td");
            draftCell.textContent = `${record.draftCount} 草稿 · ${record.processingCount} 进行中 · ${record.failedCount} 失败`;
            const dateCell = document.createElement("td");
            dateCell.textContent = formatDate(record.createdAt);
            const actionCell = document.createElement("td");
            const actions = document.createElement("div");
            actions.className = "row-actions";
            actions.append(button("查看详情", () => openContentDetail(record.id)));
            actions.append(button("预发布", () => openPlatformSelection(record.id)));
            actionCell.append(actions);
            row.append(selectCell, titleCell, statusCell, draftCell, dateCell, actionCell);
            return row;
        }));
    }

    /** 优化成功后返回已入库记录，再刷新列表；失败时不伪造新记录。 */
    async function submitOptimization(event) {
        event.preventDefault();
        const form = event.currentTarget;
        const submitButton = document.querySelector("#submit-optimize");
        const errorNode = document.querySelector("#optimize-error");
        submitButton.disabled = true;
        submitButton.textContent = "正在优化并保存…";
        hideMessage(errorNode);
        try {
            const fields = new FormData(form);
            const body = {
                title: String(fields.get("title") || "").trim(),
                content: String(fields.get("content") || ""),
                optimizationPreference: String(fields.get("optimizationPreference") || ""),
                strategies: [], references: []
            };
            await requestJson("/content/optimize/optimize", {method: "POST", body: JSON.stringify(body)});
            form.reset();
            optimizeDialog.close();
            await loadContentRecords(0);
        } catch (error) {
            showMessage(errorNode, `优化或保存失败：${error.message}`, "error");
        } finally {
            submitButton.disabled = false;
            submitButton.textContent = "优化并保存";
        }
    }

    /** 读取原文、优化稿及各平台发布结果；最终稿仅在预发布弹窗中确认。 */
    async function openContentDetail(recordId) {
        try {
            currentDetail = await requestJson(`/content/optimize/detail/${recordId}`);
            const record = currentDetail.record;
            document.querySelector("#detail-title").textContent = record.title;
            // 仅转换详情视图，预发布编辑框及实际提交仍使用接口原文。
            MarkdownView.render(document.querySelector("#original-content"), record.originalContent);
            MarkdownView.render(document.querySelector("#optimized-content"), record.optimizedContent);
            renderWarnings(record.warnings || []);
            renderCitations(record.citations || []);
            renderPublishRecords(currentDetail.publishRecords || []);
            if (!detailDialog.open) detailDialog.showModal();
            schedulePublishPolling(recordId);
        } catch (error) {
            showMessage(pageNotice, `内容详情读取失败：${error.message}`, "error");
        }
    }

    /** 按优化记录 ID 找到各平台发布记录；平台状态以数据库记录为准。 */
    async function openPlatformSelection(recordId) {
        const errorNode = document.querySelector("#platform-error");
        hideMessage(errorNode);
        try {
            const [detail, platforms] = await Promise.all([
                requestJson(`/content/optimize/detail/${recordId}`), requestJson("/content/publish/platforms")
            ]);
            selectedRecordId = recordId;
            document.querySelector("#platform-dialog-title").textContent = `${detail.record.title} · 选择一个或多个平台创建草稿`;
            document.querySelector("#publication-title").value = detail.record.title;
            document.querySelector("#publication-content").value = detail.record.optimizedContent;
            const publishRecords = new Map((detail.publishRecords || [])
                .filter(record => record.contentOptimizationRecordId === detail.record.id)
                .map(record => [record.platformType, record]));
            const options = document.querySelector("#platform-options");
            options.replaceChildren(...platforms.map(platform =>
                createPlatformOption(platform, publishRecords.get(platform.platformType))));
            platformDialog.showModal();
        } catch (error) {
            showMessage(pageNotice, `平台选择加载失败：${error.message}`, "error");
        }
    }

    /** 用户确认最终稿和平台后才提交；明确预发布失败的平台允许重新创建草稿。 */
    async function submitPrePublish() {
        const selected = [...document.querySelectorAll("#platform-options input:checked")].map(input => input.value);
        const publicationTitle = document.querySelector("#publication-title").value.trim();
        const publicationContent = document.querySelector("#publication-content").value;
        const errorNode = document.querySelector("#platform-error");
        if (!publicationTitle || !publicationContent.trim()) {
            showMessage(errorNode, "请确认最终发布标题和正文。", "error");
            return;
        }
        if (selected.length === 0) {
            showMessage(errorNode, "请至少选择一个待预发布或预发布失败的平台。", "error");
            return;
        }
        const submitButton = document.querySelector("#submit-prepublish");
        submitButton.disabled = true;
        submitButton.textContent = "正在提交…";
        hideMessage(errorNode);
        try {
            await requestJson(`/content/publish/${selectedRecordId}/pre-publish`, {
                method: "POST", body: JSON.stringify({publicationTitle, publicationContent, platformTypes: selected})
            });
            platformDialog.close();
            publishPollStartedAt = Date.now();
            await loadContentRecords(currentPage);
            await openContentDetail(selectedRecordId);
        } catch (error) {
            showMessage(errorNode, `预发布提交失败：${error.message}`, "error");
        } finally {
            submitButton.disabled = false;
            submitButton.textContent = "确认并创建草稿";
        }
    }

    /**
     * 详情弹窗打开且仍有待预发布或预发布中的记录时，3 秒后重新读取详情；全部结束后刷新列表计数。
     * 超过 15 分钟仍未结束的视为待人工核对，不再刷新。
     */
    function schedulePublishPolling(recordId) {
        clearTimeout(publishPollTimer);
        const pending = (currentDetail?.publishRecords || []).some(record => pendingPublishStatuses.includes(record.publishStatus));
        if (!pending) {
            // 本次提交的记录都已结束，刷新列表里的平台计数
            if (publishPollStartedAt) loadContentRecords(currentPage);
            publishPollStartedAt = 0;
            return;
        }
        if (!publishPollStartedAt) publishPollStartedAt = Date.now();
        if (Date.now() - publishPollStartedAt > publishPollLimitMillis) return;
        publishPollTimer = setTimeout(() => {
            if (detailDialog.open && currentDetail?.record?.id === recordId) openContentDetail(recordId);
        }, publishPollIntervalMillis);
    }

    /** 仅成功状态置灰；明确失败可重试，进行中状态不可重复提交。 */
    function createPlatformOption(platform, publishRecord) {
        const label = document.createElement("label");
        label.className = "platform-option";
        const succeeded = ["PRE_PUBLISHED", "PUBLISHED"].includes(publishRecord?.publishStatus);
        const retryable = publishRecord?.publishStatus === "PRE_PUBLISH_FAILED"
            && !publishRecord.remoteContentId && !publishRecord.draftUrl && !publishRecord.publishedUrl;
        if (succeeded) label.classList.add("platform-option-success");
        const checkbox = document.createElement("input");
        checkbox.type = "checkbox";
        checkbox.value = platform.platformType;
        checkbox.disabled = Boolean(publishRecord) && !retryable;
        const name = document.createElement("span");
        const status = publishRecord
            ? publishStatusLabels[publishRecord.publishStatus] || "状态未知" : "";
        name.textContent = `${platform.displayName}${status ? ` · ${status}` : ""}${retryable ? " · 可重试" : ""}`;
        label.append(checkbox, name);
        return label;
    }

    function togglePlatformSelection(checked) {
        document.querySelectorAll("#platform-options input:not(:disabled)").forEach(input => { input.checked = checked; });
    }

    function renderPublishRecords(records) {
        const container = document.querySelector("#publish-record-list");
        container.replaceChildren(...records.map(record => {
            const item = document.createElement("div");
            item.className = "publish-record-item";
            const name = document.createElement("strong");
            name.textContent = record.platformDisplayName;
            const status = document.createElement("span");
            status.textContent = publishStatusLabels[record.publishStatus] || record.publishStatus;
            item.append(name, status);
            if (record.remoteContentId) {
                const id = document.createElement("span");
                id.textContent = `平台 ID：${record.remoteContentId}`;
                item.append(id);
            }
            appendDraftEntry(item, record);
            if (record.failureReason) {
                const reason = document.createElement("span");
                reason.textContent = record.failureReason;
                item.append(reason);
            }
            return item;
        }));
    }

    function renderWarnings(warnings) {
        const node = document.querySelector("#optimization-warnings");
        node.hidden = warnings.length === 0;
        node.textContent = warnings.join("\n");
    }

    function renderCitations(citations) {
        const node = document.querySelector("#optimization-citations");
        node.hidden = citations.length === 0;
        node.replaceChildren(...citations.map(citation => {
            const item = document.createElement("span");
            const title = citation.title || citation.url || "未命名引用";
            // 无有效网页地址时仍保留引用名称，不生成可执行链接。
            const link = appendWebLink(item, citation.url, title);
            if (link) return link;
            item.textContent = title;
            return item;
        }));
    }

    function showEmptyRows(message) {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.className = "table-message";
        cell.colSpan = 6;
        cell.textContent = message;
        row.append(cell);
        recordRows.replaceChildren(row);
    }

    function showMessage(node, message, type) {
        node.textContent = message;
        node.className = node === pageNotice ? `notice notice-${type}` : "form-error";
        node.hidden = false;
    }

    function hideMessage(node) {
        node.hidden = true;
    }
})();
