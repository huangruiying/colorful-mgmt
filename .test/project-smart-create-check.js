// 项目列表页「+ 创建项目」打开的对话式创建窗口回归；静态页面是真实源码，业务接口全部拦截（推荐结果是假数据，不调用模型、不写库）。
// 用法：在仓库根目录起静态服务 python3 -m http.server 18765 --bind 127.0.0.1 --directory colorful-boot/src/main/resources/static，
// 再用 playwright-cli run-code --filename 执行（或任一能把 page 传进来的 Playwright 运行器）。
async page => {
    const origin = "http://127.0.0.1:18765", errors = [], checks = [], suggestBodies = [], createBodies = [];
    const suggestion = {industry:["移动照明", "LED 手电筒"], coreFeatures:["高亮远射", "磁吸充电"], targetAudience:["户外爱好者", "骑行用户"],
        aliases:["傲雷"], competitors:["Fenix", "Nitecore"], targetMarket:["中国", "北美"], targetLanguage:["中文", "英语"],
        sellingPoints:["续航长"], pricing:[], keywords:["户外手电推荐"]};
    let suggestMode = "ok";
    page.on("pageerror", error => errors.push(error.message));
    await page.route(origin + "/**", async route => {
        const request = route.request(), path = new URL(request.url()).pathname;
        if (path.startsWith("/admin/")) return route.continue();
        if (path === "/projects/profile-suggestions") {
            suggestBodies.push(request.postDataJSON());
            return suggestMode === "fail" ? route.fulfill({status:502, json:{detail:"模型响应超时，请稍后重试或检查服务的统一 HTTP 超时配置"}})
                : route.fulfill({json:suggestion});
        }
        if (path === "/projects" && request.method() === "POST") {
            createBodies.push(request.postDataJSON());
            return createBodies.length === 1 ? route.fulfill({status:400, json:{detail:"测试：项目保存失败"}})
                : route.fulfill({status:201, json:{id:21, name:"Olight"}});
        }
        if (path === "/projects") return route.fulfill({json:{items:[], total:0}});
        if (path === "/browser-takeovers") return route.fulfill({json:[]});
        throw new Error("未定义的测试接口：" + path);
    });
    const dialog = page.locator("#smart-project-dialog");
    const card = dialog.locator(".chat-card[data-active]");
    const chips = async () => card.locator(".choice-chip").evaluateAll(nodes => nodes.map(node => (node.getAttribute("aria-pressed") === "true" ? "✓" : "○") + node.textContent));
    const confirm = async () => card.getByRole("button", {name:"确定", exact:true}).click();
    const lastAnswer = async () => (await dialog.locator(".chat-answer .from-user").last().textContent());
    const expect = (condition, message) => { if (!condition) throw new Error(message); };

    await page.goto(origin + "/admin/projects.html");
    await page.getByRole("button", {name:"+ 创建项目", exact:true}).click();
    await dialog.waitFor();
    // 1. 名称官网没填时「继续」不请求
    await card.getByRole("button", {name:"继续", exact:true}).click();
    expect(!suggestBodies.length, "名称为空也发了推荐请求");
    checks.push("名称官网未填不请求");
    // 2. 在官网框里按回车等于「继续」：只调用一次推荐，第一个问题的候选默认全选
    await dialog.locator("input[name=name]").fill(" Olight ");
    await dialog.locator("input[name=websiteUrl]").fill("https://olight.example");
    await dialog.locator("input[name=websiteUrl]").press("Enter");
    await dialog.getByText("Olight 属于什么行业或品类？").waitFor();
    expect(JSON.stringify(suggestBodies) === JSON.stringify([{name:"Olight", websiteUrl:"https://olight.example"}]), "推荐请求不对：" + JSON.stringify(suggestBodies));
    expect(JSON.stringify(await chips()) === JSON.stringify(["✓移动照明", "✓LED 手电筒"]), "候选未默认全选：" + await chips());
    expect(await page.locator("#smart-progress").textContent() === "已回答 0 / 10", "进度不对");
    expect(await page.locator("#create-smart-project").isDisabled(), "没问完就能创建");
    checks.push("回车继续、一次推荐、默认全选");
    // 3. 取消一个再确定：回答作为一条消息留在对话里，接着问下一个
    await card.getByRole("button", {name:"LED 手电筒", exact:true}).click();
    await confirm();
    await dialog.getByText("它有哪些核心功能？").waitFor();
    expect(await lastAnswer() === "移动照明", "第一条回答不对：" + await lastAnswer());
    checks.push("确定后回答留在对话里并问下一个");
    // 4. +自定义：回车添加并选中，输入框里按 Esc 只收起输入框，不关窗口
    await card.getByRole("button", {name:"+ 自定义"}).click();
    await card.locator(".choice-input").fill("IPX8 防水");
    await page.keyboard.press("Enter");
    await page.keyboard.press("Escape");
    expect(await dialog.evaluate(node => node.open), "自定义输入框里按 Esc 关掉了窗口");
    expect(JSON.stringify(await chips()) === JSON.stringify(["✓高亮远射", "✓磁吸充电", "✓IPX8 防水"]), "自定义不对：" + await chips());
    await confirm();
    expect(await lastAnswer() === "高亮远射\n磁吸充电\nIPX8 防水", "功能回答应每条一行：" + JSON.stringify(await lastAnswer()));
    checks.push("自定义添加、Esc 只收起输入框");
    // 5. 必填一项没选时提示，不往下走（确定后先显示「正在输入」，要等下一题出来再点候选）
    await dialog.getByText("主要面向哪些用户？").waitFor();
    for (const node of await card.locator(".choice-chip").all()) await node.click();
    await confirm();
    await card.getByText("至少选择或添加一项").waitFor();
    await card.getByRole("button", {name:"户外爱好者", exact:true}).click();
    await confirm();
    checks.push("必填未选不能确定");
    // 6. 可选的问题能跳过；没有推荐时提示自己填写，直接确定也算跳过
    await dialog.getByText("它还有哪些别名、简称或英文名？").waitFor();
    await card.getByRole("button", {name:"跳过", exact:true}).click();
    expect(await lastAnswer() === "跳过", "跳过的回答不对");
    // 剩下 6 个：竞品、市场、语言、卖点、价格（假数据里没有推荐）、关键词
    for (let index = 0; index < 6; index++) {
        if (index === 4) await card.locator("xpath=preceding-sibling::div[1]").getByText("模型没有给出推荐", {exact:false}).waitFor();
        await confirm();
    }
    await dialog.getByText("资料都齐了", {exact:false}).waitFor();
    expect(!await page.locator("#create-smart-project").isDisabled(), "问完了仍不能创建");
    checks.push("跳过、无推荐提示、问完出汇总");
    // 7. 汇总后修改前面的回答：在原位置重新展开，确定后回到汇总
    await dialog.locator(".chat-answer").first().getByRole("button", {name:"修改", exact:true}).click();
    expect(await page.locator("#create-smart-project").isDisabled(), "修改中仍能创建");
    await card.getByRole("button", {name:"LED 手电筒", exact:true}).click();
    await confirm();
    await dialog.getByText("资料都齐了", {exact:false}).waitFor();
    checks.push("修改回答后回到汇总");
    // 8. 创建：第一次失败时提示原因、对话保留、按钮恢复；再点成功后关窗、列表提示新项目 ID
    await page.locator("#create-smart-project").click();
    await dialog.getByText("测试：项目保存失败", {exact:true}).waitFor();
    expect(await dialog.evaluate(node => node.open) && !await page.locator("#create-smart-project").isDisabled(), "创建失败后关了窗口或按钮没恢复");
    await page.locator("#create-smart-project").click();
    await dialog.waitFor({state:"hidden"});
    await page.getByText("项目创建成功，项目 ID：21", {exact:true}).waitFor();
    const expected = {name:"Olight", websiteUrl:"https://olight.example", industry:"移动照明、LED 手电筒", coreFeatures:"高亮远射\n磁吸充电\nIPX8 防水",
        targetAudience:"户外爱好者", aliases:[], competitors:["Fenix", "Nitecore"], targetMarket:"中国、北美", targetLanguage:"中文、英语",
        sellingPoints:"续航长", pricing:"", keywords:["户外手电推荐"]};
    expect(JSON.stringify(createBodies[1]) === JSON.stringify(expected), "创建请求不对：" + JSON.stringify(createBodies[1]));
    checks.push("创建失败保留对话、成功后列表提示");
    // 9. 推荐失败：可以重试或自己填写；有内容时关窗先确认，确认后再打开是空白
    suggestMode = "fail";
    await page.getByRole("button", {name:"+ 创建项目", exact:true}).click();
    expect(await dialog.locator("input[name=name]").inputValue() === "", "再次打开带着上次的内容");
    await dialog.locator("input[name=name]").fill("小品牌");
    await dialog.locator("input[name=websiteUrl]").fill("https://small.example");
    await card.getByRole("button", {name:"继续", exact:true}).click();
    await dialog.getByText("推荐失败：模型响应超时，请稍后重试或检查服务的统一 HTTP 超时配置").waitFor();
    await card.getByRole("button", {name:"不用推荐，自己填写", exact:true}).click();
    await dialog.getByText("小品牌 属于什么行业或品类？").waitFor();
    expect((await chips()).length === 0, "自己填写时不应有候选");
    // 关窗前的确认是站内确认框（2026-12-03 替代浏览器自带的确认框）：选「继续填写」窗口保留，选「放弃」才关
    const confirmBox = page.locator(".confirm-dialog");
    await dialog.getByRole("button", {name:"取消", exact:true}).click();
    await confirmBox.getByText("放弃填写的内容？").waitFor();
    await confirmBox.getByRole("button", {name:"继续填写", exact:true}).click();
    await confirmBox.waitFor({state:"detached"});
    expect(await dialog.evaluate(node => node.open), "有内容时关窗没有确认");
    await dialog.getByRole("button", {name:"取消", exact:true}).click();
    await confirmBox.getByRole("button", {name:"放弃", exact:true}).click();
    await dialog.waitFor({state:"hidden"});
    checks.push("推荐失败自己填写、关窗确认");
    expect(!errors.length, JSON.stringify(errors));
    await page.unrouteAll({behavior:"wait"});
    return {checks, pageErrors:errors};
}
