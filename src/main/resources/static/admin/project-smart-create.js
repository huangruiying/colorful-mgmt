"use strict";
/**
 * 项目列表页「+ 创建项目」打开的创建窗口：像聊天一样一问一答建项目。先填名称和官网，点「继续」调用一次模型拿到全部字段的候选，
 * 之后每次问一个字段，候选默认选中，可以点选、「+ 自定义」，可选字段能跳过；回答留在对话里，可以「修改」；问完汇总确认再创建。
 * <p>是唯一的创建入口（2026-12-03 用户要求删掉原来手填的创建窗口和单独的「智能创建」按钮；模型不可用时可选「不用推荐，自己填写」逐题手填）。
 * 聊天式与一次推荐全部是用户选定的（2026-12-02）。推荐走 POST /projects/profile-suggestions，
 * 只返回候选不保存；创建仍走 POST /projects，成功后派发 project-created 事件，由 projects.js 刷新列表并提示新项目 ID。
 * 依赖 shared/http.js、dom.js、async.js、dialog.js，在 projects.js 之后加载。候选和回答一律按纯文本显示。</p>
 */
(() => {
    const {byId, element, button, showMessage} = window.AdminDom;
    const request = window.AdminHttp.requestJson;
    // 十个问题，顺序即提问顺序。join 是选中的候选连成一段文字时用的分隔，list 表示接口收的是数组；required 的至少选一项。
    // 存法与「创建项目」窗口一致：行业、市场、语言用顿号连成一段，功能、人群、卖点、价格每条一行，别名、竞品、关键词是列表
    const FIELDS = [
        {key:"industry", label:"行业/品类", required:true, join:"、", ask:name => name + " 属于什么行业或品类？"},
        {key:"coreFeatures", label:"核心功能", required:true, join:"\n", ask:() => "它有哪些核心功能？"},
        {key:"targetAudience", label:"目标用户群体", required:true, join:"\n", ask:() => "主要面向哪些用户？"},
        {key:"aliases", label:"别名/品牌名", list:true, ask:() => "它还有哪些别名、简称或英文名？"},
        {key:"competitors", label:"主要竞品", list:true, ask:() => "主要竞品有哪些？"},
        {key:"targetMarket", label:"目标市场", join:"、", ask:() => "主要面向哪些市场（国家或地区）？"},
        {key:"targetLanguage", label:"目标语言", join:"、", ask:() => "目标用户主要使用哪些语言？"},
        {key:"sellingPoints", label:"核心卖点", join:"\n", ask:() => "和竞品相比，核心卖点是什么？"},
        {key:"pricing", label:"价格说明", join:"\n", ask:() => "价格或收费方式是怎样的？"},
        {key:"keywords", label:"目标关键词", list:true, ask:() => "希望监测用户向 AI 提出的哪些问题或关键词？"}
    ];
    const dialog = byId("smart-project-dialog");
    const form = byId("smart-project-form");
    const log = byId("smart-chat");
    const submit = byId("create-smart-project");
    const suggestions = window.AdminAsync.createRequestScope();
    let creating = false;
    let state = initialState();
    // 已经显示过的消息标识：重画时只有新出现的消息播放进入动画，已在的保持不动
    let shownKeys = new Set();
    // 「正在输入」停顿结束后再出下一个问题的计时器；修改回答或关窗时取消
    let pendingTimer = null;
    // 确定一个回答后，「正在输入」停多久再出下一个问题（毫秒）：0.4 秒用户觉得下一题弹得太快，2026-12-03 改为 0.8 秒
    const THINKING_PAUSE = 800;
    // 对话区跟随滚动的用时（毫秒）：浏览器自带的平滑滚动太快、也调不了，2026-12-03 用户反馈确定后整体上移太快，改为自己控制时长和缓动
    const SCROLL_DURATION = 900;
    // 点「继续」后窗口从小框长到聊天窗口高度的用时（毫秒）；填名称官网时窗口只有内容那么高，免得下面一大片空白（2026-12-03 用户要求）
    const EXPAND_DURATION = 600;
    // 正在进行的跟随滚动，新的滚动开始或用户自己滚动时取消
    let scrollFrame = null;
    // 系统设置了减少动态效果时不放动画、不停顿
    const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    // 对话状态写进带 name 的隐藏框（见 syncSnapshot），关窗前比较内容有没有改动时，候选的选择和回答进度也算在内
    const guard = window.AdminDialogs.guardForm(form, () => creating);

    /**
     * 对话的全部状态，界面每次按它重画。
     * phase：start 填名称官网、suggesting 等推荐、failed 推荐失败、asking 逐个提问、review 汇总确认。
     * answers 里每个字段是候选列表（text、selected、custom 为用户自己加的）和是否已回答。
     * thinking：刚确定一个回答、下一个问题还没出来，显示「正在输入」。
     */
    function initialState() {
        return {phase:"start", name:"", websiteUrl:"", failure:"", current:-1, thinking:false,
            answers:Object.fromEntries(FIELDS.map(field => [field.key, {candidates:[], answered:false}]))};
    }

    /** 把对话状态写进隐藏框，供关窗前比较。 */
    function syncSnapshot() {
        byId("smart-snapshot").value = JSON.stringify(state);
    }

    /** 按状态重画整段对话、底部进度和「创建项目」按钮；只在切换问题或阶段时调用，点选候选不重画。 */
    function render() {
        const nodes = buildConversation();
        markNewNodes(nodes);
        log.replaceChildren(...nodes);
        syncSnapshot();
        const answered = FIELDS.filter(field => state.answers[field.key].answered).length;
        byId("smart-progress").textContent = {start:"第一步：名称和官网", suggesting:"项目资料生成中…", failed:"推荐失败"}[state.phase]
            || (state.phase === "review" ? "10 个问题都已回答，确认后创建" : "已回答 " + answered + " / " + FIELDS.length);
        submit.disabled = state.phase !== "review" || creating;
        scrollToActive();
    }

    /**
     * 把正在进行的那条消息（带 data-active）滚进对话区的可见范围：只在它露不全时滚，滚动用 SCROLL_DURATION，开头和结尾慢、中间快。
     * 新的滚动从当前位置接着走，取代还没滚完的；消息比可见区还高时让它的顶端露出来；系统设置了减少动态效果时直接到位。
     */
    function scrollToActive() {
        const target = log.querySelector("[data-active]");
        const box = log.closest(".form-dialog-body");
        if (!target || !box) return;
        const view = box.getBoundingClientRect(), rect = target.getBoundingClientRect(), margin = 16;
        let delta = rect.bottom > view.bottom - margin ? rect.bottom - view.bottom + margin : 0;
        if (rect.top - delta < view.top + margin) delta = rect.top - view.top - margin;
        cancelAnimationFrame(scrollFrame);
        const from = box.scrollTop, to = Math.max(0, Math.min(from + delta, box.scrollHeight - box.clientHeight));
        if (to === from) return;
        if (reducedMotion) {
            box.scrollTop = to;
            return;
        }
        const start = performance.now();
        const step = now => {
            const progress = Math.min(1, (now - start) / SCROLL_DURATION);
            // 三次缓入缓出：起步和收尾都慢
            const eased = progress < .5 ? 4 * progress ** 3 : 1 - (-2 * progress + 2) ** 3 / 2;
            box.scrollTop = from + (to - from) * eased;
            if (progress < 1) scrollFrame = requestAnimationFrame(step);
        };
        scrollFrame = requestAnimationFrame(step);
    }

    /**
     * 给这次新出现的消息加进入动画（.chat-enter），已经显示过的不加，整段重画时不会全部重播；窗口刚打开的第一屏不加。
     * @param {HTMLElement[]} nodes 这次要显示的消息，每条带 data-key
     */
    function markNewNodes(nodes) {
        const keys = new Set(nodes.map(node => node.dataset.key));
        if (shownKeys.size) {
            nodes.forEach((node, index) => {
                if (shownKeys.has(node.dataset.key)) return;
                node.classList.add("chat-enter");
                // 问题和它的卡片同时新出现时，卡片等问题打完字再出来；只重新展开卡片（点了「修改」）时不用等
                const question = nodes[index - 1];
                if (node.matches(".chat-card") && question?.matches(".chat-question") && !shownKeys.has(question.dataset.key)) {
                    node.style.setProperty("--chars", question.style.getPropertyValue("--chars"));
                    node.classList.add("after-typing");
                }
            });
        }
        shownKeys = keys;
    }

    /** @return {HTMLElement[]} 按顺序排好的对话：开场白、名称官网、推荐中或失败提示、已问过和正在问的问题、正在输入、汇总 */
    function buildConversation() {
        const nodes = [keyed("intro", systemMessage("先告诉我项目/产品名称和官网。"))];
        if (state.phase === "start") return [...nodes, keyed("start", startCard())];
        nodes.push(keyed("basics", userMessage(state.name + "\n" + state.websiteUrl)));
        if (state.phase === "suggesting") return [...nodes, keyed("suggesting", loadingMessage(state.name + " 项目资料生成中"))];
        if (state.phase === "failed") return [...nodes, keyed("failed", failureCard())];
        // 已回答的和正在问的按提问顺序排；修改前面的回答时，它在原位置重新展开，后面已回答的照常显示
        FIELDS.forEach((field, index) => {
            const answer = state.answers[field.key];
            if (!answer.answered && index !== state.current) return;
            nodes.push(keyed("question-" + field.key, questionMessage(field, answer)));
            nodes.push(index === state.current ? keyed("card-" + field.key, choiceCard(field, index))
                : keyed("answer-" + field.key, answerMessage(field, index)));
        });
        if (state.thinking) nodes.push(keyed("thinking", typingMessage()));
        if (state.phase === "review") nodes.push(keyed("review", reviewMessage()));
        return nodes;
    }

    /** @return {HTMLElement} 带上消息标识的同一个元素，标识用来判断这条消息是不是新出现的 */
    function keyed(key, node) {
        node.dataset.key = key;
        return node;
    }

    /** @return {HTMLElement} 「正在输入」：只有三个跳动的点的气泡，确定一个回答后先停一下再出下一个问题，像对方在打字 */
    function typingMessage() {
        const message = loadingMessage("");
        message.classList.add("chat-typing");
        message.dataset.active = "true";
        return message;
    }

    /** @return {HTMLElement} 系统说的一句话，靠左 */
    function systemMessage(text) {
        return element("div", "chat-message from-system", text);
    }

    /** @return {HTMLElement} 系统说的一句话，后面跟三个依次闪动的点，表示还在等；点只是装饰，读屏只读文字 */
    function loadingMessage(text) {
        const message = systemMessage(text);
        const dots = element("span", "chat-loading");
        dots.setAttribute("aria-hidden", "true");
        dots.append(element("i"), element("i"), element("i"));
        message.append(dots);
        return message;
    }

    /** @return {HTMLElement} 用户的回答，靠右 */
    function userMessage(text) {
        return element("div", "chat-message from-user", text);
    }

    /** 第一步：名称和官网的输入框加「继续」；输入框里按回车等于点「继续」，不提交表单。 */
    function startCard() {
        const card = element("div", "chat-card");
        card.dataset.active = "true";
        const grid = element("div", "chat-card-grid");
        grid.append(textField("项目/产品名称", "name", "text", 200, "例如：迈极炫 MAGICSHINE", state.name),
            textField("官网或资料 URL", "websiteUrl", "url", 2048, "https://example.com", state.websiteUrl));
        card.append(grid, actions(button("继续", continueWithBasics, "primary-button")));
        return card;
    }

    /**
     * @param {string} label 标题
     * @param {string} name 表单字段名，与创建接口的字段同名
     * @param {string} type 输入框类型，官网用 url 以便浏览器校验
     * @param {number} maxLength 最多字符数，与创建项目一致
     * @param {string} placeholder 示例
     * @param {string} value 已填的值（推荐失败后不会回到这一步，这里只在首次打开时为空）
     * @return {HTMLLabelElement} 一个带标题的必填输入框
     */
    function textField(label, name, type, maxLength, placeholder, value) {
        const field = element("label", "form-field");
        const title = element("span", null, label + " ");
        title.append(element("em", null, "必填"));
        const input = element("input");
        Object.assign(input, {name, type, maxLength, placeholder, value, required:true, autocomplete:"off"});
        input.addEventListener("keydown", event => {
            if (event.key === "Enter" && !event.isComposing) {
                event.preventDefault();
                continueWithBasics();
            }
        });
        field.append(title, input);
        return field;
    }

    /** @return {HTMLElement} 一排操作按钮，靠右 */
    function actions(...buttons) {
        const row = element("div", "chat-actions");
        row.append(...buttons);
        return row;
    }

    /** 名称和官网填好后请求推荐；浏览器自带的校验不通过时不请求。 */
    function continueWithBasics() {
        const {name, websiteUrl} = form.elements;
        if (!name.reportValidity() || !websiteUrl.reportValidity()) return;
        state.name = name.value.trim();
        state.websiteUrl = websiteUrl.value.trim();
        expandDialog();
        requestSuggestions();
    }

    /**
     * 把窗口从刚好放下名称官网的高度，平滑长高到聊天窗口的固定高度（样式类 expanded），之后对话变长时窗口不再变。
     * 高度从「按内容」到固定值不能直接用样式过渡：先量出前后两个高度，用内联高度做过渡，结束后去掉内联高度；减少动效时直接到位。
     */
    function expandDialog() {
        if (dialog.classList.contains("expanded")) return;
        const from = dialog.getBoundingClientRect().height;
        dialog.classList.add("expanded");
        if (reducedMotion) return;
        const to = dialog.getBoundingClientRect().height;
        dialog.style.height = from + "px";
        // 先按旧高度排一次版，过渡才有起点
        dialog.getBoundingClientRect();
        dialog.style.transition = "height " + EXPAND_DURATION + "ms cubic-bezier(.4, 0, .2, 1)";
        dialog.style.height = to + "px";
        dialog.addEventListener("transitionend", clearExpandTransition, {once:true});
    }

    /** 去掉长高过渡用的内联高度，之后由样式类 expanded 决定高度；关窗时也调用，免得过渡没走完就关掉留下内联高度。 */
    function clearExpandTransition() {
        dialog.style.height = "";
        dialog.style.transition = "";
    }

    /**
     * 调用一次模型拿到全部字段的候选（2026-12-02 用户选定一次推荐全部），候选默认全部选中，然后问第一个问题。
     * 窗口关闭会取消等待，迟到的结果不再填进窗口；模型那边已经发出的调用不会因此撤回。失败时停在失败提示，可以重试或自己填写。
     */
    async function requestSuggestions() {
        state.phase = "suggesting";
        render();
        try {
            await suggestions.run(async ({signal, isCurrent}) => {
                const body = JSON.stringify({name:state.name, websiteUrl:state.websiteUrl});
                const result = await request("/projects/profile-suggestions", {method:"POST", body, signal});
                if (!isCurrent()) return;
                for (const field of FIELDS) {
                    state.answers[field.key].candidates = (result[field.key] || []).map(text => ({text, selected:true, custom:false}));
                }
                startQuestions();
            });
        } catch (failure) {
            state.phase = "failed";
            state.failure = failure.message;
            render();
        }
    }

    /** 从第一个问题开始问；推荐失败后选择自己填写时，各字段没有候选。 */
    function startQuestions() {
        state.phase = "asking";
        state.current = 0;
        render();
    }

    /** 推荐失败：说明原因，可以重试，或不用推荐自己逐项填写。 */
    function failureCard() {
        const card = element("div", "chat-card");
        card.dataset.active = "true";
        card.append(element("p", "form-error", "推荐失败：" + state.failure),
            actions(button("不用推荐，自己填写", startQuestions, "text-button"), button("重试", requestSuggestions, "primary-button")));
        return card;
    }

    /**
     * 系统提的一个问题，带必填、可跳过和没有推荐时的说明。
     * 问题新出现时（样式类 chat-enter）框先淡入，再一个字一个字打出问题，打完才出说明：每个字是一个小 span，
     * --i 是它的次序，--chars 是总字数，出现的时刻由样式按「框淡入时长 + 次序 × 每字间隔」推迟，不用计时器，重画时也不会留下没跑完的动画。
     */
    function questionMessage(field, answer) {
        const message = element("div", "chat-message from-system chat-question");
        const characters = [...field.ask(state.name)];
        const line = element("span", "chat-typewriter");
        characters.forEach((character, order) => {
            const span = element("span", null, character);
            span.style.setProperty("--i", order);
            line.append(span);
        });
        message.style.setProperty("--chars", characters.length);
        const notes = [field.required ? "必填，可多选" : "可多选，也可以跳过"];
        if (!answer.candidates.some(candidate => !candidate.custom)) notes.push("模型没有给出推荐，可以点「+ 自定义」自己填写");
        else notes.push("推荐的已默认选中，点一下取消");
        message.append(line, element("small", "chat-note", notes.join("；")));
        return message;
    }

    /** 正在问的问题：候选、「+ 自定义」、跳过（可选字段）和确定。 */
    function choiceCard(field, index) {
        const card = element("div", "chat-card");
        card.dataset.active = "true";
        const list = element("div", "choice-list");
        // --order 是出场次序，卡片新出现时候选按这个次序依次淡入
        state.answers[field.key].candidates.forEach((candidate, order) => {
            const node = chip(candidate);
            node.style.setProperty("--order", order);
            list.append(node);
        });
        const add = button("+ 自定义", () => startCustom(field, list, add), "choice-add");
        add.style.setProperty("--order", state.answers[field.key].candidates.length);
        list.append(add);
        const error = element("p", "form-error");
        error.hidden = true;
        const buttons = [button("确定", () => confirmAnswer(field, index, error), "primary-button")];
        if (!field.required) buttons.unshift(button("跳过", () => skipAnswer(field, index), "text-button"));
        card.append(list, error, actions(...buttons));
        return card;
    }

    /** 一个候选：点一下切换选中，直接改状态，不重画对话。 */
    function chip(candidate) {
        const node = button(candidate.text, () => {
            candidate.selected = !candidate.selected;
            node.setAttribute("aria-pressed", String(candidate.selected));
            syncSnapshot();
        }, "choice-chip");
        node.setAttribute("aria-pressed", String(candidate.selected));
        return node;
    }

    /**
     * 「+ 自定义」换成一个输入框：回车添加并选中，可以连着加几个；Esc 收起；失去焦点时有字就加上再收起。
     * 已有相同文字（不分大小写）的候选时只把它选中。输入框里的 Esc 只收起输入框，不关窗口；输入法选字时的回车、Esc 不处理。
     */
    function startCustom(field, list, add) {
        const input = element("input", "choice-input");
        input.maxLength = 200;
        input.placeholder = "输入后按回车";
        input.setAttribute("aria-label", "添加" + field.label);
        add.hidden = true;
        list.insertBefore(input, add);
        input.focus();
        // 移除输入框时浏览器会派发 blur，blur 里又会收起一次；只收起一次，避免重复移除报错
        let finished = false;
        const finish = () => {
            if (finished) return;
            finished = true;
            input.remove();
            add.hidden = false;
        };
        const addText = () => {
            const text = input.value.trim();
            input.value = "";
            if (!text) return;
            const candidates = state.answers[field.key].candidates;
            const existing = candidates.find(candidate => candidate.text.toLowerCase() === text.toLowerCase());
            if (existing) {
                existing.selected = true;
                list.querySelectorAll(".choice-chip")[candidates.indexOf(existing)].setAttribute("aria-pressed", "true");
            } else {
                const candidate = {text, selected:true, custom:true};
                candidates.push(candidate);
                list.insertBefore(chip(candidate), input);
            }
            syncSnapshot();
        };
        input.addEventListener("keydown", event => {
            if (event.isComposing) return;
            if (event.key === "Enter") {
                event.preventDefault();
                addText();
            } else if (event.key === "Escape") {
                event.preventDefault();
                event.stopPropagation();
                input.value = "";
                finish();
                add.focus();
            }
        });
        input.addEventListener("blur", () => {
            addText();
            finish();
        });
    }

    /** 确定这个问题的回答：必填的至少选一项；然后问下一个还没回答的问题，都回答了就汇总。 */
    function confirmAnswer(field, index, error) {
        // 自定义输入框里没按回车的文字，在点「确定」时输入框失去焦点就已加上，这里不用另外处理
        if (field.required && !state.answers[field.key].candidates.some(candidate => candidate.selected)) {
            error.textContent = "至少选择或添加一项";
            error.hidden = false;
            return;
        }
        state.answers[field.key].answered = true;
        moveToNextQuestion(index);
    }

    /** 跳过可选的问题：这一项不填。 */
    function skipAnswer(field, index) {
        state.answers[field.key].candidates.forEach(candidate => { candidate.selected = false; });
        state.answers[field.key].answered = true;
        moveToNextQuestion(index);
    }

    /**
     * 从刚回答的问题往后找下一个没回答的，再从头找；都回答了就进入汇总。
     * 先显示刚才的回答和「正在输入」，停 THINKING_PAUSE 再出下一个问题或汇总；系统设置了减少动态效果时不停顿。
     */
    function moveToNextQuestion(index) {
        const order = [...FIELDS.keys()].slice(index + 1).concat([...FIELDS.keys()].slice(0, index));
        const next = order.find(position => !state.answers[FIELDS[position].key].answered);
        state.current = -1;
        state.thinking = !reducedMotion;
        render();
        pendingTimer = setTimeout(() => {
            pendingTimer = null;
            state.thinking = false;
            state.phase = next === undefined ? "review" : "asking";
            state.current = next === undefined ? -1 : next;
            render();
        }, reducedMotion ? 0 : THINKING_PAUSE);
    }

    /** 取消还没走完的「正在输入」停顿，修改回答或关窗时调用，避免停顿结束后又跳到别的问题。 */
    function cancelPendingQuestion() {
        clearTimeout(pendingTimer);
        pendingTimer = null;
        state.thinking = false;
    }

    /** 用户的一条回答，旁边带「修改」，点了在原位置重新展开这个问题。 */
    function answerMessage(field, index) {
        const values = selectedValues(field);
        const message = userMessage(values.length ? values.join(field.join === "\n" ? "\n" : "、") : "跳过");
        const row = element("div", "chat-answer");
        row.append(button("修改", () => {
            cancelPendingQuestion();
            state.answers[field.key].answered = false;
            state.phase = "asking";
            state.current = index;
            render();
        }, "text-button"), message);
        return row;
    }

    /** @return {string[]} 某个字段选中的候选，按显示顺序 */
    function selectedValues(field) {
        return state.answers[field.key].candidates.filter(candidate => candidate.selected).map(candidate => candidate.text);
    }

    /** 汇总：逐项列出将要保存的资料，提示点「创建项目」或修改。 */
    function reviewMessage() {
        const message = systemMessage("资料都齐了，确认无误后点右下角「创建项目」；要改哪一项，点那条回答旁的「修改」。");
        const summary = element("dl", "chat-summary");
        for (const [label, value] of [["项目/产品名称", state.name], ["官网或资料 URL", state.websiteUrl],
            ...FIELDS.map(field => [field.label, selectedValues(field).join(field.join === "\n" ? "\n" : "、")])]) {
            summary.append(element("dt", null, label), element("dd", null, value || "未填写"));
        }
        message.append(summary);
        message.dataset.active = "true";
        return message;
    }

    /** 提交创建：只在汇总后可点；按「创建项目」相同的格式提交，成功后关窗并通知列表刷新，失败时提示原因、对话保留。 */
    async function createProject(event) {
        event.preventDefault();
        if (creating || state.phase !== "review") return;
        creating = true;
        submit.disabled = true;
        submit.textContent = "正在创建…";
        showMessage("smart-project-error");
        try {
            const saved = await request("/projects", {method:"POST", body:JSON.stringify(readProject())});
            creating = false;
            dialog.close();
            document.dispatchEvent(new CustomEvent("project-created", {detail:saved}));
        } catch (failure) {
            showMessage("smart-project-error", failure.message);
        } finally {
            creating = false;
            submit.textContent = "创建项目";
            submit.disabled = state.phase !== "review";
        }
    }

    /** @return {object} 创建项目的请求内容：文字字段按分隔连成一段，列表字段是数组 */
    function readProject() {
        const project = {name:state.name, websiteUrl:state.websiteUrl};
        for (const field of FIELDS) {
            const values = selectedValues(field);
            project[field.key] = field.list ? values : values.join(field.join);
        }
        return project;
    }

    /** 关窗后清空：停掉还没返回的推荐，对话回到第一步。 */
    function resetDialog() {
        suggestions.cancel();
        cancelPendingQuestion();
        clearExpandTransition();
        dialog.classList.remove("expanded");
        shownKeys = new Set();
        state = initialState();
        showMessage("smart-project-error");
        render();
    }

    // 用户自己滚动对话区时，停下正在进行的跟随滚动，不跟用户抢
    for (const type of ["wheel", "touchstart"]) {
        log.closest(".form-dialog-body").addEventListener(type, () => cancelAnimationFrame(scrollFrame), {passive:true});
    }
    byId("open-smart-project-dialog").addEventListener("click", () => {
        render();
        guard.remember();
        dialog.showModal();
        form.elements.name.focus();
    });
    form.addEventListener("submit", createProject);
    // ×、取消、ESC、点窗口外面都走同一个判断：创建中不关，填过内容或已开始对话时先确认；关掉即放弃全部内容
    for (const closer of dialog.querySelectorAll("[data-close-dialog]")) {
        // 关闭判断可能要先弹确认框，等结果出来再关
        closer.addEventListener("click", () => guard.canClose().then(allowed => { if (allowed) dialog.close(); }));
    }
    window.AdminDialogs.bind([dialog], {canClose:guard.canClose, onClose:resetDialog});
    render();
})();
