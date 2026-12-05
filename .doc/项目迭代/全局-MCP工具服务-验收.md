# 【全局】开放后台功能给 Agent 调用（MCP 服务）- 验收

设计见 [方案](全局-MCP工具服务-方案.md)。本文记录第 0、1、2 步的结果、验证与逐方法注释审计。第 2 步见文末「第 2 步：只读工具」。

## 结果（2026-12-03，未提交）

| 步骤 | 状态 |
|---|---|
| 第 0 步：依赖试验 | 完成：SDK 2.2.0 在 Boot 3.2 管理的 Jackson 2.15.3、Reactor 3.6.0 下可用，结论见方案「依赖兼容」 |
| 第 1 步：令牌表、管理页、`/mcp` 入口、令牌鉴权、`list_projects` | 代码、单测、页面检查完成；本机库已建表、8010 已重启，`/mcp` 真实请求 16 项通过（[测试报告](../../.test/20261126_area_diagnosis/20261126_area_diagnosis_20261203022525-测试报告.md)）；管理页新建、吊销需登录，待用户在页面验证 |

## 验证

| 检查 | 范围 | 结果 |
|---|---|---|
| 编译 | `mvn compile` | 通过 |
| 新增 Java 测试 | `McpAccessTokenServiceTest` 6、`MgmtMcpAccessTokenControllerTest` 3、`McpSecurityConfigTest` 5、`McpServerConfigTest` 6 | 20 项全过 |
| 全量 Java 测试 | `mvn test` | 611 项，1 项失败：`LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel`，加依赖前已失败（`LLMStrategyRouter.query(request, channel)` 不检查渠道停用），与本次无关、未处理 |
| 前端单测 | `node --test src/test/js/*.cjs` | 70 项全过（导航测试加了新页面） |
| 页面检查 | 草稿目录脚本，本地静态服务 + 接口替身 + 系统 Chrome：列表与状态、导航当前项、新建窗口焦点与关闭前确认、新建失败提示、新建成功显示明文与配置示例、复制、关窗清空明文、吊销确认、390px 窄屏 | 8 项全过，无脚本报错；看过列表和"令牌已创建"窗口截图 |
| 试验工程 | Spring Security 两条过滤链 + MCP Servlet 并存启动；无令牌 401；带令牌访问后台路径仍跳登录 | 通过 |

`McpSecurityConfigTest` 在真实过滤链上覆盖：无令牌 401 并带 `WWW-Authenticate: Bearer`、无效令牌 401、有效令牌免跨站令牌且不建会话、后台会话进不了 `/mcp`、MCP 令牌进不了后台接口。`McpServerConfigTest` 经真实 MCP 传输覆盖：握手与工具列表、`list_projects` 调用业务、业务拒绝返回中文原因、未预期异常不泄露原文、超出入参格式时不进入业务、带 Origin 的请求 403。

**真实服务**（2026-12-03 本机 8010）：整体装配、令牌校验、最后使用时间的条件更新、`list_projects`、Origin 拒绝、吊销后 401 均已验证，见测试报告。**未验证**：管理页新建与吊销（需登录，吊销接口的条件更新语句未在 MySQL 上跑过）、真实 agent 连接。

## 安全检查

| 资产或入口 | 威胁 | 处置 |
|---|---|---|
| 令牌 | 库泄露后被冒用 | 只存 SHA-256 和前 12 位，明文只在创建响应里出现一次，不写日志 |
| 令牌 | 穷举 | 256 位随机数，不做锁定；失败记 warn（IP，不含令牌） |
| 令牌 | 网络窃听 | 对公网开放时必须走 HTTPS，待用户确认部署方式 |
| `/mcp` | 网页借浏览器跨源调用、DNS 重绑定 | 传输层拒绝所有带 Origin 头的请求（实测 403）；不用 Cookie，跨站请求带不上令牌。**2026-12-03 调整**：Chrome 扩展形式的客户端因此 403，改为 `McpOriginValidator` 只拒绝网页（http/https）和 `null` 来源，见交接 |
| `/mcp` 与后台 | 凭据串用 | 两条过滤链互不认对方的凭据（单测覆盖） |
| 工具结果 | 异常原文泄露内部信息 | `McpToolSupport` 兜住所有异常，只回固定提示（单测覆盖） |
| 令牌管理接口 | 越权、跨站 | 走后台登录与跨站令牌；令牌名称在页面上按纯文本写入，确认框同样 |

## 分层复核

