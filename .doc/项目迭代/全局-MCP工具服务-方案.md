# 【全局】开放后台功能给 Agent 调用（MCP 服务）- 方案

> 状态：方案，未开发（2026-12-03）。开发前需确认文末「待确认」各项。

## 一句话

在现有服务里加一个 MCP 入口 `/mcp`。agent 只需配置**一个地址和一个令牌**，连上后就能看到本系统提供的**一组工具**（建项目、制题、发起诊断、读报告……），按用户的话自己选工具调用。

## agent 侧怎么接

- 一个 MCP 服务 = 一个地址 + 一个鉴权请求头。agent 连上后先调 `tools/list`，拿到全部工具的名称、说明和入参格式，之后按需调用 `tools/call`。
- 服务端新增工具或改说明，agent 重新连接即可看到，**配置不用改**。
- 配置示例（不同 agent 的字段名略有差异，结构相同）：

```json
{
  "mcpServers": {
    "colorful-mgmt": {
      "type": "http",
      "url": "https://<服务器地址>/mcp",
      "headers": { "Authorization": "Bearer <令牌>" }
    }
  }
}
```

## 整体结构

工具和 Controller 处在同一层，都只调用 application 层的 Business，不另写业务规则。

```mermaid
flowchart LR
    subgraph clients["调用方"]
        agent["Agent<br/>（配置地址 + 令牌）"]
        browser["管理后台页面"]
    end
    subgraph entry["入口与鉴权"]
        tokenChain["/mcp 过滤链<br/>只认 Bearer 令牌，无会话"]
        adminChain["后台过滤链（不变）<br/>表单登录 + 会话 + CSRF"]
    end
    subgraph presentation["presentation"]
        mcpTools["mcp/*Tools<br/>入参解析、调 Business、转结果"]
        controllers["controller/*"]
    end
    business["application/*Business"]
    domain["domain/service → infrastructure"]

    agent --> tokenChain --> mcpTools --> business
    browser --> adminChain --> controllers --> business
    business --> domain
```

## 典型调用：诊断全流程

诊断任务、诊断报告都由后台 Worker 执行，工具**立即返回 ID，不等执行完**；agent 再用查询工具看进度。

```mermaid
sequenceDiagram
    participant A as Agent
    participant M as /mcp 工具
    participant B as Business
    participant W as 后台 Worker

    A->>M: start_diagnosis_task(planId, requestId)
    M->>B: createTask
    B-->>M: 任务（待执行）
    M-->>A: taskId，状态=待执行
    W->>W: 领取并逐题调用各模型
    loop 直到成功或失败
        A->>M: get_diagnosis_task(taskId)
        M-->>A: 状态与进度
    end
    A->>M: create_diagnosis_report(taskId, 报告语言)
    M-->>A: reportId
    loop 直到完成或暂停
        A->>M: get_diagnosis_report(reportId)
        M-->>A: 状态、阶段、进度、结论摘要
    end
```

## 对现有流程的影响

**没有影响，执行流程不改。** 诊断任务、诊断报告、平台预发布现在就是"提交后立即返回，后台 Worker 执行，页面轮询状态"。工具调用的就是页面在用的这批 Business 方法：

| 流程 | 提交（立即返回） | 后台执行 | 工具查进度 |
|---|---|---|---|
| 诊断任务 | `DiagnosisTaskBusiness.createTask` | `DiagnosisTaskWorker` | `getTask` |
| 诊断报告 | `DiagnosisReportBusiness.createReport` | `DiagnosisReportWorker` | `getReport` |
| 平台预发布 | `ContentPublishBusiness.prePublish`（只建"初始化"记录，不调平台） | `ContentPrePublishWorker`（每秒扫描，平台之间串行） | `listContentPublishRecords` |

- agent 发起的任务、报告和草稿记录与页面发起的完全一样，后台页面照常能看到、能操作。
- 预发布仍然需要人：平台要先由人在后台登录；遇到需要人工验证的页面会弹出接管窗口，默认等待 600 秒（`colorful.geo.browser-takeover.timeout-seconds`），没人处理就按现有规则记为失败或待核对。所以 agent 发起预发布时，后台最好有人在。

## 接入方式

### 为什么要有 `/mcp` 入口

