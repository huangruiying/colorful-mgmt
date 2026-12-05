// 站内确认框（AdminDialogs.confirm，2026-12-03 替代浏览器自带的确认框）回归；静态页面是真实源码，业务接口全部拦截，不写库。
// 用法：在仓库根目录起静态服务 python3 -m http.server 18765 --bind 127.0.0.1 --directory colorful-boot/src/main/resources/static，
// 再用 playwright-cli run-code --filename 执行（或任一能把 page 传进来的 Playwright 运行器）。
async page => {
    const origin = "http://127.0.0.1:18765", errors = [], checks = [], deletes = [], nativeDialogs = [];
    const project = {id:12, name:"确认框测试项目", industry:"测试行业", websiteUrl:"https://example.invalid", createdAt:"2026-10-17T10:00:00"};
    const model = {id:18, channelCode:"test-channel", channelName:"确认框测试模型", providerCode:"test", strategyBeanName:"chatCompletionsApiCommonStrategy",
        protocolType:"OPENAI_CHAT_COMPLETIONS", modelName:"test-model", baseUrl:"https://example.invalid/v1", enabled:true, score:1, maxTokens:1000, keyConfigured:true};
    const templates = [{key:"A", title:"提示词甲", version:1, createdAt:"2026-11-01T10:00:00"}, {key:"B", title:"提示词乙", version:1, createdAt:"2026-11-01T10:00:00"}];
    page.on("pageerror", error => errors.push(error.message));
    // 全站不应再出现浏览器自带的确认框
    page.on("dialog", dialog => { nativeDialogs.push(dialog.message()); dialog.dismiss(); });
    await page.route(origin + "/**", async route => {
        const request = route.request(), path = new URL(request.url()).pathname;
        if (path.startsWith("/admin/")) return route.continue();
        if (request.method() === "DELETE") { deletes.push(path); return route.fulfill({status:204}); }
        let body;
        if (path === "/projects") body = {items:deletes.includes("/projects/12") ? [] : [project], total:1};
        else if (path === "/llm-channels") body = {items:[model], total:1};
        else if (path === "/prompt-templates") body = templates;
        else if (/^\/prompt-templates\/[AB]$/.test(path)) body = {...templates.find(t => path.endsWith(t.key)), content:"原内容 " + path.slice(-1), variables:[]};
        else if (/^\/prompt-templates\/[AB]\/versions$/.test(path)) body = [];
        else body = [];
        return route.fulfill({json:body});
    });
    const confirmBox = page.locator(".confirm-dialog");
    const expect = (condition, message) => { if (!condition) throw new Error(message); };

    // 1. 删除项目：横幅写操作名和问题，删除类默认焦点在「取消」；点「取消」、ESC、点窗口外面都不删，确认框随即移除
    await page.goto(origin + "/admin/projects.html");
    await page.getByRole("cell", {name:project.name, exact:true}).waitFor();
    await page.getByRole("button", {name:"删除", exact:true}).click();
    await confirmBox.getByText("确定删除项目 #12「确认框测试项目」？").waitFor();
    expect(await confirmBox.locator(".dialog-kicker").textContent() === "删除项目", "横幅小字不对");
    expect(await page.evaluate(() => document.activeElement.textContent) === "取消", "删除类确认框的默认焦点应在「取消」");
    expect(await confirmBox.locator(".danger-button").textContent() === "确认删除", "删除按钮不是红色的危险按钮");
    await confirmBox.getByRole("button", {name:"取消", exact:true}).click();
    await confirmBox.waitFor({state:"detached"});
    await page.getByRole("button", {name:"删除", exact:true}).click();
    await confirmBox.waitFor();
    await page.keyboard.press("Escape");
    await confirmBox.waitFor({state:"detached"});
    await page.getByRole("button", {name:"删除", exact:true}).click();
    await confirmBox.waitFor();
    await page.mouse.click(5, 5);
    await confirmBox.waitFor({state:"detached"});
    expect(!deletes.length, "取消后仍发了删除请求：" + deletes);
    checks.push("删除项目：取消、ESC、点外面都不删");
    await page.getByRole("button", {name:"删除", exact:true}).click();
    await confirmBox.getByRole("button", {name:"确认删除", exact:true}).click();
    await page.getByText("项目 #12（确认框测试项目）及其诊断数据已删除", {exact:true}).waitFor();
    expect(deletes.join() === "/projects/12", "确认后删除请求不对：" + deletes);
    checks.push("删除项目：确认后删除");

    // 2. 删除模型渠道
    await page.goto(origin + "/admin/models.html");
    await page.getByRole("cell", {name:model.channelName, exact:true}).waitFor();
    await page.getByRole("button", {name:"删除", exact:true}).click();
    await confirmBox.getByText("确定删除模型渠道「确认框测试模型」？").waitFor();
    const deleted = page.waitForRequest(request => request.method() === "DELETE" && request.url().endsWith("/llm-channels/18"), {timeout:5000});
    await confirmBox.getByRole("button", {name:"确认删除", exact:true}).click();
    await deleted;
    checks.push("删除模型渠道");

    // 3. 提示词有未保存修改时切换：选「取消」下拉框回到原来的提示词，编辑内容保留
    await page.goto(origin + "/admin/prompt-templates.html");
    await page.waitForFunction(() => document.getElementById("prompt-editor")?.value === "原内容 A" || document.querySelector("textarea")?.value === "原内容 A");
    const editor = page.locator("textarea").first();
    await editor.fill("改过的内容");
    await page.locator("select").first().selectOption("B");
    await confirmBox.getByText("编辑框里有未保存的修改，确定切换吗？").waitFor();
    await confirmBox.getByRole("button", {name:"取消", exact:true}).click();
    await confirmBox.waitFor({state:"detached"});
    expect(await page.locator("select").first().inputValue() === "A" && await editor.inputValue() === "改过的内容", "取消切换后没有回到原来的提示词");
    checks.push("提示词切换取消后保留修改");

    expect(!nativeDialogs.length, "出现了浏览器自带的确认框：" + nativeDialogs);
    expect(!errors.length, JSON.stringify(errors));
    await page.unrouteAll({behavior:"wait"});
    return {checks, pageErrors:errors};
}