- 调用方向：`presentation/mcp` → `application`（`McpAccessTokenBusiness`、`ProjectBusiness`）→ `domain/service/mcp` → `infrastructure/repository`。MCP 入口相关类放 presentation 而非方案原写的 infrastructure，原因见方案「组成」。
- 领域服务经持久化能力 `GeoMcpAccessTokenRepository` 访问数据库，不直接调 DAO，这是项目里第一个这样的持久化能力。命名取“表名 + Repository”，没用约定表里的“表名 + Service”，免得与领域服务 `McpAccessTokenService` 混淆（2026-12-03 用户确认可以）。持久化能力返回数据库实体，领域服务在调用边界转成领域模型 `McpAccessToken`，哈希不出领域层。
- 新实体放 `infrastructure/repository/model/`（按通用模型归属规范），现有实体仍在 `entity/`，本次不迁移。
- 事务：每个写操作都是单条语句（插入、条件更新），不需要跨语句事务；吊销先读后条件更新，并发重复吊销时只有第一次写入生效。

## 逐方法注释审计

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策说明 | 结果 |
|---|---|---|---|---|---|
| GeoMcpAccessTokenRepository#createToken | 2：写入 → 回读 | 有 | 1/2 编号 | 回读原因（取创建时间） | 通过 |
| GeoMcpAccessTokenRepository#findByHash | 单阶段：按哈希查 | 有 | 不适用（单条查询） | 含已吊销，Javadoc 说明 | 通过 |
| GeoMcpAccessTokenRepository#findById | 单阶段 | 有 | 不适用 | 含已吊销 | 通过 |
| GeoMcpAccessTokenRepository#listTokens | 单阶段 | 有 | 不适用 | 不分页原因 | 通过 |
| GeoMcpAccessTokenRepository#updateRevoked | 单阶段：条件更新 | 有 | 不适用 | 只在未吊销时写、保留第一次时间 | 通过 |
| GeoMcpAccessTokenRepository#updateLastUsed | 单阶段：条件更新 | 有 | 不适用 | 未吊销且超过间隔才写 | 通过 |
| McpAccessTokenService#createToken | 3：校验 → 生成并保存 → 返回 | 有 | 1/2/3 编号 | 只存哈希的原因、明文只返回一次 | 通过 |
| McpAccessTokenService#listTokens | 单阶段 | 有 | 不适用 | 无 | 通过 |
| McpAccessTokenService#revokeToken | 3：确认存在 → 已吊销直接返回 → 条件写入并回读 | 有 | 1/2/3 编号 | 不覆盖第一次吊销时间 | 通过 |
| McpAccessTokenService#authenticateToken | 3：格式 → 查库判有效 → 记录使用 | 有 | 1/2/3 编号 | 不区分不存在与已吊销、记录失败不影响 | 通过 |
| McpAccessTokenService#recordTokenUsed | 单阶段 | 有 | 不适用 | 写库失败只记 warn 的原因 | 通过 |
| McpAccessTokenService#validateTokenName | 单阶段：两项校验同一目的 | 有 | 不适用 | 无 | 通过 |
| McpAccessTokenService#generatePlainToken | 单阶段 | 有 | 不适用 | 无 | 通过 |
| McpAccessTokenService#hashToken | 单阶段 | 有 | 不适用 | 缺少算法视为运行环境异常 | 通过 |
| McpAccessTokenService#toToken | 单阶段：转换 | 有 | 不适用 | 去掉哈希 | 通过 |
| McpAccessTokenBusiness#createMcpAccessToken / listMcpAccessTokens / revokeMcpAccessToken / authenticateMcpAccessToken / toResponse | 各单阶段：调用领域服务并转换 | 各有 | 不适用 | 无 | 通过 |
| MgmtMcpAccessTokenController#listMcpAccessTokens / createMcpAccessToken / revokeMcpAccessToken | 各单阶段 | 各有 | 不适用 | 错误映射由全局处理，类注释说明 | 通过 |
| McpTokenAuthenticationFilter#doFilterInternal | 3：取令牌 → 校验 → 写身份 | 有 | 1/2/3 编号 | 无效时交给未登录处理、不写身份 | 通过 |
| McpTokenAuthenticationFilter#readBearerToken | 单阶段 | 有 | 不适用 | 方案名不区分大小写 | 通过 |
| McpTokenAuthenticationFilter#authenticateRequest | 单阶段 | 有 | 不适用 | 身份只在本次请求内有效 | 通过 |
| McpSecurityConfig#mcpSecurityFilterChain | 4：范围授权 → 无状态 → 令牌与未登录处理 → 响应头 | 有 | 1/2/3/4 编号 | 不做跨站令牌校验的原因（用户同意） | 通过 |
| McpSecurityConfig#rejectUnauthenticated / writeUnauthenticated | 各单阶段 | 各有 | 不适用 | 不区分原因 | 通过 |
| McpServerConfig#mcpServerTransport | 单阶段 | 有 | 不适用 | 拒绝带 Origin 的请求、不限 Host | 通过 |
| McpServerConfig#mcpServer | 2：收集工具 → 创建服务 | 有 | 1/2 编号 | 工具名重复启动失败 | 通过 |
| McpServerConfig#mcpServlet / extractTokenContext | 各单阶段 | 各有 | 不适用 | 无 | 通过 |
| McpToolSupport#tool | 单阶段 | 有 | 不适用 | 无 | 通过 |
| McpToolSupport#callTool | 3：成功 / 业务拒绝 / 未预期异常 | 有 | 1/2/3 编号 | 不把异常原文交给 SDK 的原因 | 通过 |
| McpToolSupport#writeResult / errorResult / elapsedMillis | 各单阶段 | 各有 | 不适用 | 写 JSON 失败按未预期异常处理 | 通过 |
| McpToolSchema#object / optionalString / optionalInteger / toSchema | 各单阶段 | 各有 | 不适用 | 默认值只写进说明 | 通过 |
| McpToolArguments#optionalString / optionalInt | 各单阶段 | 各有 | 不适用 | 整数的 Java 类型差异与小数拒绝 | 通过 |
| ProjectMcpTools#listTools | 单阶段 | 有 | 不适用 | 删除项目不做工具（类注释） | 通过 |