agent 不会直接调用现有的 REST 接口，它只用 MCP 协议通信：所有调用都发到同一个地址，消息内容是"列出工具""调用某个工具并带上参数"。所以必须有一个入口，把协议消息翻译成方法调用。"加注解"的方案同样有这个入口，只是由框架自动生成。

```json
{"jsonrpc": "2.0", "id": 1, "method": "tools/call",
 "params": {"name": "get_diagnosis_task", "arguments": {"taskId": 12}}}
```

### 可选方案

| 方案 | 写法 | 优点 | 代价 | 结论 |
|---|---|---|---|---|
| A. Spring AI 注解 | 方法上加 `@McpTool`；框架自动注册工具、生成入参格式、挂出 `/mcp` | 最接近"加注解"，每个工具几行代码 | Spring AI 1.1 要求 Boot 3.4/3.5，2.0 要求 Boot 4；本项目是 3.2.0，要先升级 Boot。这是全项目级别的改动，需要单独回归 | 计划升级 Boot 时再选 |
| B. 官方 MCP Java SDK，手动注册 | 每个工具写名称、说明、入参格式和处理函数，用 Servlet 挂到 `/mcp` | 不升级 Boot，不动现有依赖 | 每个工具多写十来行；写一个小工具方法可以减少重复 | **已选定（2026-12-03 用户确认）** |
| C. 把现有接口自动转成工具 | 生成 OpenAPI 描述，用通用网关把每个接口转成一个工具 | 不用写工具代码 | 项目没有 OpenAPI 描述；57 个接口变成 57 个工具，太细，说明也不适合 agent；删除接口会被一起暴露；还要解决表单登录和 CSRF | 不推荐 |
| D. 另起独立服务 | 另写 Node 或 Python 服务，经 HTTP 调用现有接口 | 主项目不改 | 多一个服务要部署；要模拟后台表单登录 | 不推荐 |

A 的实际代价（2026-12-03 核对）：MCP 这部分确实更小，可以省掉 `McpServerConfig` 和 `McpToolSupport`，工具类也更短；但令牌鉴权、错误转换、日志仍要自己写，因为 Spring AI 默认的 `/mcp` 不带鉴权。前提的 Boot 升级代价更大：Spring AI 1.1 对应的 Boot 3.5 已于 2026-06-30 停止开源支持，实际只能走 Spring AI 2.0 + Boot 4，同时跨越 Spring Framework 7、Spring Security 7、Jackson 3。本项目有 10 个主代码文件、7 个测试文件直接用 Jackson；`AdminSecurityConfig` 和 MyBatis-Plus 也要重新核对；需要全量回归。结论：MCP 先用 B 做，与 Boot 升级脱钩；以后单独升级到 Boot 4 时，工具的说明、入参和 Business 调用都能复用，只换注册方式。

无论选 A 还是 B，工具都放在单独的类里，不直接给 Controller 方法加注解。原因有两个：Controller 方法带着 `HttpServletResponse`、分页参数这类 HTTP 细节；工具说明是写给 agent 看的，与接口注释的读者不同。工具类很薄，每个方法只调用一次 Business。

```java
// 示意，非最终代码
// A：Spring AI 注解
@McpTool(name = "get_diagnosis_task", description = "查询诊断任务的状态和进度")
public DiagnosisTaskResponse getTask(@McpToolParam(description = "诊断任务 ID") long taskId) {
    return diagnosisTaskBusiness.getTask(taskId);
}

// B：官方 SDK + 自写的小工具方法 tool()/schema()
tools.add(tool("get_diagnosis_task", "查询诊断任务的状态和进度",
        schema().requiredLong("taskId", "诊断任务 ID"),
        args -> diagnosisTaskBusiness.getTask(args.getLong("taskId"))));
```

B 方案用 `mcp-core` + `mcp-json-jackson2`：SDK 只要求 Java 17，不依赖 Web 框架；默认的 `mcp` 包带的是 Jackson 3，而 Boot 3.2 用的是 Jackson 2。

SDK 有两种服务端：传统版支持 2025-11-25 及更早的协议，可选无会话模式；新版只认 2026-07-28 协议，完全无状态。各 agent 对 2026-07-28 的支持程度不一，**开发第一步在你实际要接的 agent 上实测，再定用哪种**。

## 鉴权与安全

