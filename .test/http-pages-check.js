// 通过 playwright-cli run-code --filename 执行；静态页面是真实源码，业务接口全部拦截。
async page => {
    const origin = "http://127.0.0.1:18765";
    const errors = [], checks = [];
    const project = {id:12, name:"请求组件测试项目", industry:"测试行业", websiteUrl:"https://example.invalid", createdAt:"2026-10-17T10:00:00"};
    const model = {id:18, channelCode:"test-channel", channelName:"请求组件测试模型", providerCode:"test",
        strategyBeanName:"chatCompletionsApiCommonStrategy", protocolType:"OPENAI_CHAT_COMPLETIONS", modelName:"test-model",
        baseUrl:"https://example.invalid/v1", enabled:true, score:1, maxTokens:1000, temperature:null, keyConfigured:true};
    let modelSaves = 0, enabled = true;
    page.on("pageerror", error => errors.push(error.message));
    await page.route(origin + "/**", async route => {
        const request = route.request(), url = new URL(request.url()), path = url.pathname;
        if (path.startsWith("/admin/")) return route.continue();
        if (path === "/favicon.ico") return route.fulfill({status:204});
        if (path === "/llm-channels/18" && request.method() === "PUT") {
            modelSaves++;
            const body = request.postDataJSON();
            if (body.apiKey !== "" || body.channelCode !== model.channelCode || body.temperature !== null) throw new Error("模型编辑提交契约改变");
            return modelSaves === 1 ? route.fulfill({status:409, json:{detail:"测试：模型保存失败"}})
                : route.fulfill({json:model});
        }
        if (path === "/llm-channels/18/enabled") {
            enabled = request.postDataJSON().enabled;
            return route.fulfill({json:{...model, enabled}});
        }
        let body;
        if (path === "/projects") body = {items:[project], total:1};
        else if (path === "/llm-channels/strategies") body = [{beanName:model.strategyBeanName, protocolType:model.protocolType}];
        else if (path === "/llm-channels/18") body = model;
        else if (path === "/llm-channels") body = {items:[{...model, enabled}], total:1};
        // 全局人工接管每 3 秒查询一次待接管列表（shared/browser-takeover.js），没有待接管时为空
        else if (path === "/browser-takeovers") body = [];
        else throw new Error("未定义的测试接口：" + path);
        return route.fulfill({json:body});
    });
    await page.goto(origin + "/admin/projects.html");
    await page.getByRole("cell", {name:project.name, exact:true}).waitFor();
    checks.push("项目列表加载");
    // 查看信息是只读弹窗：标题是项目名称，ESC 直接关、不用确认
    await page.getByRole("button", {name:"查看信息", exact:true}).click();
    const detailDialog = page.locator("#project-detail-dialog");
    await detailDialog.waitFor();
    if (await page.locator("#detail-name").textContent() !== project.name) throw new Error("查看信息标题不是项目名称");
    await detailDialog.getByText("测试行业", {exact:true}).waitFor();
    await page.keyboard.press("Escape");
    await detailDialog.waitFor({state:"hidden"});
    checks.push("查看信息弹窗");
    await page.goto(origin + "/admin/models.html");
    await page.getByRole("cell", {name:model.channelName, exact:true}).waitFor();
    await page.getByRole("button", {name:"停用", exact:true}).click();
    await page.getByRole("button", {name:"启用", exact:true}).waitFor();
    checks.push("模型列表及启停请求");
    // 编辑模型同样是列表页上的弹窗：带出已保存内容，空密钥保留原值
    await page.getByRole("button", {name:"编辑", exact:true}).click();
    const modelDialog = page.locator("#model-dialog");
    await page.getByText("已保存密钥，留空保留；填写新密钥可替换。", {exact:true}).waitFor();
    if (await page.locator("#model-dialog-title").textContent() !== "编辑模型配置" || !await page.locator("#channelCode").evaluate(input => input.readOnly)) throw new Error("编辑窗口标题或渠道编码只读不正确");
    await page.locator("#save-model").click();
    await page.getByText("测试：模型保存失败", {exact:true}).waitFor();
    if (await page.locator("#save-model").isDisabled() || !await modelDialog.isVisible()) throw new Error("模型保存失败未恢复按钮或关了窗口");
    checks.push("模型失败原因、按钮恢复及空密钥保留");
    await page.locator("#save-model").click();
    await modelDialog.waitFor({state:"hidden"});
    await page.getByText("模型配置已保存，渠道 ID：18", {exact:true}).waitFor();
    checks.push("模型编辑成功关窗并提示");
    // 再点新增：上一轮编辑的内容不能带进来
    await page.getByRole("button", {name:"+ 新增模型", exact:true}).click();
    await page.locator("#save-model:not([disabled])").waitFor();
    if (await page.locator("#model-dialog-title").textContent() !== "新增模型" || await page.locator("#channelCode").inputValue() !== ""
        || await page.locator("#channelCode").evaluate(input => input.readOnly)) throw new Error("新增窗口带入了编辑内容");
    await page.keyboard.press("Escape");
    await modelDialog.waitFor({state:"hidden"});
    checks.push("模型新增窗口为空白");
    // 项目的创建在 project-smart-create-check.js 里检查（2026-12-03 起只有对话式创建窗口）
    if (modelSaves !== 2 || errors.length) throw new Error(JSON.stringify({modelSaves, errors}));
    await page.unrouteAll({behavior:"wait"});
    return {checks, pageErrors:errors};
}