新增类的类注释按模板写（首句说明是什么，负责 → 核心入口 → 约束 → 不负责）。前端 `mcp-access-tokens.js` 每个函数写明用途、输入输出与关键分支（明文只留在只读窗口、关窗清空、复制失败退回手动复制）。

## 待处理

- 用户在「MCP 令牌」页新建、吊销一次令牌，确认页面和吊销接口在真实服务上正常。
- 非阻塞：`LLMStrategyRouterTest` 的既有失败另行处理；能力列表补「MCP 工具服务」一篇；项目约定的命名表（“持久化 Service”）与这次确认的 Repository 命名不一致，是否更新项目记忆由用户决定。

## 第 2 步：只读工具（2026-12-03，未提交）

### 结果

新增 15 个工具，连同 `list_projects` 共 16 个：项目 2 个、诊断方案 4 个、诊断任务 3 个、诊断报告 2 个、内容投放 4 个、平台登录 1 个。相对方案的调整（不做导出项目、新增 3 个列表工具、报告按部分读取等）见方案「首批工具」表下的说明。新增 `PlatformBrowserLoginBusiness`，原 `MgmtPlatformLoginController` 不动。

### 验证

| 检查 | 范围 | 结果 |
|---|---|---|
| 新增 Java 测试 | `McpReadToolsTest` 8、`PlatformBrowserLoginBusinessTest` 1；`McpServerConfigTest` 改用共用的 `McpTestClient` | 全过 |
| 全量 Java 测试 | `mvn test` | 620 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败 |
| 真实服务 | 重启 8010（PID 85816）后，13 个纯只读工具逐个调用真实数据；第 1 步鉴权回归重跑 | 16 项 + 16 项全过，见 [测试报告](../../.test/20261126_area_diagnosis/20261126_area_diagnosis_20261203024406-测试报告.md) |

`McpReadToolsTest` 覆盖：16 个工具全部注册且有说明；报告默认部分、指定部分、趋势按需、缺失部分跳过；任务快照默认去掉；发布记录列表去掉正文；问题对象数组转成业务模型；问题项缺字段时 SDK 先拦下、不进业务；模型超时转成固定提示、不带远端原文；登录状态工具。

**未验证**：三个调模型的工具没有在真实服务上调用（有费用），参数转交与失败提示只有单测。

### 设计要点

- 返回篇幅：报告整份 `summary` 最大约 20 万字，`get_diagnosis_report` 默认只给 5 个部分（真实报告 13324 字）；任务快照最大约 6 万字，默认不带；发布记录列表去掉正文。裁剪在工具类里做，只去掉字段、不改业务结果；部分名与页面页签的对应写在 `DiagnosisReportMcpTools`，来源是 `DiagnosisReportView.tabs`。
- 模型调用失败：`McpToolSupport` 按异常链归成连接、超时、格式三类固定提示，口径与项目、方案接口一致；这是项目里第三份同类判断（另两份在 `MgmtProjectInfoController`、`MgmtDiagnosisPlanController`），提示措辞不同，暂不合并。
- 共用参数：`McpToolSchema`、`McpToolArguments` 补齐必填、记录 ID、枚举、是否、数组、对象数组和分页；对象数组用 Spring 的 ObjectMapper 转成业务模型，格式不对时给中文说明，不带内部类名。