- `/mcp` 单独一条过滤链，排在后台链前面；只认请求头 `Authorization: Bearer <令牌>`，不建会话、不认后台 Cookie。后台原有的登录、会话和 CSRF **不改**。
- 令牌存在令牌表里，可建多个，各自命名、各自吊销；永不过期，只能手动吊销（2026-12-03 用户确认）。表里只存哈希，明文只在创建时显示一次；日志只记令牌名称，不记令牌本身（设计见「令牌表」）。
- 数据不分用户（2026-12-03 用户确认按"只有一个管理员、共用一份数据"做）：所有令牌都归唯一的管理员，操作同一份数据。身份只从令牌取，工具参数不接收用户 ID；以后做多账号时，给令牌表加账号字段即可。
- 这条链不做 CSRF 校验（2026-12-03 用户同意）：CSRF 防的是浏览器自动带 Cookie 的跨站请求，这里不用 Cookie，令牌必须显式放进请求头，跨站页面带不上。
- 按来源（Origin 请求头）校验，防网页借浏览器调用和 DNS 重绑定（2026-12-03 用户确认改为通用规则）：网页来源（http/https）和 `null` 返回 403；没带 Origin 的（命令行、桌面端）、浏览器扩展和应用自己协议的来源放行，各种客户端不用单独配置。最初的做法是拒绝所有带 Origin 的请求，实测 Chrome 扩展形式的客户端带 `chrome-extension://扩展ID`，因此收到 403。不校验 Host。
- 只有一种令牌（2026-12-03 用户确认，取代先前"只读 / 可读写"两种的想法）：凡是对外开放的工具都能调用；删除类和密钥类操作不在清单内，任何令牌都调不到。
- 每次调用记录工具名、关键参数摘要、耗时和结果。

## 首批工具

| 模块 | 工具 | 做什么 | 调用 | 读/写 |
|---|---|---|---|---|
| 项目档案 | `list_projects` | 按名称搜项目 | `ProjectBusiness.listProjects` | 读 |
| | `suggest_project_profile` | 给名称和官网，模型推荐行业、竞品、关键词等 | `ProjectBusiness.suggestProjectProfile` | 读（调模型） |
| | `create_project` | 新建项目档案 | `ProjectBusiness.createProject` | 写 |
| | ~~`export_project`~~ | 不做（2026-12-03）：导出带项目下全部诊断结果和报告，动辄几 MB，是环境迁移用的，不适合交给 agent | — | — |
| 诊断方案 | `list_diagnosis_plans` / `get_diagnosis_plan` | 查方案及其问题、渠道 | `DiagnosisPlanBusiness.listPlans` / `getPlan` | 读 |
| | `generate_diagnosis_questions` | 按项目和地域生成候选问题（不保存） | `DiagnosisPlanBusiness.generateQuestions` | 读（调模型） |
| | `localize_diagnosis_questions` | 把问题按地域、语言改写 | `DiagnosisPlanBusiness.localizeQuestions` | 读（调模型） |
| | `save_diagnosis_plan` | 新建或修改方案 | `DiagnosisPlanBusiness.savePlan` | 写 |
| 诊断任务 | `start_diagnosis_task` | 按方案发起一轮诊断，立即返回任务 ID | `DiagnosisTaskBusiness.createTask` | 写（后台执行） |
| | `get_diagnosis_task` | 任务状态和进度 | `DiagnosisTaskBusiness.getTask` | 读 |
| | `list_diagnosis_task_results` | 单条诊断结果，可按状态、渠道筛选 | `DiagnosisTaskBusiness.listTaskResults` | 读 |
| | `restart_diagnosis_task` | 失败的结果改回待执行重跑，成功的保留 | `DiagnosisTaskBusiness.restartTask` | 写（后台执行） |
| 诊断报告 | `create_diagnosis_report` | 为任务生成报告，立即返回报告 ID | `DiagnosisReportBusiness.createReport` | 写（后台执行） |
| | `get_diagnosis_report` | 状态、阶段、进度和结论摘要 | `DiagnosisReportBusiness.getReport` | 读 |
| | `continue_diagnosis_report` | 暂停或已完成的报告三选一：重判失败回答 / 重新生成内容 / 忽略失败继续 | `rejudgeReport` / `regenerateReportContent` / `skipReportFailures` | 写（后台执行） |
| 内容 | `optimize_content` | 按策略优化一篇文章并保存 | `ContentOptimizationBusiness.optimizeAndSave` | 写（调模型） |
| | `get_optimized_content` | 查优化结果 | `ContentOptimizationBusiness.getContentOptimizationRecord` | 读 |
| | `list_publish_platforms` / `list_publish_records` | 可发布平台、发布记录与状态 | `ContentPublishBusiness` | 读 |
| 平台登录 | `list_platform_login_statuses` | 各平台已保存的登录状态，只读数据库、不访问平台网站；未登录时提醒用户去后台登录 | 现由 Controller 直接调 `PlatformBrowserLoginService.listPlatforms`，工具经新增的 application 层查询方法调用 | 读 |

