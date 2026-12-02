# 前端检查

在仓库根目录执行，使用 Node 自带的测试运行器，无需安装 npm 依赖：

```sh
node --test src/test/js/*.test.cjs
```

- `http.test.cjs`：公共 JSON 请求边界，使用标准 Response 和可控网络替身。
- `browser-login.test.cjs`：登录方式切换、取消、状态及错误处理，使用虚拟 DOM 和接口。
- `async.test.cjs`：请求取代、取消、迟到结果/错误、轮询终态及错误重读，使用可控 Promise/时钟。
- `pagination.test.cjs`：完整选项分页、筛选、失败与取消。
- `dialog.test.cjs`：关闭保护（ESC 由按键接管，连按也能拦下，输入法选字不处理；关闭判断可以等确认结果，等待期间只问一次）、遮罩判断、滚动锁、迟到 close 事件，以及表单弹窗的未保存确认（询问用替身）。站内确认框本身见 `.test/confirm-dialog-check.js`。
- `presentation.test.cjs`：全站统一的时间写法、发布状态、安全网页链接与原有平台草稿入口（经 `UrlUtils`，不留全局函数）。
- `navigation.test.cjs`：11 页菜单路径、唯一高亮、分组展开、面包屑及装饰图标。

以上不是浏览器或真实平台联调，也不包含 Java 测试。修改公共请求时，另外检查其所有调用页面的脚本依赖顺序与资源版本。

四个试点页面的浏览器回归脚本为 `.test/http-pages-check.js`，供 playwright-cli 的 `run-code --filename` 执行。先用本地静态服务器在 127.0.0.1:18765 提供 `src/main/resources/static`，再打开该来源的页面；脚本拦截全部业务接口，验证项目列表与查看信息弹窗、模型列表/启停与新增编辑弹窗、失败恢复和成功后关窗提示，不写业务数据库；项目创建见下一段。

项目「+ 创建项目」打开的对话式创建窗口回归为 `.test/project-smart-create-check.js`，使用相同来源与接口拦截（推荐结果是假数据，不调用模型）：名称官网未填不请求、回车继续且只推荐一次、候选默认全选、确定后回答留在对话里、+自定义与 Esc 只收起输入框、必填未选不能确定、跳过与无推荐提示、汇总后修改、创建失败保留对话、创建请求格式与列表提示、推荐失败自己填写、关窗确认与再次打开为空白。

站内确认框回归为 `.test/confirm-dialog-check.js`：删除项目时取消、ESC、点外面都不删且确认框随即移除，确认后才删；删除类默认焦点在「取消」、确认按钮为红色；删除模型渠道；提示词有未保存修改时切换，取消后回到原提示词；全程不出现浏览器自带的确认框。

诊断页生命周期回归为 `.test/diagnosis-lifecycle-check.js`，使用相同来源与接口拦截；浏览器内控制读轮询时钟和响应顺序，覆盖候选任务超过 100 条、旧回答、关闭清理、暂时错误恢复、终态停止、创建关闭保护和恢复事件。pagehide/pageshow 是模拟事件，不等同于真实浏览器缓存导航测试。Markdown 的原有页面检查仍见 `.test/markdown-view-check.js`。

第三批四页检查为 `.test/shared-pages-check.js`：方案编辑保存、内容优化原文、发布删除 204、实际登录页取消 204。全部接口替身，删除确认只在该测试页自动确认，不访问真实平台；登录方式与取消细节另由 Node 测试覆盖。

第四批导航检查为 `.test/navigation-layout-check.js`：11 页×1440/390px视口、键盘展开及链接跳转、资源错误和JS异常。`.test/layout-snapshot.js` 用相同空接口夹具采集选定计算样式，第四批前后结果记录在 `.test/layout4-comparison.json`；它是本地浏览器基线，不是跨系统的像素级断言。截图在 `output/playwright/layout4-*`。