### 逐方法注释审计（第 2 步新增与修改）

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策说明 | 结果 |
|---|---|---|---|---|---|
| McpToolSchema#requiredString / optionalString / requiredId / optionalId / requiredInteger / optionalInteger / optionalBoolean / requiredEnum / optionalEnum / optionalEnumArray / requiredStringArray / requiredObjectArray / paging / toSchema / add | 各单阶段：写出一个参数格式 | 各有 | 不适用 | 默认值只写进说明；必填进 required | 通过 |
| McpToolArguments#optionalString / requiredString / optionalId / requiredId / optionalInt / page / pageSize / requiredInt / optionalBoolean / optionalStringList | 各单阶段：读一个参数 | 各有 | 不适用 | 类型不对抛参数错误 | 通过 |
| McpToolArguments#optionalObjectList | 单阶段：转换 | 有 | 不适用 | Jackson 原因带内部类名，换成格式说明 | 通过 |
| McpToolArguments#toLong | 单阶段 | 有 | 不适用 | JSON 整数的 Java 类型差异、拒绝小数 | 通过 |
| McpToolSupport#callTool | 4：成功 / 业务拒绝 / 模型失败 / 未预期异常 | 有 | 1/2/3/4 编号 | 模型失败不回传原文、其他异常只回固定提示 | 通过 |
| McpToolSupport#describeModelFailure | 单阶段：按异常链归类 | 有 | 不适用 | 口径与项目、方案接口一致 | 通过 |
| ProjectMcpTools#listTools / suggestRequest | 各单阶段 | 各有 | 不适用 | 删除、导出不做工具（类注释） | 通过 |
| DiagnosisPlanMcpTools#listTools | 单阶段：注册 4 个工具 | 有 | 不适用 | 制题调模型、有费用（类注释与工具说明） | 通过 |
| DiagnosisTaskMcpTools#listTools / withoutSnapshotUnlessRequested | 各单阶段 | 各有 | 不适用 | 快照默认去掉的原因（类注释） | 通过 |
| DiagnosisReportMcpTools#listTools / selectSections / describeSections / sections | 各单阶段 | 各有 | 不适用 | 默认部分、缺失部分跳过、按部分读取的原因 | 通过 |
| ContentMcpTools#listTools / withoutPublicationContent | 各单阶段 | 各有 | 不适用 | 列表去掉正文的原因（类注释） | 通过 |
| PlatformLoginMcpTools#listTools | 单阶段 | 有 | 不适用 | 登录操作不做工具（类注释） | 通过 |
| PlatformBrowserLoginBusiness#listPlatformLoginStatuses | 单阶段：读取并转换 | 有 | 不适用 | 只读已保存结论、不访问平台（类注释） | 通过 |
| McpServerConfig#mcpServer | 2：收集工具 → 创建服务（本次只改使用说明常量） | 有 | 1/2 编号 | 不变 | 通过 |

Python 脚本 `.test/mcp-read-tools-check.py`：文件头写明职责、核心流程、副作用与不负责的范围；6 个函数都有“功能 / 作用 / 参数 / 返回”四段；`main` 按 1～7 编号；带条件的推导与 `all(...)` 判断前写明筛选规则。

## 第 3 步：写工具（2026-12-03，未提交）

### 结果

新增 7 个写工具：`create_project`、`save_diagnosis_plan`、`start_diagnosis_task`、`restart_diagnosis_task`、`create_diagnosis_report`、`continue_diagnosis_report`、`optimize_content`，连同只读工具共 23 个。没有页面改动，现有 Business、Controller 不改。相对方案的补充（工具标注、写操作返回去掉大字段、渠道 ID 缺口）见方案「首批工具」表下的说明。

### 验证

| 检查 | 范围 | 结果 |
|---|---|---|
| 新增 Java 测试 | `McpWriteToolsTest` 7；`McpReadToolsTest` 的注册断言改为“16 个只读工具都标为只读” | 全过 |
| 全量 Java 测试 | `mvn test` | 627 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败 |
| 真实服务 | 重启 8010（PID 32978）；写工具 10 项（成功写入 + 5 个拒绝路径，不产生模型费用），只读工具 16 项、鉴权 16 项回归 | 全过，见 [测试报告](../../.test/20261126_area_diagnosis/20261126_area_diagnosis_20261203114932-测试报告.md) |