**第 2 步已完成（2026-12-03）**：上表全部只读工具已上线，共 16 个，含 `list_projects`；写工具留给第 3 步。相对上表的调整：

- 为了让 agent 拿得到记录 ID，新增 3 个列表工具：`list_diagnosis_tasks`、`list_diagnosis_reports`、`list_optimized_contents`。
- 控制返回篇幅（本机数据：报告 `summary` 最大约 20 万字、任务快照最大约 6 万字、每条发布记录带正文全文）：
  - `get_diagnosis_report` 按部分读取，不指定时只给 `dashboard`、`sample`、`models`、`advice`、`issues`；地域报告 `region` 约 11 万字，要时才读。
  - `get_diagnosis_task` 默认不带冻结的方案快照，`includeSnapshot=true` 时才带。
  - `list_publish_records` 不带发布正文，正文用 `get_optimized_content` 看。
- 单条诊断结果详情（带回答正文和原始响应）不做：原始响应体积大、对 agent 没用；回答的分析结论看报告。
- 三个会调用大模型的工具（`suggest_project_profile`、`generate_diagnosis_questions`、`localize_diagnosis_questions`）在说明里写明有费用、耗时长；模型调用失败按连接、超时、格式归成固定提示。
- 登录状态查询新增 `PlatformBrowserLoginBusiness.listPlatformLoginStatuses()`，原 Controller 不动。

**第 3 步已完成（2026-12-03）**：上表 7 个写工具已上线，连同只读工具共 23 个。本步没有页面改动。补充说明：

- 每个工具带 MCP 标注：只读工具 `readOnlyHint=true`；写工具 `readOnlyHint=false`，其中会覆盖或清除已有数据的 `save_diagnosis_plan`（整份覆盖）、`restart_diagnosis_task`（清空失败记录）、`continue_diagnosis_report`（重新生成会替换内容）另标 `destructiveHint=true`。agent 客户端据此在调用写工具前请用户确认。
- 写工具返回任务时去掉方案快照，返回报告时去掉内容，内容用 `get_diagnosis_report` 读取。
- 会产生模型费用的写工具（发起诊断、重跑、生成报告、继续处理报告、优化文章）在说明里写明调用次数或费用，要求先和用户确认。
- `continue_diagnosis_report` 用 `action` 参数三选一，对应报告页的三个按钮：`REJUDGE_FAILED`、`REGENERATE_CONTENT`、`SKIP_FAILURES`。
- `optimize_content` 的可选策略不含只用于论文对照的“关键词堆砌”；内容优化被拒（`ContentOptimizationException`）时把业务写的原因交给 agent。
- 已知缺口：`save_diagnosis_plan` 需要测试渠道 ID，但列出模型渠道的工具在第二批，目前只能从已有方案的 `channelIds` 取得。

## 第二批（单独确认后再开）

| 工具 | 说明 |
|---|---|
| `create_platform_drafts` | 调 `ContentPublishBusiness.prePublish`，在外部平台建草稿，平台上可见。工具说明里要求 agent 先让用户确认稿件和平台 |
| `import_project` | 整份数据写入，体积大、写入多 |
| 提示词模板、模型渠道（只读） | 渠道响应只有 `keyConfigured`，不含密钥 |
| 待处理的人工接管（只读） | 只用来提醒人去后台处理。现在由 Controller 直接调基础设施，开放前先补 Business |

## 不开放

| 功能 | 原因 |
|---|---|
| 删除项目、发布记录、模型渠道 | 不可恢复，agent 误调代价大 |
| 模型渠道新增、修改、启停；提示词新增版本 | 涉及密钥，或影响之后所有模型调用 |
| 平台登录操作（短信、密码、扫码、主动检测） | 用户确认（2026-12-03）：平台由人在后台登录，agent 不参与；只开放只读的登录状态查询 |
| 浏览器人工接管的点击、输入 | 已确认决策：接管只用于必须由人在平台页面上操作的情况，不代替用户完成验证 |
| 报告导出网页 | 导出网页由前端 `diagnosis-report-export.js` 拼装，后端没有；agent 读报告数据即可 |
| `TestController` | 测试接口 |