`McpWriteToolsTest` 覆盖：7 个写工具的只读与破坏性标注；新建项目逐字段转交；方案新建与覆盖、渠道 ID 与问题对象转换；发起与重跑返回去掉快照；生成报告带语言、三种继续处理分别调用、返回不带内容、业务拒绝原因原样返回；优化文章的策略与参考资料转换、内容优化被拒的原因；“关键词堆砌”被入参格式拦下。

**未验证**：会调用大模型的写工具成功路径没有在真实服务上执行（有费用）。测试数据：项目 id=20、方案 id=32 保留。

### 设计要点

- 标注：`McpToolSupport.tool(...)` 创建的工具标 `readOnlyHint=true`；新增 `writeTool(...)` 标 `readOnlyHint=false`，并按是否覆盖或清除已有数据标 `destructiveHint`。
- 出错口径：`ContentOptimizationException` 的消息都是领域服务写给用户的中文（如“统计、来源或引文优化必须提供可核验的参考资料”），归入业务拒绝，原样交给 agent；页面接口对它没有专门处理，仍是 500，本次不改。
- 发起诊断的路径上不会抛模型调用异常：渠道策略未注册时快照构造抛参数错误，原因直接交给 agent。诊断任务接口上那个 `LLMClientException` 处理器在这条路径上用不到，本次没有照搬到工具里。
- 费用：发起诊断的调用次数 = 问题数 × 渠道数 × 重复次数；生成报告每条有效回答调用一次判定模型，再加几次内容生成调用。都写在工具说明里，并要求先和用户确认。

### 逐方法注释审计（第 3 步新增与修改）

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策说明 | 结果 |
|---|---|---|---|---|---|
| McpToolSupport#tool | 单阶段：只确定只读标注后交给 buildTool，没有其他动作 | 有 | 不适用 | 标为只读的依据：不新增、不修改、不删除本系统数据 | 通过（方法名是名词，待用户定是否改名） |
| McpToolSupport#writeTool | 单阶段：只按 destructive 确定写标注后交给 buildTool | 有 | 不适用 | destructive 的含义：会覆盖或清除已有数据 | 通过（方法名是名词，待用户定是否改名） |
| McpToolSupport#buildTool | 2 阶段：工具定义（agent 查清单时看到）/ 调用处理（agent 调用时经 callTool 执行），目的不同 | 有 | 1/2 分段 | 只创建不注册，由 McpServerConfig 统一注册 | 通过（原名 register，与实际行为不符，已改名并重写注释） |
| McpToolSupport#callTool | 4：成功 / 业务拒绝（含内容优化被拒）/ 模型失败 / 未预期异常 | 有 | 1/2/3/4 编号 | 内容优化被拒归入业务拒绝的原因 | 通过 |
| McpToolSchema#requiredText / optionalStringArray / requiredIdArray / optionalObjectArray | 各单阶段 | 各有 | 不适用 | 正文不在入参格式里限长、由业务校验 | 通过 |
| McpToolArguments#optionalIdList | 单阶段 | 有 | 不适用 | 每项按整数读取 | 通过 |
| ProjectMcpTools#listTools / createRequest | 各单阶段 | 各有 | 不适用 | 字段逐个显式赋值 | 通过 |
| DiagnosisPlanMcpTools#listTools | 单阶段：注册 5 个工具 | 有 | 不适用 | 保存为整份覆盖、标为破坏性（类注释与工具说明） | 通过 |
| DiagnosisTaskMcpTools#listTools | 单阶段：注册 5 个工具 | 有 | 不适用 | 写操作返回去掉快照；费用说明 | 通过 |
| DiagnosisReportMcpTools#listTools / continueReport / withoutContent | 各单阶段 | 各有 | 不适用 | 三种操作与报告页按钮对应；写操作返回不带内容 | 通过 |
| ContentMcpTools#listTools / describeStrategies / strategies | 各单阶段 | 各有 | 不适用 | 按 `isComparisonOnly` 去掉论文对照策略 | 通过 |

Python 脚本 `.test/mcp-write-tools-check.py`：文件头写明职责、流程、副作用与不负责的范围；9 个函数都有“功能 / 作用 / 参数 / 返回”四段；`main` 按 1～10 编号；`check` 前写明真值转换的原因。