## 关键设计点

1. **长任务不阻塞**：发起类工具立即返回 ID，工具说明里写明"再用查询工具看进度"。
2. **重复调用不重复发起**：`start_diagnosis_task` 沿用已有的 `requestId`。同一次发起重试时带同一个 `requestId`，不会建两个任务。
3. **控制返回体积**：列表默认每页条数小；报告的 `summary` 可能很大，`get_diagnosis_report` 默认只返回状态、进度和结论摘要。返回哪些字段，开发时按实际数据大小再定。
4. **错误让 agent 能看懂，且不泄露内部信息**：参数错误、不存在等业务异常转成工具错误结果（中文原因），agent 能据此改入参重试；其他异常只回"服务内部错误"并记日志。SDK 默认会把异常原文返回给 agent（已实测），所以必须在工具层兜住。
5. **说明决定选得准不准**：每个工具写清用途、入参含义和枚举取值（报告语言、状态等），这是 agent 能否正确选工具的关键。

## 实现要点（B 方案）

### 组成

第 1 步已按下表实现（2026-12-03）。MCP 入口相关的类放在 `presentation/mcp/`，不放 infrastructure：令牌校验要调用 application 层，按分层方向只能由 presentation 调用。

| 类 | 位置 | 职责 |
|---|---|---|
| `McpServerConfig` | `presentation/mcp/` | 创建无会话传输 `HttpServletStatelessServerTransport` 和 MCP 服务，收集全部工具，把传输作为 Servlet 注册到 `/mcp`；挂上来源校验 `McpOriginValidator`（网页和 `null` 来源 403，其余放行） |
| `McpSecurityConfig`、`McpTokenAuthenticationFilter` | `presentation/mcp/` | `/mcp` 专用过滤链，校验 Bearer 令牌；过滤器不注册成 Bean，免得挂到所有请求上 |
| `McpToolProvider`、`McpToolSupport`、`McpToolSchema`、`McpToolArguments` | `presentation/mcp/` | 工具清单接口；工具共用的创建、参数读取、结果转 JSON、异常转换和日志；入参格式构造 |
| `ProjectMcpTools`（以后加 `DiagnosisMcpTools`、`ContentMcpTools` 等） | `presentation/mcp/` | 各模块的工具；处理函数只调用一次 Business |
| `MgmtMcpAccessTokenController` | `presentation/controller/` | 管理页的令牌接口 |
| `McpAccessTokenBusiness` 及接口模型 | `application/mcp/` | 令牌用例：新建、列表、吊销、校验 |
| `McpAccessTokenService`、`McpAccessToken`、`CreatedMcpAccessToken` | `domain/service/mcp/`、`domain/model/` | 生成令牌、算哈希、判断有效、吊销规则 |
| `GeoMcpAccessTokenRepository`、`GeoMcpAccessTokenDao`、`GeoMcpAccessTokenEntity` | `infrastructure/repository/`、`infrastructure/repository/model/` | 持久化能力，封装查询条件和条件更新；领域服务不直接调用 DAO |
| 管理页「MCP 令牌」 | `static/admin/mcp-access-tokens.*`，导航「基础配置」下 | 新建、查看、吊销令牌 |

- 选无会话传输的原因：服务端不在内存里保存会话，服务重启后 agent 不用重新握手；这里只需要"agent 问、服务答"，不需要服务端主动推送。它支持 2024-11-05 到 2025-11-25 的协议。如果目标 agent 只支持 2026-07-28，就改用同一个包里的新版服务端，API 不同，但工具类基本不用改。
- 协议消息的 JSON 转换器用一个新建的 `ObjectMapper` 交给 SDK 的 `JacksonMcpJsonMapper`，**不要把它注册成 Spring Bean**，否则会顶掉 Spring 默认的 JSON 配置，影响所有现有接口。
- 工具返回内容用 Spring 现有的 `ObjectMapper` 序列化，保证和页面接口返回的 JSON 一致。

### 一次调用经过哪些地方

```mermaid
sequenceDiagram
    participant A as Agent
    participant S as /mcp 过滤链
    participant T as 传输 Servlet
    participant H as 工具（McpToolSupport 包装）
    participant B as Business

    A->>S: POST /mcp（Authorization: Bearer 令牌）
    alt 令牌缺失或错误
        S-->>A: 401
    end
    S->>T: 放行
    T->>T: 校验 Origin/Host，按消息分发
    T->>H: tools/call get_diagnosis_task {taskId}
    H->>B: getTask(taskId)
    B-->>H: DiagnosisTaskResponse
    H-->>T: 调用结果（JSON 文本）
    T-->>A: 返回
    Note over H: 业务异常转成错误结果（中文原因）；其他异常记日志，只回"服务内部错误"
```

新增一个模块的工具：写一个实现 `McpToolProvider` 的类，照 `ProjectMcpTools` 用 `McpToolSupport.tool(...)` 创建工具，`McpServerConfig` 启动时自动收集，不用改别处。

### 令牌表

表结构见 [全局-MCP访问令牌-改库.sql](全局-MCP访问令牌-改库.sql)（与 `001_init.sql` 一致）：名称、令牌的 SHA-256、前 12 位、最后使用时间、吊销时间、创建时间；哈希唯一。

- **生成**：32 字节安全随机数，转成 URL 安全的 Base64，加固定前缀 `cmgmt_`，便于一眼认出是本系统的令牌。明文只在创建接口的响应里出现一次，不落库、不进日志。
- **状态不另存**：有效还是已吊销由 `revoked_at` 推导，不另加状态字段。永不过期，不设过期时间。
- **校验**：取请求头 `Authorization: Bearer <令牌>`，算 SHA-256 后按 `token_hash` 查。找不到、已吊销一律返回 401，提示相同，不告诉对方是哪种原因。随机令牌足够长，用 SHA-256 比对即可，不用 BCrypt：BCrypt 每次校验要几十到上百毫秒，而每次工具调用都要校验一遍。也不做失败锁定：256 位随机令牌无法穷举，失败只记 warn 日志。
- **最后使用时间**：校验通过时更新，同一令牌一分钟内最多写一次库，避免每次调用都写。
- **交给工具层**：通过后把令牌 ID 和名称交给工具层，用于调用日志。
- **管理页「MCP 令牌」**：列表显示名称、前几位、创建时间、最后使用时间、状态；新建时只填名称，创建成功后只显示一次完整令牌，附复制按钮和 agent 配置示例；吊销用站内确认框。接口：`GET /mcp-access-tokens`、`POST /mcp-access-tokens`、`POST /mcp-access-tokens/{id}/revoke`，走后台登录，和其他管理接口一样。
- **过滤链**：用 `securityMatcher("/mcp")` 限定范围，`@Order` 排在后台链之前；不建会话；只在这条链关闭 CSRF；未通过返回 401 并带 `WWW-Authenticate: Bearer`。`AdminSecurityConfig` 一行不改。表里没有有效令牌时，所有 MCP 请求都被拒绝，不需要另设开关。

### 依赖兼容（第 0 步已试，2026-12-03，可用）

| 依赖 | SDK 2.2.0 需要 | Boot 3.2.0 锁定 |
|---|---|---|
| Jackson | 2.22 | 2.15.3 |
| Reactor | 3.9.0-RC1 | 3.6.0 |
| Servlet API | 6.1（provided） | 6.0（Tomcat 10.1.16） |

Boot 的版本管理会把 SDK 依赖的 Jackson、Reactor 压回上表右列的旧版本。试验结果：**按旧版本运行可用，不需要抬版本。**

- 实际生效版本（`mvn dependency:tree`）：Jackson 2.15.3、Reactor 3.6.0（只有 SDK 引入）、json-schema-validator 2.0.8、Tomcat 10.1.16。
- 独立试验工程（与项目同一父工程，真实 Tomcat）：握手、列出工具、调用工具正常；缺少必填参数时 SDK 按入参格式自动拦截，返回错误结果；调用不存在的工具返回 `-32602`。
- 协议版本：2025-03-26、2025-06-18、2025-11-25 能握手；客户端请求 2024-11-05 或 2026-07-28 时，服务端回应 2025-11-25，只支持这两个版本的客户端会连不上。
- **工具抛异常时 SDK 会把异常原文作为 `-32603` 错误返回给 agent**（实测连伪造的数据库地址都原样返回），所以 `McpToolSupport` 必须兜住所有异常，只返回安全提示。
- 项目加上依赖后全量测试 591 个，1 个失败：`LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel`。这是既有问题（`LLMStrategyRouter.query(request, channel)` 不检查渠道是否停用），与本次依赖无关，未处理。
- 许可证与漏洞：SDK 为 MIT，json-schema-validator 为 Apache 2.0。Java SDK 已公开的 CVE-2026-35568（DNS 重绑定，1.0.0 修复）、CVE-2026-34237（CORS 通配，1.0.x/1.1.x 修复）不影响 2.2.0，2.2.0 源码里也没有 CORS 通配头。Origin/Host 校验默认关闭，要在 `McpServerConfig` 里配置。没有用 Dependency-Check 等工具扫描，以上为人工查证。

以后升级 SDK 如果出现不兼容，依次尝试：换 SDK 1.1.x（Jackson 2.20、Reactor 3.7.0）→ 抬 Reactor 或 Jackson 版本（抬 Jackson 要全量回归，先确认）→ 退回 D 或 A。

## 改动范围

| 位置 | 内容 |
|---|---|
| `pom.xml` | 新增 `io.modelcontextprotocol.sdk:mcp-core`、`mcp-json-jackson2` 2.2.0，不抬 Jackson、Reactor 版本 |
| 新增代码 | 见「组成」；`AdminSecurityConfig` 不改 |
| 令牌表 | 新表 `geo_mcp_access_token`：写入 `001_init.sql`；已有库用 [改库脚本](全局-MCP访问令牌-改库.sql) 和 [服务器执行说明](全局-MCP访问令牌-服务器执行.md)，只建新表，不动已有表 |
| 页面 | 新增「MCP 令牌」页；`navigation.js` 加入口，12 个页面的导航脚本版本号改为 `20261203-mcp1` |
| 配置 | 本次无变更 |
| 现有 Business、Worker、Controller | 不改；首批的登录状态查询、第二批的人工接管查询要新增 application 层查询方法，原 Controller 不动 |

## 验证方法

- 单测：无令牌、令牌错误返回 401，令牌正确放行；后台原有登录与 CSRF 不受影响；各工具的入参解析与错误转换。
- 交叉检查：带后台 Cookie 但不带令牌访问 `/mcp` 被拒；带令牌访问后台接口不放行。
- 现有接口不受影响：现有测试全部通过；抽查一个带时间字段的接口，确认 JSON 输出格式没变（防止 JSON 配置被顶掉）。
- 用 MCP Inspector 和目标 agent 连 `/mcp`：`tools/list` 返回清单，按"建项目 → 制题 → 存方案 → 发起诊断 → 查进度 → 生成报告 → 读结论"走一遍。

## 待确认

已定（2026-12-03 用户确认）：

- 接入方式 B，暂不升级 Boot；平台登录操作不做，开放只读的登录状态查询。
- 只有一个管理员、共用一份数据，不分用户或租户；令牌存表，可建多个、各自吊销，永不过期；只有一种令牌，对外开放的工具都能用。
- `/mcp` 过滤链不做 CSRF 校验；`create_platform_drafts` 放第二批。

仍待确认（不阻塞第 1 步）：

1. 要接的是哪个 agent，第 1 步完成后用它实测连通。
2. `/mcp` 对公网开放，还是只在内网或 VPN 内访问。当前实现只拒绝网页（http/https）和 `null` 来源、不限制 Host；对公网开放时必须走 HTTPS，否则令牌会在网络上明文传输。

## 建议顺序

0. ~~依赖试验~~：已完成（2026-12-03），按 Boot 3.2 管理的版本可用，依赖已加入 `pom.xml`。
1. 令牌表、令牌管理页、`/mcp` 入口和令牌鉴权，加一个只读工具 `list_projects`：代码与测试已完成（2026-12-03），见 [验收](全局-MCP工具服务-验收.md)；本机改库、重启后在页面上建令牌、连 `/mcp` 实测，待做，**停下给你看**。
2. 补齐首批只读工具：已完成（2026-12-03），真实服务回归通过，见 [验收](全局-MCP工具服务-验收.md)「第 2 步」。
3. 首批写工具，以及长任务的发起和查询：已完成（2026-12-03），真实服务回归通过，见 [验收](全局-MCP工具服务-验收.md)「第 3 步」。
4. 单测、全流程实测，更新交接。
