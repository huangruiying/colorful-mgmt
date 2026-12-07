# Project Handoff

> 已讨论、暂不实施的想法记录在 [TODO.md](TODO.md)，接手时一并查看。

## 当前交接：能力文档补“业务场景”，能力说明写进规范（2026-12-07，只改文档，未提交）

- 起因：用户和我在「数据采集」上逐条定下业务场景的画法（实线已做、虚线 TODO，场景 → 落点，编号对应 TODO 清单），要求总结成规范，并给其余能力文档补上。
- 规范：`.claude/rules/documentation.md` 新增「能力说明」（章节表 + 业务场景写法；技术能力只画“谁在用”）；`.claude/memory/project-practices.md` 记位置和范例；`.claude/CLAUDE.md` 路由表加“能力说明”；`.doc/能力列表/README.md` 第一行改为指向规范。
- 反思（用户要求）：「数据库启动自检」是我 12-06 写的，没有分层、时序，还多了一章“验证”。原因：能力文档的结构只写在 README 第一行和我的个人记忆里，写时没读，也没对照同目录文档，按刚做完的内容自拟了结构，把验收结果当成现状写进去。已在规范「先取证再写」加“新写文档先读规范或同目录两篇，写完对一遍标题”，「能力说明」加“这次改了什么、验证结果不写在这里”。
- 补写：13 篇加了业务场景（业务能力 7 篇按代码分析、用户确认；技术能力 6 篇写“谁在用”）；新增 [MCP 工具服务](能力列表/MCP工具服务.md)；「数据库启动自检」按规范重排，验证记录挪到 [全局-数据库启动自检-验收](项目迭代/全局-数据库启动自检-验收.md)；README 总图加上数据采集；[TODO](TODO.md) 的采集段改为列出全部有 TODO 的能力文档。
- 代码分析的新发现：内容优化、发布记录两张表不记项目和报告；“我方发布”取全部项目的已发网址，而正式发布没有入口，所以一直为空；导出导入不带采集数据；MCP 有 23 个工具，覆盖项目、方案、任务、报告、内容、登录状态，各业务文档把 MCP 写在入口小字里。
- 验证：`check_context.py` 0 错误；46 个 mermaid 图用 mermaid 11.17.2 在无头浏览器里渲染，45 个通过，失败的是「内容优化」原有时序图（参与者 `Opt` 与关键字 `opt` 冲突），未修；章节顺序和图上 TODO 编号逐篇对过。
- 小字规则（用户同意）：规范改为场景节点必须带 `<small>` 小字，入口、落点名字说不清时才加；补了诊断报告 ②③、前端公共能力 ④ 三个场景节点的小字。
- 暂不做（用户 12-07 说“先不用”）：「数据采集」2.2 删不删、图下两处小问题、两种喂法是否写进 3.1；“我方发布”要不要按项目区分；「内容优化」时序图修复。

## 当前交接：数据库启动自检——缺整张表自动建（2026-12-06，未提交；本机 8010 未重启）

- 前情：12-02 用户提出“启动自检，少表自动创建”，当时给了方案、问了两点没有定，也没记进 TODO，搁置了。本次用户启动 8010 后日志报 `collect_task` 不存在，追问时补上：只做缺整张表的情况；建不成就让服务启动失败并写明原因。
- 做了什么：`colorful-boot` 新增 `MissingTableCreator`（`…boot.infrastructure.config.database`）；`colorful-boot/pom.xml` 把根目录的 `db/mysql/001_init.sql` 打进可执行包（只这一个文件，同目录的 `login.sh` 不打进去）。说明见 [数据库启动自检](能力列表/数据库启动自检.md)，改库顺序的新规则见 [项目迭代 README](项目迭代/README.md)。
- 验证：单测 6 项；全量 690 项只有既有的 `LLMStrategyRouterTest` 1 项失败；用打好的包连本机临时 MySQL 8.4 跑了空库、只缺两张表、表都在、无建表权限四种情况，结果与命令行执行脚本逐字段比对一致；临时容器和文件已删。
- 未做：用户本机 8010（23:20 启动的那次，PID 2402）没有重启，库里还没有采集表；重启后自检会建 `collect_task`、`collect_item`。服务器账号权限未查。
- 接手注意：
  - 改表名的脚本必须在新代码启动前执行，否则自检会按新表名建空表。
  - [放置约定](../.claude/memory/module-layout.md) 里写着建表脚本“运行时不读它，所以不打进可执行包”，现在已不成立；按协作规则，记忆要用户同意后才改，已报告用户。
- 逐方法注释审计（`MissingTableCreator`）：

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| checkTables | 3：读脚本整理 → 建缺的表 → 记结果 | 通过 | 1./2./3. | 启动时机早于请求与后台任务、失败即不启动，写在类注释与 @throws | 通过 |
| createMissingTables | 单阶段循环 | 通过 | 不适用：单阶段 | 已有的表连初始数据也不补 | 通过 |
| createTable | 2：建表 → 写初始数据 | 通过 | 1./2. | 初始数据失败删表的原因 | 通过 |
| dropQuietly | 单阶段 | 通过 | 不适用 | 删不掉只记日志、不盖住原因 | 通过 |
| listExistingTables | 单阶段 | 通过 | 不适用 | 只看当前库 | 通过 |
| readScript | 单阶段 | 通过（补首句） | 不适用 | 找不到脚本时提示查打包配置 | 通过 |
| parseScript | 单阶段循环 | 通过 | 不适用 | 跳过建库/切库；认不出的语句宁可不启动 | 通过 |
| splitStatements / addStatement | 单阶段 | 通过 | 不适用 | 引号内转义、行注释处理 | 通过 |
| ScriptTable（record）、CollectTaskRunner.PostOutcome（record） | — | 本次改为 `<pre>` 模板 | — | — | 通过 |

## 当前交接：数据采集第一版——Reddit 浏览器采集（2026-12-06，后端 + 页面 + 改库脚本，未重启、未提交、未改库）

- 前情：聚合工程三步用户已提交（`1b9ecb4`），真实环境验证记在 TODO。用户随后要做数据采集模块，确认放新子工程 `colorful-collect`，第一版 Reddit、按关键词抓帖子和评论、走浏览器；Reddit 拦截自动化浏览器后，用户仍要求“先开发一版浏览器的试试”。官方接口记在 TODO，由用户研究。
- 做了什么：见 [方案](项目迭代/数据采集-Reddit浏览器采集-方案.md)「开发结果」与 [验收](项目迭代/数据采集-Reddit浏览器采集-验收.md)。要点：新子工程（父 POM、boot 依赖、Dockerfile 各加一处）；`collect_task`、`collect_item` 两张表（`001_init.sql` + 已有库改库脚本）；`/collect` 7 个接口；菜单「数据采集 → 采集任务」；`PublicationPlatformType` 加 `REDDIT`；浏览器登录管理页加“支持的业务”列（从代码推导）；单线程池 `collectTaskExecutor`；能力文档 [数据采集](能力列表/数据采集.md)。
- 不绕过：不改浏览器标识、不伪装、不用有界面浏览器；被拦时任务失败并写明原因。按实测，本机跑大概率得到“Reddit 拒绝访问”。取数选择器未经真实页面验证。
- 验证：全量 684 项只有既有的 `LLMStrategyRouterTest` 1 项失败；前端 71 项全过；协作检查 0 错误；页面用本机无界面浏览器 + 假接口冒烟通过。审计时修了一处停机中断的处理（见验收）。
- 未做：服务没重启、改库脚本没在任何库执行、没连真实 Reddit、镜像没构建。
- 接手注意：
  - 建表：已由下一条的启动自检接管，重启时自动建这两张表；连库账号没有建表权限时才需手动执行 `数据采集-新建采集表-改库.sql`。
  - 页面版本号：导航和 `styles.css` 换成 `20261206-collect1`（13 个页面）；`browser-login.js` 同号；采集页自己的脚本和样式是 `collect3`/`collect2`。
  - 本机 18765 端口仍是 12 月 3 日的旧静态服务（PID 62317），这次没动，冒烟用的临时端口。

## 当前交接：聚合工程第 3 步——接口路径统一成“模块名/资源名”（2026-12-06，后端 + 页面 + 回归脚本，未重启、未提交）

- 前情：拆子工程、改包名、合并 browser 与 platform 见下面几条，用户都已提交（最新 `002e5ca`）。本条是三步里的最后一步，用户在“接下来只剩第 3 步”之后回复“好”，按已确认的方案执行。
- 做了什么：
  - 12 个控制器类上的路径前缀改成模块名开头，新旧对照和接口数见 [方案](项目迭代/全局-聚合工程拆分-方案.md) 的「第 3 步的结果」。只改类级前缀，方法级子路径、请求和响应都没变；旧路径不保留兼容，访问得到 404。
  - 没变的：`/mcp` 协议入口、`/login`、`/logout`、`/admin/` 下的静态页面、调试接口 `/test`。
  - 实施时定的两处，用户没有单独确认过：项目接口直接用 `/project`（不是 `/project/projects`）；令牌管理用 `/mcp/access-tokens`。
  - 页面：14 个页面脚本里 65 处路径；12 个页面里引用这些脚本的版本号换成 `20261206-prefix1`（25 处）。
  - 测试与脚本：10 个控制器测试、2 个前端测试、`.test` 下 11 个回归脚本的路径；3 个页面检查脚本里“`/admin/` 下放行静态文件、但登录接口除外”的判断去掉了例外（登录接口已不在 `/admin/` 下）。
  - 文档：两份模块记忆、10 份能力文档的路径；[放置约定](../.claude/memory/module-layout.md) 的接口前缀一节；项目迭代 README 加了一句旧文档按对照表换算，较早的设计、说明、验收文档没有逐个改。
- 契约与调用方：调用这些接口的只有本仓库的管理页和 `.test` 脚本，都已同步；MCP 工具直接调 Business，不走这些路径；外部客户端只用 `/mcp`，部署的健康检查用 `/admin/login.html`，都没变。仓库以外若有脚本或收藏直接调旧接口，会得到 404。
- 鉴权边界（令牌管理放到 `/mcp/` 下带来的）：
  - 资产是 MCP 令牌的新建与吊销。只认 MCP 令牌的过滤链只匹配 `/mcp` 这一个地址，传输 Servlet 也只注册在 `/mcp`；`/mcp/access-tokens` 落到后台过滤链，仍要后台登录和跨站令牌。
  - 风险：以后有人把 MCP 过滤链的匹配范围放宽成 `/mcp/**`，拿着 MCP 令牌就能新建、吊销令牌，且没有跨站令牌校验。
  - 缓解：`McpSecurityConfigTest` 新增 `shouldKeepAccessTokenManagementUnderAdminLoginInsteadOfMcpToken`；`McpSecurityConfig`、`MgmtMcpAccessTokenController` 的类注释写明这条边界。在临时副本里故意放宽匹配范围，这项测试如预期失败（期望 401、实际 200）。
- 验证：
  - 全量 `mvn -o test -Dmaven.test.failure.ignore=true` 640 项（多 1 项新加的鉴权测试），只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败；前端测试 70 项全过；协作文件检查 0 错误。
  - 前后端逐条对照（临时副本、内存数据库、随机端口，用完已删）：启动后共 67 个接口；页面会发出的 63 个请求全部能路由到接口，除 5 个调试接口外每个接口都有页面在用；12 个旧路径都不再有接口。
  - 同一次启动里经真实登录调用：14 个查询接口 200；登录后访问旧路径 404；导出项目、删除带诊断方案的项目、删除不存在的模型符合预期；新建真实 MCP 令牌后，带令牌调 `/mcp` 200、查令牌管理接口 401、新建令牌 403。
  - 页面检查：用本机无界面 Chrome 和 `playwright-core`（`/opt/homebrew/lib/node_modules/agent-browser/node_modules/playwright-core` 1.58.2）跑 `.test` 下 7 个页面检查脚本，接口全是替身。改动前后各跑一遍：`shared-pages-check`、`http-pages-check`、`confirm-dialog-check`、`project-smart-create-check`、`diagnosis-lifecycle-check`、`markdown-view-check` 通过且检查项一致；`navigation-layout-check` 改动前后都报“菜单数不正确：projects”。
  - 过程中的一次返工：批量替换把两个回归脚本里正则表达式中的路径改坏了（新加的斜杠没转义），页面检查报语法错误后修复，共 3 处；之后逐个确认 `.test` 下的页面检查脚本都能解析。
- 未验证：真实服务没有重启，页面没有连真实后端点过；`.test/diagnosis-task-api-test.py`、`.test/mcp-runtime-check.sh` 要连真实服务，只改了路径没有运行；`.test/layout-snapshot.js`、`project-info-import-export-ui-smoke.js` 改了路径没有运行；镜像仍没有实际构建。
- 接手注意：
  - 页面检查脚本的用法说明写的是端口 18765。本机这个端口上还挂着 12 月 3 日启动的静态服务（PID 62317），指向拆分前的 `src/main/resources/static`，那个目录已经搬走；这次没有动它，用的是临时端口。再用这些脚本前要先停掉它，按 `colorful-boot/src/main/resources/static` 重启。
  - 这些脚本是 `async page => {...}` 形式的函数，要由 Playwright 传入 `page` 执行。
  - `navigation-layout-check.js` 与现在的导航对不上，早就失败，没有修。
- 类注释与方法审计：本次只改类上的 `@RequestMapping` 和注释，没有改任何方法（方法级子路径、方法体、方法注释都未动），所以按类列出。

| 类 | 改动 | 类注释首句 | 模板四段 | 路径与职责是否和代码一致 | 结果 |
|---|---|---|---|---|---|
| ContentOptimizationController | 前缀；注释里 3 处路径 | 通过（原有） | 通过（原有） | 通过：三个入口的路径已换 | 通过 |
| ContentPublishMgmtController | 前缀；类注释由单行改为模板 | 通过：发布记录的管理接口，管什么 | 通过：负责、核心入口、约束、不负责 | 通过：5 个接口与 409 处理逐个对照代码；预发布只建记录、草稿由 `ContentPrePublishWorker` 创建，依据 `ContentPublishBusiness.prePublish` 的方法注释 | 通过 |
| MgmtBrowserTakeoverController | 前缀；类注释改为模板 | 通过 | 通过 | 通过：4 个接口；“定时调用”依据 `shared/browser-takeover.js` 的 `pollTakeovers` | 通过 |
| MgmtLlmChannelController | 前缀；注释里 3 处路径 | 通过（12-05 已改模板） | 通过 | 通过 | 通过 |
| MgmtDiagnosisTaskController | 前缀；类注释由单行改为模板 | 通过 | 通过 | 通过：6 个接口与两个异常处理逐个对照 | 通过 |
| MgmtDiagnosisReportController | 前缀；类注释改为模板 | 通过 | 通过 | 通过：6 个接口；子路径 `diagnosis-tasks` 保持不变已写明 | 通过 |
| MgmtDiagnosisPlanController | 前缀；类注释改为模板 | 通过 | 通过 | 通过：6 个接口；失败提示的分类与 `generationFailed` 一致 | 通过 |
| MgmtProjectInfoImportExportController | 前缀；类注释改为模板 | 通过 | 通过 | 通过：2 个接口、50 MiB 上限、400 与 500 的含义沿用原注释 | 通过 |
| MgmtProjectInfoController | 前缀；注释里 2 行路径 | 通过（原有） | 通过（原有） | 通过 | 通过 |
| MgmtPlatformLoginController | 前缀；类注释由单行改为模板 | 通过：平台浏览器登录的接口，管什么 | 通过 | 通过：11 个接口按方法逐个对照；页面名取自导航「浏览器登录管理」 | 通过 |
| MgmtMcpAccessTokenController | 前缀；注释里路径；约束加一条鉴权边界 | 通过（原有） | 通过（原有） | 通过：边界说明与 `McpSecurityConfig` 的匹配规则、新增测试一致 | 通过 |
| MgmtPromptTemplateController | 前缀；类注释改为模板 | 通过 | 通过 | 通过：5 个接口 | 通过 |
| ContentPublishTitleOption | 只改类注释：路径，改为模板 | 通过 | 通过：纯数据模型，省略核心入口与不负责 | 通过 | 通过 |
| ContentOptimizationRecordPageItem | 只改类注释：路径，改为模板 | 通过 | 通过：同上 | 通过 | 通过 |
| McpSecurityConfig | 只改类注释：补两条边界说明 | 通过（原有） | 通过（原有） | 通过：与 `securityMatcher` 的实际写法一致 | 通过 |

  这些控制器里有的方法注释不完整（如 `MgmtDiagnosisPlanController.createPlan` 没有参数和返回说明），方法本次没有改，没有补。
- 下一步：用户确认两处路径命名（`/project`、`/mcp/access-tokens`）→ 重启服务，在页面上把各模块点一遍 → 在服务器上实际部署一次确认镜像能构建。

## 当前交接：聚合工程——平台登录并入浏览器子工程，子工程从 10 个变成 9 个（2026-12-05，未重启、未提交）

- 前情：包名调整和部署文件修改见下面两条，用户已提交（`64a93e6`、`feb3092`）。
- 用户决定：`colorful-browser` 和 `colorful-platform` 看着内容相近，合并成一个，名字用 `colorful-browser`。
- 做了什么：
  - platform 的 13 个类和 9 个测试并入 browser，包名从 `…geo.platform.…` 改成 `…geo.browser.…`，共改写 56 个文件的包名引用；删除 `colorful-platform`。
  - 父 POM 去掉这个子工程；content、boot 去掉对它的依赖（它们已经依赖 browser），mcp 改为依赖 browser。
  - `deploy/Dockerfile` 去掉复制 `colorful-platform` 的那一行（这是合并的必然结果，合并前已向用户说明）。上传脚本用的是 `colorful-*`，不用改。
  - common 里的 `enums.platform`、`exceptions.platform` 没有改名，它们表示“内容平台相关”。
  - 同步改了：[放置约定](../.claude/memory/module-layout.md)（子工程表、层次、浏览器自动化一节、接口前缀）、[人工接管约定](../.claude/memory/modules/browser-takeover.md) 里人工验证子包的位置、[方案](项目迭代/全局-聚合工程拆分-方案.md)、两份能力文档的源码链接。
- 验证：清掉各子工程旧的编译输出后，九个子工程编译通过；全量测试 639 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败（各子工程：common 34、llm 45、prompt 11、browser 88、project 21、content 137、diagnosis 137、mcp 32、boot 134）；协作文件检查 0 错误。
- 没做：这一步之后没有重做启动冒烟和复制步骤的导出核对；8010 没有重启；镜像没有实际构建。
- 接手注意：合并后“接管框架不引用平台、业务枚举”这条只能靠约定遵守，编译器不再拦（browser 看得见 common 里的平台枚举）。IntelliJ 需要重新导入 Maven 工程。
- 下一步：用户重启 8010 做真实验证 → 在服务器上实际部署一次确认镜像能构建 → 第 3 步统一接口路径前缀。

## 当前交接：聚合工程——包名改为“模块名在前”，枚举和异常在 common 里按所属模块分包（2026-12-05，未重启、未提交）

- 前情：拆成 10 个子工程、配置类全放 boot、枚举和异常全放 common 这几步见下一条，用户已提交（`6bbe3eb`）。本条是提交之后做的包名调整。
- 用户决定：包名把模块名提到 `org.huangry.colorful.geo` 后面；common 里的 24 个枚举和异常按所属模块建子包。
- 做了什么：
  - 394 个 Java 文件改了 `package`、`import` 和 25 处写了完整类名的引用，并移到新目录。规则和对照表见 [方案](项目迭代/全局-聚合工程拆分-方案.md) 的「包名」一节，约束记在 [放置约定](../.claude/memory/module-layout.md)。
  - 启动类 `GeoBoot` 留在根包；boot 里两个空的分层标记文件跟到了 `boot/application`、`boot/domain` 下。
  - 同步改了：项目约定和四个模块决策文件里写到包路径的地方（只换路径，决定没动）、放置约定里的包名规则、能力文档的 27 个源码链接。
- 验证：
  - 逐文件比对：除 `package`、`import` 行和完整类名引用外，394 个文件的正文与提交里的一致。
  - 十个子工程一次编译通过；清掉各子工程旧的编译输出后全量测试 639 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败；前端测试 70 项全过；协作文件检查 0 错误。
  - 启动冒烟重做（临时副本、内存数据库、随机端口，用完已删）：应用能启动，13 个控制器、14 个数据访问接口注册上；登录正常；11 个接口返回 200；两个跨模块删除通过。
- 未验证或有限制：与下一条相同——8010 没有重启；后台执行器的 MySQL 专有锁只能在真实库上确认；镜像没有实际构建。
- 部署文件（用户随后回复“改”，已修改）：`deploy/Dockerfile` 加了 10 行复制各子工程目录、构建命令去掉 `spring-boot:repackage`、可执行包路径换成 `colorful-boot/target/`；`deploy/upload-code-to-server.sh` 打包和替换时带上 `colorful-*` 并排除它们的 `target`；`.dockerignore` 的 `target` 改成 `**/target`。两个 compose 文件和 `.env` 没动，部署命令不变。
  - 验证：构建命令在临时副本里离线跑通；只执行复制步骤并导出核对，十个子工程和 394 个 Java 文件齐全、没有混入 `target`；上传脚本语法检查通过、打包部分本机试运行内容正确。
  - 没验证：镜像没有完整构建过（本机取基础镜像信息时镜像站返回 403，与本次改动无关）；上传脚本没有实际连服务器执行。第一次用这个分支部署时留意构建日志。
- 接手注意：
  - IntelliJ 需要重新导入 Maven 工程；各子工程 `target` 已被清空重建，根目录的 `target/` 仍是拆分前的旧输出。
  - `.test/regtest` 的回归源码本来就编译不过，包名调整后它的 import 全部过时，没有修。
  - 有一处重复导入是原来就有的，没有动：`ContentPublishMgmtController` 里 `ContentPublishRecord` 导入了两次。
- 下一步：用户重启 8010 做真实验证 → 在服务器上实际部署一次确认镜像能构建 → 第 3 步统一接口路径前缀。

## 当前交接：聚合工程第 2 步——已拆成 1 个父工程加 10 个子工程，部署文件待同意后再改（2026-12-05，未重启、未提交）

- 前情：方案和拆之前要改的两处代码见下一条；那两处用户已提交（`86a28c2`）。本条是拆子工程本身。
- 用户本轮确认：`BrowserTaskRunner` 放 platform、代码不改；建表脚本留在主目录；改完仍是一个应用、一个 Dockerfile、同一条部署命令。
- 做了什么：
  - 根目录 `pom.xml` 改成父工程（管版本、列子工程），新增 `colorful-common`、`llm`、`prompt`、`browser`、`platform`、`project`、`content`、`diagnosis`、`mcp`、`boot` 十个子工程的 POM。可执行包沿用原名，输出在 `colorful-boot/target/colorful-mgmt-1.0.0-SNAPSHOT.jar`。
  - 按 [方案](项目迭代/全局-聚合工程拆分-方案.md) 的落位移动了 399 项：270 个主代码类、124 个测试类、`application.yml`、`static`、前端测试目录和两个空的分层标记文件。只换目录，文件内容和包名都没改；没有因为拆分改任何 Java 代码。
  - 全部控制器、全局异常处理、登录鉴权、三个跨模块功能在 boot；建表脚本留在根目录 `src/main/resources/db/mysql/`，父工程把它配成各子工程的测试资源。
  - 用户随后决定 `infrastructure/config` 下的配置类全部放 boot：线程池的 4 个类从 common 搬来，`RestTemplateConfig` 和 3 个要用到它的测试（`RestTemplateConfigTest`、`ResponsesStreamTest`、`LLMStrategyBeanTest`）从 llm 搬来，`httpclient5` 的依赖声明从 llm 挪到 boot。搬完全量测试仍是 639 项、只有既有的 1 项失败。
  - 用户再决定 `infrastructure/common` 包下的 19 个枚举和 5 个异常全部放 common（原来分散在六个子工程），`PublicationPlatformTypeTest` 跟着搬。搬完全量测试仍是 639 项、只有既有的 1 项失败。此后各子工程的测试数：common 34、llm 45、prompt 11、browser 19、platform 69、project 21、content 137、diagnosis 137、mcp 32、boot 134；主代码类数：common 29、llm 25、prompt 8、browser 7、platform 13、project 10、content 61、diagnosis 59、mcp 24、boot 34。
  - 同步改了：`.claude/rules` 六个规则文件的生效范围、[环境线索](../.claude/memory/runtime-env.md) 的路径和命令、[放置约定](../.claude/memory/module-layout.md)、12 份能力文档的源码链接、两个页面检查脚本的用法说明、`.test/regtest/run.sh` 的编译与 classpath 步骤。
- 验证：
  - 十个子工程首次编译全部通过；全量 `mvn -o test -Dmaven.test.failure.ignore=true` 共 639 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败，与拆分前一致（各子工程：common 14、llm 55、prompt 11、browser 19、platform 89、project 21、content 137、diagnosis 137、mcp 32、boot 124）。
  - 前端测试 `node --test colorful-boot/src/test/js/*.cjs` 70 项全过；协作文件检查 0 错误，检查器自测 13 项通过。
  - 可执行包里有 9 个子工程的 jar、启动类、`application.yml`、全部静态页面，`driver-bundle` 带解压标记。
  - 启动冒烟（临时副本、内存数据库、随机端口，不碰真实库和 8010，用完已删）：应用能启动，13 个控制器、14 个数据访问接口注册上；未登录时的放行与拦截正确；登录后七个模块的列表接口都 200；删除不存在的模型、项目返回 404 和原提示；删除带诊断方案的项目返回 204 且数据删净。
- 未验证或有限制：
  - 8010 没有重启，运行的仍是拆分前的代码（PID 40076，从根目录旧的 `target/classes` 启动）。
  - 冒烟用的是内存数据库：诊断任务、报告两个后台执行器用 MySQL 专有的 `GET_LOCK` 抢执行权，冒烟里一直报语法错误，只能在真实 MySQL 上确认。
  - 镜像没有实际构建过；改后的构建命令在临时副本里离线跑通，原命令（带 `spring-boot:repackage`）在聚合工程下实测失败。
- 还没做、等用户同意：`deploy/Dockerfile` 三行、`deploy/upload-code-to-server.sh` 几行、`.dockerignore` 一行，具体见方案的「部署文件要改的地方」。两个 compose 文件不用改。**同意并改完之前，这个分支不能用来部署。**
- 接手注意：
  - IntelliJ 需要重新导入 Maven 工程，启动配置改为运行 `colorful-boot` 里的 `GeoBoot`。
  - 根目录的 `target/` 是拆分前的编译输出，8010 还在用，没有删；用户按新结构重启后可以删掉。不要在根目录执行 `mvn clean`（会删掉它）直到用户重启。
  - `.test/regtest` 的回归源码在拆分前就编译不过（引用了 11-22 已搬走的包 `…publish.browser…`），这次没有修。
  - `PublicationLoginStatus`、`StandbyExecutePolicy` 没有任何引用，原样搬移，是否删除待用户决定。
- 下一步：用户同意后改部署文件 → 用户重启 8010 做真实验证 → 第 3 步统一接口路径前缀。

## 当前交接：单工程拆聚合工程——方案已确认并落盘，拆之前要改的两处代码已完成（2026-12-05，纯后端 + 文档，未重启、未提交）

- 起因：用户要把单工程拆成聚合工程，要求模块独立、公共部分集中、接口路径前缀等于模块名。本次对话逐项讨论后确认方案，并要求落到 `.claude`，换模型、换机器后能接着做。
- 已落盘（接手先读这三处）：
  - 约束性结论：[聚合工程划分与放置约定](../.claude/memory/module-layout.md)，已登记到项目记忆索引。
  - 实施方案：[全局-聚合工程拆分-方案](项目迭代/全局-聚合工程拆分-方案.md)，含目标结构、逐类落位、拆之前要改的代码、三步实施顺序和待确认事项，已登记到项目迭代 README。
  - 本条交接：记录做到哪一步。
- 当天方案调整过一次，以现在的记忆和方案为准：先做过“下层定义接口、上层实现、启动时注入”的写法，用户看后认为不好理解，改为**控制器全部放 boot，跨模块功能的 Business 也放 boot，在里面按顺序直接调用各模块的领域 Service**。旧写法的接口和实现类已删除，没有残留。
- 已完成的两处代码（仍在单工程内，对外行为不变）：
  - 删除模型渠道：新增 `LlmChannelDeletionBusiness`，一个事务里确认渠道存在、调 `GeoDiagnosisPlanService.countPlansUsingChannel` 问有多少方案在用、再删除；`MgmtLlmChannelController.deleteChannel` 改为调它。`GeoLlmChannelService.deleteChannel` 和它对诊断方案渠道 DAO 的依赖已删除，`LlmChannelBusiness` 不再管删除。提示文案“该模型正被 N 个诊断方案使用，请先从方案中移除”和检查顺序不变。
  - 删除项目：新增 `ProjectDeletionBusiness`，一个事务里锁定项目、调诊断模块的 `DiagnosisProjectDataDeleter.deleteProjectDiagnosisData` 删诊断数据、删项目档案；`MgmtProjectInfoController.deleteProject` 改为调它。锁方案、任务并删 7 张诊断表的代码原样搬进 `DiagnosisProjectDataDeleter`；`GeoProjectInfoService` 只保留 `lockProject`、`deleteProject`（删档案行），不再依赖 7 个诊断 DAO；`ProjectBusiness` 不再管删除。三个参与方法标了 `Propagation.MANDATORY`，脱离调用方事务调用会直接报错。
  - 日志变化：原来一条“删除项目完成 projectId、planCount、taskCount”变成两条：诊断清理记“删除项目的诊断数据完成”带两个数量，项目服务记“删除项目完成”只带项目 ID。
  - 文档同步：能力列表的「大模型渠道与调用」「项目档案与导入导出」两份已按新分工更新。
- 没做的一处：`BrowserTaskRunner` 认识平台登录异常。它只有 3 个登录客户端在用、16 个发文客户端都不用，建议代码不改、第 2 步直接放 platform；等用户决定，详见方案「待确认」。
- 验证（都在工作区的私有临时副本里跑 `mvn -o test`，没有改动 8010 正在使用的 `target/classes`）：
  - 改前基线 637 项，1 项失败：既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel`。
  - 改后 639 项，仍只有这 1 项失败。
  - 删除渠道的 3 个场景从 `GeoLlmChannelServiceTest` 移到新的 `LlmChannelDeletionBusinessTest`：“被方案使用时拒绝”“没被使用才删除”改为用 H2 和真实 Mapper 验证查询条件，“渠道不存在时不查方案”仍用替身。
  - `GeoProjectInfoServiceDeleteProjectTest` 改名并移到 `application/project/ProjectDeletionBusinessTest`，原 4 个场景的断言不变，改为经真实事务代理执行；新增 2 项：最后删档案失败时前面已删的诊断数据整体回滚、三个参与方法脱离事务单独调用被拒绝。
  - 两个控制器测试的删除用例改为核对新的删除 Business，HTTP 状态码和提示的断言不变。
  - 按最终落位（控制器全放 boot、`BrowserTaskRunner` 放 platform）检查 import：主代码下层引用上层 0 处；控制器包以外没有类引用控制器。
- 未验证：8010 没有重启，运行的仍是旧代码；没有做真实服务请求。回滚和外键顺序只在 H2 验证过，不代表 MySQL；并发加锁行为没有测试。
- 注意：工作区原有的未提交改动（平台登录 Business、MCP 测试、`.test` 脚本）没有碰；配置和部署文件没有动。
- 逐方法注释审计：

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| LlmChannelDeletionBusiness#deleteChannel | 三阶段：确认存在 → 确认没有方案在用 → 删除 | 通过：只删一行、快照不受影响、两类异常 | 通过：1、2、3 编号 | 通过：检查与删除同一事务、不悄悄改方案 | 通过 |
| GeoDiagnosisPlanService#countPlansUsingChannel | 单阶段：统计引用该渠道的方案 | 通过：参数、返回 0 的含义、快照不算使用 | 不适用：单阶段 | 通过：行数即方案数的依据 | 通过 |
| ProjectDeletionBusiness#deleteProject | 三阶段：锁定项目 → 删诊断数据 → 删档案 | 通过：同一事务、不删哪些数据、异常 | 通过：1、2、3 编号 | 通过：诊断数据必须先删的外键原因 | 通过 |
| DiagnosisProjectDataDeleter#deleteProjectDiagnosisData | 两阶段：锁方案和任务 → 按外键顺序删除 | 通过：写哪七张表、筛选口径、回滚 | 通过：1、2 编号 | 通过：执行中的也删、后台执行器写回失败的去向、必须在调用方事务 | 通过 |
| DiagnosisProjectDataDeleter#lockPlanIds | 单阶段：加锁查方案 ID | 通过（搬移，未改） | 不适用：单阶段 | 通过：锁的目的写在方法说明 | 通过 |
| DiagnosisProjectDataDeleter#lockTaskIds | 单阶段：加锁查任务 ID | 通过（搬移，未改） | 不适用：单阶段 | 通过：两条归属路径与导出范围一致 | 通过 |
| DiagnosisProjectDataDeleter#deleteTasks | 三阶段：删报告及回答分析 → 删诊断结果 → 删任务 | 通过（搬移） | 通过：搬移后补 1、2、3 编号 | 通过：每步为什么可以删写明 | 通过 |
| DiagnosisProjectDataDeleter#deletePlans | 单阶段：先子表后方案 | 通过（搬移） | 不适用：同一目的的连续删除，补一条顺序说明 | 通过：渠道配置保留 | 通过 |
| GeoProjectInfoService#lockProject | 两阶段：加锁读取 → 不存在则拒绝 | 通过：由私有改公开，写明必须在调用方事务 | 通过：两处分段注释 | 通过：`MANDATORY` 的原因 | 通过 |
| GeoProjectInfoService#deleteProject | 单阶段：删档案行 | 通过：只写一张表、诊断数据由谁删、外键失败的后果 | 不适用：单阶段 | 通过：必须在调用方事务 | 通过 |
| MgmtLlmChannelController#deleteChannel | 单阶段：转给删除用例 | 通过（只换了调用对象）：400、404 的含义 | 不适用：单阶段 | 不适用 | 通过 |
| MgmtProjectInfoController#deleteProject | 单阶段：转给删除用例 | 通过（只换了调用对象） | 不适用：单阶段 | 不适用 | 通过 |

  类注释：`LlmChannelDeletionBusiness`、`ProjectDeletionBusiness`、`DiagnosisProjectDataDeleter` 按模板新写；`GeoLlmChannelService`、`LlmChannelBusiness`、`GeoProjectInfoService`、`MgmtLlmChannelController` 由单行改为模板；`ProjectBusiness`、`MgmtProjectInfoController`、`GeoDiagnosisPlanService` 各改了相关条目。
- 下一步：
  1. 用户决定三件事：`BrowserTaskRunner` 按建议放 platform 还是改代码；第 2 步前未提交的改动是否先提交；`deploy/` 下部署文件是否同意跟着改。
  2. 用户重启 8010 后可以手工核对两处：删除一个仍被诊断方案引用的模型，应提示方案数量且不删除；删除一个带诊断数据的项目，项目和诊断数据一并消失。
  3. 之后做第 2 步（拆子工程）和第 3 步（统一接口前缀），按方案文档执行。

## 当前交接：`/mcp` 来源校验改为通用规则，浏览器扩展客户端能连（2026-12-03，纯后端，未重启、未提交）

- 起因：用户在一个 MCP 客户端（用户称 WorkBuddy）里配置 `/mcp`，先 401（表里只有 8 个已吊销的回归令牌，用户随后在页面新建了 id=9），再 403。id=9 的最后使用时间已更新，说明令牌通过；查 SDK 2.2.0 字节码，`DefaultServerTransportSecurityValidator` 对带非空 Origin 且不在允许名单的请求返回 403（Host 不合格是 421），我们的名单为空。用临时监听（本机 8011，只打印安全请求头，已停）抓到客户端带 `Origin: chrome-extension://fegljpdmcelggklihkibdkbppbfgnlfa`、Chrome 158 的 User-Agent，即请求出自 Chrome 扩展。
- 用户决定（2026-12-03）：做成通用规则，不按客户端逐个配置——网页来源（http/https）和 `null` 返回 403；没带 Origin 的、浏览器扩展和应用自己协议的来源放行；不新增配置项。依据：MCP 规范要求校验 Origin、不合格返回 403，没带 Origin 的请求不拒绝；DNS 重绑定和沙箱 iframe 只能带出网页来源或 `null`。
- 改动：新增 `presentation/mcp/McpOriginValidator`（实现 SDK 的 `ServerHttpHeaderValidator`，拒绝时记 warn 带来源值）；`McpServerConfig` 改为挂它，去掉 `DefaultServerTransportSecurityValidator`，类注释同步；方案「鉴权与安全」「组成」「待确认」和验收的安全表同步。`application.yml` 未动。格式不对的值（写不成「协议://…」）也按不合格拒绝，浏览器不会发这种值。限制：发 `Origin: null` 的桌面客户端会被拒，`null` 不能放行。
- 验证：新增 `McpOriginValidatorTest` 4 项（没带、空白放行；chrome/moz 扩展、vscode-webview 放行；https、本机 http、大写协议拒绝；`null` 与格式不对拒绝）、`McpServerConfigTest` 新增“扩展来源能列出工具” 1 项，经真实 MCP 传输；MCP 相关测试全过；`mvn test` 637 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败（632 + 本次 5 项）。改前没有单独跑新测试看它失败，原问题由真实客户端的 403 复现。
- 未验证：8010（PID 20714，IntelliJ 调试器下）未重启，仍拒绝扩展来源；`mvn test` 重编译了 `target/classes`，已装配的 Bean 不受影响，重启后才生效。重启后在客户端点“刷新”应能看到 23 个工具。
- 安全事项：
  - 令牌 id=9（前缀 `cmgmt_6IiF1V`）的完整明文被用户贴进了对话，连通后建议吊销并新建，新令牌不要贴进对话。
  - 排查时一条命令过滤不严，把 `application.yml` 里后台账号、密码哈希、数据库地址、账号和密码的默认值打印进了工具输出（未在回复中复述、未使用）。`application.yml` 默认值里写着真实凭据（11-01 方案、MCP 第 1 步交接已记第 15 行注释的明文密码），是否改为不带默认值由用户决定，本次未改。
- 逐方法注释审计：

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| McpOriginValidator#validate | 两阶段：取来源 → 判定拒绝 | 通过：参数、403 异常 | 通过：1、2 分段 | 通过：没带 Origin 放行的原因、拒绝时记 warn | 通过 |
| McpOriginValidator#readOrigin | 单阶段：取第一个非空白 Origin | 通过：返回值含 null 语义 | 不适用：单阶段 | 通过：多个按第一个、与 SDK 一致 | 通过 |
| McpOriginValidator#shouldRejectOrigin | 单阶段：按 null、格式、协议判定 | 通过 | 不适用：单阶段 | 通过：null 不能放行、格式不对拒绝、按协议区分，三处各有注释 | 通过 |
| McpServerConfig#mcpServerTransport | 单阶段：装配传输 | 通过（未改） | 不适用 | 通过：挂来源校验的理由、不限 Host | 通过 |

  类注释：`McpOriginValidator` 按模板新写；`McpServerConfig`「负责」一条改为新规则。
- 下一步：用户重启 8010 后在客户端点“刷新”实测；连通后吊销 id=9 换新令牌；补提交（见下一条交接的提交状态，本次新增 `McpOriginValidator` 及其测试也未跟踪）。

## 当前交接：内容优化失败返回可读原因（2026-12-03，纯后端，用户已重启 8010，代码未提交）

- **提交与实例状态（19:50 核对）**：
  - 用户 19:40 提交 `0cab8e2 mcp doc`（MCP 方案与验收文档、本条交接、TODO、能力列表、项目记忆 `llm.md`），19:41 提交 `534f54b mcp test`（实际只含本次的 `ContentOptimizationServiceTest`、`ContentOptimizationControllerTest`）。
  - 本次的 3 个代码文件（`ContentOptimizeService`、`ContentOptimizationException`、`ContentOptimizationController`）**仍未提交**，与已提交的测试不配套：只检出 `534f54b` 时，按代码推断控制器 3 个 502 用例、服务 3 个 `IllegalArgumentException` 用例会失败（未在该提交上实跑），这 3 个文件要尽快补提交。
  - MCP 代码也未提交：22 个已暂存，`pom.xml`（SDK 依赖）未暂存，`application/login/` 及其测试、3 个 MCP 测试、`.test/` 下脚本和报告未跟踪。只提交已暂存的部分编译不过，`pom.xml` 和 `application/login/`（`PlatformLoginMcpTools` 用到）要一起提交。
  - 8010 由用户重启为 PID 20714（19:44:56 启动，在 IntelliJ 调试器下，不再是前几条交接里的命令行实例 PID 32978）。启动晚于本次改动，按 IntelliJ 先编译再运行，应已带上新行为；未在真实服务上验证。

- 起因：讨论「文章内容生成与平台适配」（已记入 [TODO.md](TODO.md)，用户确认素材源先接项目档案和诊断报告、平台版本人工逐个确认、生成不联网），第 0 步前置是内容优化失败时接口返回 500、不带原因，页面只能显示“请求失败（HTTP 500）”。用户确认按以下方案做。
- 改动：
  - `ContentOptimizeService`：4 处输入被拒（请求为空、正文为空、关键词堆砌、事实增强缺参考资料）改抛 `IllegalArgumentException`，经全局处理返回 400 带原因；模型调用失败、返回空正文仍抛 `ContentOptimizationException`。类注释按模板改写。
  - `ContentOptimizationController.optimizationFailed`：`ContentOptimizationException` → 502，按异常链分出连接失败（SSL、Connect）、超时，其余沿用服务写的原因并提示检查优先级最高的已启用渠道；不透出远端原文，记一条 warn。
  - `ContentOptimizationException` 类注释改为只表示“没拿到可用优化稿”。
  - MCP：`optimize_content` 返回给 agent 的文字不变（两类异常都在原来的分支里原样返回），只把 `McpToolSupport` 两处注释改准；`McpWriteToolsTest` 的替身异常改成 `IllegalArgumentException`。`McpToolSupport` 工作区里原有的缩进、`register` → `buildTool` 改动不是本次所做，未动。
  - 文档：能力列表「内容优化」核心类与「约束」补失败提示两类，「已知待改」删去该条；TODO 第 0 条勾掉。
- 验证：
  - 改前先跑新增的控制器测试，3 个 502 用例都以未处理的 `ContentOptimizationException` 报错（复现原问题）；400 用例改前已通过（全局处理本来就接 `IllegalArgumentException`）。
  - 改后 `ContentOptimizationControllerTest` 7 项（新增 4）、`ContentOptimizationServiceTest` 9 项（新增“正文为空”1 项，2 项断言改为 `IllegalArgumentException`）、`McpWriteToolsTest` 7 项、`ContentOptimizationBusinessTest` 1 项全过。
  - `mvn test` 全量 632 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败（与第 3 步基线 627 项相同，加本次新增 5 项）。
  - 没在真实服务上验证：改完时 8010（PID 32978）未重启；之后用户重启（见本条开头），重启后也未实测。没调用真实模型。
- 逐方法注释审计：

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| ContentOptimizeService#optimizeContent | 三阶段：校验 → 调模型并判空 → 组装结果 | 通过：@throws 分开写输入被拒、模型失败、提示词未配置 | 通过：1～3 编号 | 通过：补“空正文不能当成功保存、按模型失败处理”；引用只透传已有 | 通过 |
| ContentOptimizeService#validateOptimizationRequest | 单阶段：请求与正文非空 | 通过：补 @throws | 不适用：单阶段 | 不适用：只有非空判断，“不调用模型”写在入口 | 通过 |
| ContentOptimizeService#resolveOptimizationStrategies | 单阶段：默认策略、去重、拒绝对照策略 | 通过：补 @throws | 不适用：单阶段 | 通过：默认组合不新增事实、关键词堆砌只作对照，写在方法说明 | 通过 |
| ContentOptimizeService#validateReferenceRequirement | 单阶段：事实增强必须带参考资料 | 通过：补 @throws | 不适用：单阶段 | 通过：方法说明写明要可核验的证据输入 | 通过 |
| ContentOptimizationController#optimizationFailed | 单阶段：按异常链归类并返回 502 | 通过：参数、返回 | 不适用：单阶段 | 通过：连接、超时识别，其余沿用服务原因，不透出远端原文，统一 502 | 通过 |
| McpToolSupport#callTool | 四阶段（未变）：执行 → 业务拒绝 → 模型失败 → 其他异常 | 通过（未改） | 通过：1～4 编号，只改第 2 段注释 | 通过：第 2 段写明三类原因都是业务写死的中文 | 通过 |

  类注释：`ContentOptimizeService`、`ContentOptimizationException` 按模板改写；`ContentOptimizationController` 补「负责」「核心入口」各一条；`McpToolSupport`「负责」一条拆成两条。
- 复核：没有新增模型；异常映射留在 Controller，与项目约定一致；服务用 `IllegalArgumentException` 表达输入被拒，与制题、项目资料推荐一致。非阻塞：按异常链分类模型失败的代码现在有 4 份（项目、方案、内容优化 3 个控制器和 `McpToolSupport`），各自文案不同，暂不合并；`ContentOptimizationException` 放在 `infrastructure/common/exceptions` 却由领域服务抛出，是原有位置，未动。
- 下一步：补提交本次 3 个代码文件；需要时在页面上点一次「优化并保存」核对 400、502 提示（502 要模型真失败，可临时停用渠道触发）；TODO「文章内容生成与平台适配」第 4 条（页面开放策略和参考资料）改动小，可接着做。

## 当前交接：MCP 服务第 3 步——7 个写工具，首批共 23 个工具（2026-12-03，纯后端、无页面改动，8010 已重启为 PID 32978，未提交）

- 新增写工具：`create_project`、`save_diagnosis_plan`（不带 planId 新建、带 planId 整份覆盖）、`start_diagnosis_task`、`restart_diagnosis_task`、`create_diagnosis_report`、`continue_diagnosis_report`（`action` 三选一：REJUDGE_FAILED / REGENERATE_CONTENT / SKIP_FAILURES）、`optimize_content`。全部只调用已有 Business，现有接口、页面不改。
- 每个工具带 MCP 标注：只读工具 `readOnlyHint=true`；写工具 `readOnlyHint=false`，覆盖或清除已有数据的三个另标 `destructiveHint=true`。写工具返回的任务去掉快照、报告去掉内容；会产生模型费用的写工具在说明里写明调用次数或费用。`ContentOptimizationException` 的原因原样交给 agent。
- 验证：`mvn test` 627 项，只有既有的 `LLMStrategyRouterTest` 失败；新增 `McpWriteToolsTest` 7 项全过。8010 重启（85816 → 32978）后写工具真实回归 10 项全过（新建项目、新建并覆盖方案真实写入；其余 5 个写工具只走业务拒绝路径，日志确认 0 次模型调用），只读工具 16 项、鉴权 16 项回归全过，见 [测试报告](../.test/20261126_area_diagnosis/20261126_area_diagnosis_20261203114932-测试报告.md)。测试数据保留：项目 id=20（“MCP回归测试项目（可删除）”）、方案 id=32、令牌 id=6～8（已吊销）。
- 注意：两步之间电脑休眠数小时，旧实例休眠中数据库连接断开、后台轮询记了两条连接错误，不影响数据；关闭时两个后台线程池 30 秒内未停，随后自行退出。
- 已知缺口：`save_diagnosis_plan` 要测试渠道 ID，列出模型渠道的工具在第二批，目前只能从已有方案取。下一步：用户在页面验证令牌新建与吊销；补能力列表「MCP 工具服务」；第二批工具（模型渠道只读、建草稿等）待用户确认。

## 交接：MCP 服务第 2 步——首批只读工具共 16 个（2026-12-03，纯后端，未提交）

- 新增 15 个工具，连同 `list_projects` 共 16 个：`suggest_project_profile`；`list_diagnosis_plans`、`get_diagnosis_plan`、`generate_diagnosis_questions`、`localize_diagnosis_questions`；`list_diagnosis_tasks`、`get_diagnosis_task`、`list_diagnosis_task_results`；`list_diagnosis_reports`、`get_diagnosis_report`；`list_optimized_contents`、`get_optimized_content`、`list_publish_platforms`、`list_publish_records`；`list_platform_login_statuses`。代码在 `presentation/mcp/` 的 6 个工具类，加上新的 `application/login/PlatformBrowserLoginBusiness`。
- 相对方案的调整：导出项目不做（几 MB、迁移用）；新增 3 个列表工具供 agent 取得 ID；报告按部分读取（默认 5 个部分，真实报告约 1.3 万字，整份最大约 20 万字）；任务详情默认不带快照；发布记录列表不带正文；单条诊断结果详情不做。三个调模型的工具在说明里写明有费用、耗时长，模型失败归成固定提示。详见方案「首批工具」表下的说明和 [验收](项目迭代/全局-MCP工具服务-验收.md)「第 2 步」。
- 验证：`mvn test` 620 项，只有既有的 `LLMStrategyRouterTest` 那 1 项失败；新增 9 项全过。8010 重启后（80419 → 85816，命令同第 1 步）真实回归：只读工具 16 项、第 1 步鉴权 16 项全过，见 [测试报告](../.test/20261126_area_diagnosis/20261126_area_diagnosis_20261203024406-测试报告.md)；测试令牌 id=3、4、5 已吊销保留。三个调模型的工具没在真实服务上调用（有费用）。
- 下一步：第 3 步写工具（新建项目、保存方案、发起诊断、重跑、生成报告、继续报告、优化文章），需用户点头再做；能力列表补「MCP 工具服务」。

## 交接：MCP 服务第 1 步——令牌表、「MCP 令牌」页、`/mcp` 入口和 `list_projects`（2026-12-03，后端 + 页面 + 改库脚本，本机已改库，未提交）

- 用户决定（2026-12-03）：把后台功能做成 MCP 工具给 agent 调用；用官方 MCP Java SDK 在本服务内挂 `/mcp`（方案 B），**暂不升级 Spring Boot**、不用 Spring AI；平台登录操作不做，只开放只读的登录状态查询；只有一个管理员、共用一份数据，不分用户或租户；令牌存表，可建多个、各自吊销，**永不过期**，**只有一种令牌**（对外开放的工具都能用）；`/mcp` 链不做跨站令牌校验；建草稿工具放第二批。方案见 [全局-MCP工具服务-方案](项目迭代/全局-MCP工具服务-方案.md)，结果与逐方法审计见 [验收](项目迭代/全局-MCP工具服务-验收.md)。
- 改动：`pom.xml` 加 `mcp-core`、`mcp-json-jackson2` 2.2.0（Boot 管理下 Jackson 2.15.3、Reactor 3.6.0 实测可用）；新表 `geo_mcp_access_token`（`001_init.sql` + [改库脚本](项目迭代/全局-MCP访问令牌-改库.sql) + [服务器执行](项目迭代/全局-MCP访问令牌-服务器执行.md)，README 改库顺序第 5 步）；后端 `presentation/mcp/`（过滤链、令牌过滤器、MCP 服务配置、工具共用包装、`ProjectMcpTools`）、`MgmtMcpAccessTokenController`、`application/mcp/`、`domain/service/mcp/McpAccessTokenService`、`infrastructure/repository/GeoMcpAccessTokenRepository`（项目第一个持久化能力，命名待用户确认）；页面 `mcp-access-tokens.html/js/css`，导航「基础配置 → MCP 令牌」，12 个页面的 `navigation.js` 版本改为 `20261203-mcp1`。`AdminSecurityConfig` 未改。
- 验证：`mvn test` 611 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败（`LLMStrategyRouter.query(request, channel)` 不检查渠道停用，与本次无关，未处理）；新增 20 项全过，含两条过滤链并存与经真实 MCP 传输调用工具；前端单测 70 项全过；草稿目录的页面检查 8 项全过并看过截图。
- 运行实例（用户授权）：本机库 `colorful_geo` 已建 `geo_mcp_access_token`；原 IntelliJ 调试实例 PID 34161 已正常停止，8010 改由命令行启动（最新为第 3 步的 PID 32978），**不在 IntelliJ 调试器下**（`java -Dfile.encoding=UTF-8 -cp target/classes:<mvn 运行时依赖> org.huangry.colorful.geo.GeoBoot`，日志在会话草稿目录，重启机器或下次用 IntelliJ 启动前先停掉它）。`/mcp` 真实回归 16 项通过，见 [测试报告](../.test/20261126_area_diagnosis/20261126_area_diagnosis_20261203022525-测试报告.md)，测试令牌 id=1、2 已吊销保留。
- 用户确认 Repository 命名可以（2026-12-03）。用户提出“启动自检、少表自动创建”，方案待确认后再做。
- 未验证：管理页新建、吊销令牌（需登录，等用户在页面上点一次）；真实 agent 连接。之后补能力列表「MCP 工具服务」，再做第 2 步（其余首批只读工具）。
- 仍待用户确认：要接哪个 agent；`/mcp` 是否对公网开放（公网必须 HTTPS）；`application.yml` 第 15 行注释里有后台明文密码（11-01 方案已记），本次排查时被部分显示在工具输出里，未复述、未使用，是否删除由用户决定。

## 当前交接：全站表格不挤、界面要求写进项目记忆（2026-12-03，纯前端 + 记忆，部分已随 98afaa6 提交）

- **提交状态**：用户 01:22 的提交 98afaa6 带走了这次改动的一部分（报告视图、任务页、`components.css`、各页版本号已经调用 `AdminDom.columnClass`），但定义它的 `shared/dom.js` 和 `diagnosis-plans.css` 还没提交。只检出 98afaa6 时打开诊断报告或任务冻结配置会报 `columnClass is not a function`，`dom.js` 要尽快一起提交。

- 起因：用户截图里诊断报告「引用与内容」的「类型」列被长网址挤成一字一行，要求全系统检查列表挤压并解决，再把整个对话的界面要求落到 `.claude`。
- 改动：
  - `shared/dom.js` 新增 `AdminDom.columnClass`：有网址的列 `cell-url`（任意处断开、保底 260px），超过 16 字的 `cell-long`（换行、保底 200px），其余 `cell-short`（不换行）；样式在 `styles/components.css`。
  - 诊断报告各页签的 `table()` 改用它（原来报告里的同名逻辑删掉），报告表头不换行；报告列表的表格类名从 `report-table` 改成 `report-list-table`，免得和报告正文的表格样式串在一起。
  - 诊断任务的「本轮冻结配置」「Token 用量」多列表（`detailTable`）也按内容定类、表头不换行，「诊断问题」表的来源、意图、品牌范围、语言、地域不再被挤成两行；两列的「配置项/冻结值」表不变。
  - 诊断方案编辑器问题表的「语言」列 64 → 112px（候选表同步），放得下「英语（美国）」，编辑时输入框不再只有 52px。
  - 资源版本：`dom.js`、`components.css` 11 页改为 `20261203-column1`；`diagnosis-report-view.js`、`diagnosis-reports.css`、`diagnosis-tasks.js/.css`、`diagnosis-plans.css` 同步改版本。
- 记忆（用户这次明确要求）：`.claude/memory/modules/admin-ui.md` 新增弹窗、表格不挤、只读详情与文案符号、动效、项目智能创建五节，并按 12-01 交接把过时的「品牌船亿汇、没有 Logo、藏青金是唯一风格」改成现状（品牌「船亿」、侧栏 Logo、默认墨黑正红、品牌文字字样试用中）；`prompt-template.md` 记下智能创建提示词写死常量是唯一例外；`llm.md` 把项目资料推荐列入不联网的内部任务；`MEMORY.md` 索引补主题词。`能力列表/前端公共能力.md` 补 `shared/dom.js` 一行，弹窗约定从「已知待改」挪到「约束」并加表格约定。
- 验证：
  - 草稿目录的全站表格检查脚本（11 个列表页 + 任务明细、冻结配置、Token 用量、方案查看、方案编辑、项目信息 6 个弹窗，1024/1280/1440 三种宽度，共 51 个场景）：表头折行、短内容被挤、列宽不足 40px、输入框窄于 64px 都已没有。剩下 4 处提示是同一格上下两行的有意排法（如「发布 #10 / 优化记录 #9」），截图核对过；报告列表「状态」里的 `undefined` 是替身数据给了不存在的段名 `DONE`，真实报告只有 JUDGE、CONTENT 两段。
  - 报告 8 个页签（含地域子页签，长网址长标题样例）1280/1440 两种宽度无挤压，截图看过「引用与内容」的链接表。
  - 前端单测 69 项全过；浏览器回归 confirm-dialog、project-smart-create、http-pages、shared-pages、diagnosis-lifecycle、markdown-view、markdown-math、navigation-layout、项目导入导出冒烟全过，无脚本报错。
  - `python3 .claude/scripts/check_context.py` 0 错误，检查器用例 13 项通过。
- 没验证的：真实数据下的报告和任务页（只用了替身数据）；导出网页没单独打开看，导出会带上页面全部样式规则，新类在 `components.css` 里应一并带走。

## 当前交接：全站弹窗统一主题横幅、确认框换成站内样式（2026-12-03，纯前端，未提交）

- 用户要求：其他弹窗也加「查看信息」那种主题横幅，整体一个色调；删除这类确认框也美化。选了「深色主题横幅」和「8 处确认框全换」。
- 横幅：`styles/components.css` 新增 `.dialog-banner`（深色底、`.dialog-kicker` 主题色小字写模块名、白色标题、浅色说明，横幅里的按钮改浅色描边、主按钮白底），各弹窗标题栏只加类名和一行小字，不改结构；普通弹窗与浏览器登录弹窗的标题栏用负外边距铺满。覆盖：浏览器登录、诊断方案编辑器、内容优化 3 个、发布记录详情、诊断任务 4 个、诊断报告的生成/证据/回答 3 个、模型配置、项目创建，以及脚本创建的人工接管窗口和导出报告里的「看回答」。诊断报告详情的标题栏不加（正文已有深色报告抬头，免得叠两条深色带）；项目「查看信息」原本就是同款横幅。深色配色在 `theme-preview.css` 用 `--dark-band`，横幅主按钮用配色按钮色。方案编辑器原有白底标题栏优先级相同，底色规则写成 `dialog .dialog-banner.dialog-banner` 压过它。
- 确认框：`shared/dialog.js` 新增 `AdminDialogs.confirm({kicker,title,message,confirmText,cancelText,destructive})`，返回 Promise；顶部同款横幅，删除类确认按钮 `.danger-button` 红色、默认焦点在「取消」，ESC/取消/点外面都算不确认，关闭后从页面移除；深色配色下红按钮改深色字。替换的 8 处：删除项目、删除模型渠道、删除发布记录、诊断报告重跑（`RERUN_CONFIRM` 改为对象）、提示词载入旧版本、提示词切换（取消回到原提示词）、人工接管放弃、关窗前放弃填写内容（`guardForm`）。页面脚本里已无 `window.confirm`。
- 公共关闭逻辑：`bind` 的关闭判断可以返回 Promise，ESC、浏览器取消事件、点外面一律先拦下，判断为真再关，等待期间重复操作只问一次；`guardForm.canClose` 改为异步，可注入询问替身；`models.js`、`project-smart-create.js` 的关闭按钮改为等结果再关。`dialog.js` 现在每个登录后页面都加载（人工接管在所有页面）。
- 验证：前端单测 69 项全过（`dialog.test.cjs` 按新行为重写）；新增 `.test/confirm-dialog-check.js` 4 组全过；`project-smart-create-check`、`shared-pages-check` 改为点站内确认框；7 套浏览器回归全过、无脚本报错。默认、藏青金、船亿深色三种配色下 12 种弹窗截图拼成总览图逐张看过，另看了手机宽度和深色下的确认框；内容详情、预发布两个弹窗用替身数据没打开，未截图（与新建内容优化、发布记录详情是同一结构）。
- 没验证的：真实后端数据下的各弹窗；人工接管窗口只用替身打开看过标题栏。
- 长期记忆（用户放行后再写）：`modules/admin-ui.md` 的「页面构件」可加“弹窗标题栏统一用 `dialog-banner`、确认一律用 `AdminDialogs.confirm`”。

## 当前交接：项目智能创建——只填名称和官网，模型推荐其余资料、用户点选后创建（2026-12-02，后端 + 页面，不改库，未提交）

- 用户决定（2026-12-02）：在「＋ 创建项目」旁加「智能创建」按钮，与原窗口互相独立；用默认优先级最高的已启用渠道；**不联网**（沿用“内部任务一律不联网”）；推荐出来的候选**默认全选**；可多选，不满意的用「＋ 自定义」补充；**提示词写死在代码常量里**，不进「提示词管理」、不改库（用户认为没有调整空间，是 2026-11-19“提示词都放库表维护”约定的例外）。设计见 [项目数据-智能创建-详细设计](项目迭代/项目数据-智能创建-详细设计.md)。
- 后端：新接口 `POST /projects/profile-suggestions`（`MgmtProjectInfoController.suggestProjectProfile` → `ProjectBusiness.suggestProjectProfile` → 新类 `ProjectProfileSuggestService`），只返回十个字段的候选，不写库。`ProjectBusiness` 先校验官网，再交给推荐服务。推荐服务只收 JSON 对象，逐字段去空白、去重、限条数，别名去掉项目名称本身，十个字段都空算失败；模型失败由控制器分成连接、超时、格式三类返回 502。新模型：`domain/model/ProjectProfileSuggestion`、`application/project/model/SuggestProjectProfileRequest`、`ProjectProfileSuggestionResponse`。
- 提示词：`ProjectProfileSuggestService.PROMPT_TEMPLATE`（Java 文本块），名称和官网以 JSON 字符串填进末尾的 `{{projectName}}`、`{{websiteUrl}}`，用 `PromptTemplateRenderer.render` 一次扫描填充。最初做成了「提示词管理」里的一项（枚举、`001_init.sql` 初始模板、改库脚本），按用户要求已全部撤回：`PromptTemplateKey`、`001_init.sql`、`GeoPromptTemplateServiceTest`、能力列表「提示词管理」恢复原样，改库脚本和服务器执行文档已删除。
- 页面：`projects.html` 标题右侧两个按钮「智能创建」（次要按钮）、「＋ 创建项目」；智能创建窗口的逻辑全在新文件 `project-smart-create.js`。同日用户要求改成聊天式一问一答（在“分步向导”与“聊天式”中选了聊天式，并选一次推荐全部）：先填名称官网点「继续」（回车同效），调用一次推荐后逐个提问，系统的话靠左、回答靠右带「修改」，必填三项至少选一项、其余可跳过，推荐失败可重试或自己填写，问完汇总后「创建项目」才可点，底部显示“已回答 N / 10”。对话按状态整段重画，状态写进带 name 的隐藏框供关窗确认；之后按用户要求做了过渡：每条消息带标识，只有新出现的消息播放进入动画（回答从右侧滑入，问题淡入上浮，候选依次淡入），确定后先显示「正在输入」三个点再出下一题（0.65 → 0.4 → 2026-12-03 用户觉得下一题弹得太快，改 0.8 秒，`THINKING_PAUSE`）；问题出场时框先淡入（0.35 → 0.5 秒，`--box-show`；中间试过用 SVG 描边沿外圈画框、上下两条线同时画，2026-12-03 用户要求去掉画线动画，相关代码已删），再按 0.05 秒一字打出问题（用户提议 0.2 秒，我按题长 8～22 字估算会太慢，先用 0.05 秒，`forms.css` 的 `--type-step` 一处可改），打完再出说明和候选卡片，全部用 CSS 延迟实现、不用计时器；聊天窗口填名称官网时只有内容那么高，点「继续」后用 0.6 秒平滑长到固定高度（88vh，窄屏 94vh，样式类 `chat-dialog expanded`，`EXPAND_DURATION`；前后高度由脚本量出后用内联高度过渡，结束即清除），之后对话变长时窗口不再长高、在屏幕中间上下跳，关窗重开回到小框；滚动跟随（浏览器自带的平滑滚动太快，2026-12-03 改为自己控制：0.9 秒三次缓入缓出，`SCROLL_DURATION`，新滚动取代旧的，用户自己滚动时停下），系统设置了减少动态效果时不放动画、不停顿；等待推荐时显示“{名称} 项目资料生成中”加三个跳动的点；窗口顶部说明和开场白后半句按用户要求去掉；用户回答气泡用主按钮的颜色，深色配色下在 `theme-preview.css` 里和主按钮一起改成亮色底。提交格式与原窗口一致，成功后派发 `project-created` 事件，`projects.js` 把原来创建成功后的刷新和提示抽成 `showCreatedProject` 两边共用；`projects.html` 增加加载 `shared/async.js`。候选的样式在 `styles/forms.css` 末尾（选中深色描边加勾，未选浅灰，勾的位置两种状态都占着、点选不跳动）。`forms.css` 版本改为 `20261202-chat1`，`theme-preview.css` 为 `20261202-chat1`（11 页），`projects.js` 为 `20261202-smart1`，`project-smart-create.js` 为 `20261202-chat1`。
- 12-03 用户要求只留一个创建入口：「+ 创建项目」直接打开对话式窗口，「智能创建」按钮和原来手填 12 项的创建窗口删掉（`projects.html` 的 `#project-dialog`、`projects.js` 里对应的打开、提交、关闭保护代码一并删除，`showCreatedProject` 保留给 `project-created` 事件用）；模型不可用时走“不用推荐，自己填写”。`http-pages-check` 去掉手填窗口的三项检查，创建失败时提示原因、对话保留的检查补到 `project-smart-create-check`。
- 同日（12-03）用户要求项目列表的「查看信息」也改成弹窗：原来在列表下方展开的 `#project-detail` 区块改为只读弹窗 `#project-detail-dialog`（`form-dialog` 样式，标题为项目名称，底部「关闭」，ESC/×/点外面直接关不确认），`projects.js` 的 `showDetail` 改为 `showModal`；`http-pages-check` 加了「查看信息弹窗」一项。随后用户嫌两列排版参差，先改为分组单列（圆点列表、标签），用户又嫌有 AI 味，最终改为传统后台的描述表（`DETAIL_FIELDS`，带边框的两列表格：左列浅底字段名、右列内容，多句按原样一句一行，别名竞品关键词用顿号连接，没填浅灰“未填写”），用户又嫌太普通、要加主题元素，顶部改为与诊断报告抬头同款的主题横幅（`.detail-banner`：深色底、主题色小字「项目档案」、白色大标题，细线下一排项目 ID、创建时间、官网；颜色全用配色变量，深色配色在 `theme-preview.css` 与 `.report-header` 同用 `--dark-band`）；打开时焦点放在正文上，右上角关闭按钮不再出现焦点框；描述表取消全站窄屏表格的 540px 最小宽度；样式在 `forms.css` 末尾 `.detail-*`。
- 逐方法注释审计（Java）：

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| ProjectProfileSuggestService#suggestProfile | 四阶段：校验名称 → 填提示词常量 → 调模型 → 解析整理 | 通过：参数、返回、两类异常 | 通过：1～4 编号 | 通过：默认渠道不联网是用户确认；格式不对或全空整体失败，不返回空推荐冒充成功 | 通过 |
| ProjectProfileSuggestService#createFieldLimits | 单阶段：各字段条数上限 | 通过 | 不适用：单阶段 | 不适用：无判断 | 通过 |
| ProjectProfileSuggestService#validateProjectName | 单阶段：名称必填且不超长 | 通过：返回与异常 | 不适用：单阶段 | 通过：入口注释写明不合法时不调模型 | 通过 |
| ProjectProfileSuggestService#parseSuggestion | 三阶段：解析对象 → 逐字段整理 → 全空判失败 | 通过 | 通过：1～3 编号 | 通过：别名去名称本身、全空按失败的原因 | 通过 |
| ProjectProfileSuggestService#parseJsonObject | 两阶段：去围栏 → 解析并判类型 | 通过 | 通过：两段分段注释（审计时补上） | 通过：围栏只在包住整份时去、尾随文字视为没按要求回答 | 通过 |
| ProjectProfileSuggestService#collectCandidates | 单阶段：逐条筛选去重限条数 | 通过：筛选规则写全 | 不适用：单阶段 | 通过：字段缺失给空列表、不影响其他字段的原因 | 通过 |
| ProjectProfileSuggestion 紧凑构造与 copy | 单阶段：保存不可变副本 | 通过 | 不适用 | 通过：null 视为没有候选 | 通过 |
| ProjectBusiness#suggestProjectProfile | 三阶段：校验官网 → 交给推荐服务 → 转接口输出 | 通过：参数、返回、两类异常 | 通过：1～3 编号 | 通过：官网不合法时不调模型、名称由推荐服务校验 | 通过 |
| ProjectBusiness#toSuggestionResponse | 单阶段：显式转换 | 通过 | 不适用 | 不适用 | 通过 |
| MgmtProjectInfoController#suggestProjectProfile | 单阶段：调用并记录完成 | 通过：业务资料不进日志 | 不适用 | 不适用 | 通过 |
| MgmtProjectInfoController#suggestionFailed | 单阶段：按异常链归类 | 通过 | 不适用 | 通过：三类原因、其余（含没有可用渠道）用通用提示、统一 502、不透出原文 | 通过 |

  两个改动到的类（`ProjectBusiness`、`MgmtProjectInfoController`）的类注释按模板改写；新类按模板写，提示词常量的例外写在推荐服务的类注释「约束」里。
- 验证：
  - Java：`ProjectProfileSuggestServiceTest`（新，6 项：默认渠道不联网、名称官网按 JSON 写入且提示词里不剩未填的变量、逐字段整理、条数上限、非对象拒绝、全空拒绝、名称不合法不调模型）、`ProjectBusinessTest`（新增 1 项）、`ProjectControllerTest`（新增 1 项：200、格式错 502），连同提示词管理、制题、项目删除和导入导出相关共 9 组 50 项全过（JDK 17，IDEA 自带 Maven，离线；改成常量后重跑）。
  - 页面：新增 `.test/project-smart-create-check.js`，改成聊天式后重写，9 组检查全过（接口替身）；`http-pages-check`（改为在创建窗口内找输入框，否则会同时找到智能窗口的同名输入框）、`navigation-layout-check`、`shared-pages-check`、`diagnosis-lifecycle-check` 照常全过；前端单测 68 项全过；截图看过开场、推荐中、逐个提问、汇总、390 宽、船亿深色，无横向溢出、无脚本报错（390 宽时「修改」原来会折成两行，已改为不换行）。
  - 文档链接检查 0 失效。
- 没验证的：
  - 真实模型的推荐效果和耗时（会产生费用，需用户同意或自己试）。
  - 运行中的 8010（IntelliJ 调试模式启动）：页面文件已由编辑器同步，按钮能看到，但后端还是旧的，点「智能推荐」返回 405（用户截图）。在 IntelliJ 里重启后即可用，不需要改库。
- 长期记忆待用户放行后更新：`modules/prompt-template.md` 的“库是唯一来源，代码里不留默认文字”要加上本例外（项目档案智能推荐的提示词写在代码常量）；`modules/llm.md` 不联网的内部任务清单可加上项目档案智能推荐。

## 交接：弹窗打开时右上角 × 不再出现浏览器聚焦框（2026-12-03，纯前端，未提交）

- 用户反馈（截图：内容优化记录「新建优化」）：弹窗右上角 × 上有个框，难看，要求全项目检查。
- 原因（本机 Chrome 实测复现）：`showModal()` 把焦点交给窗口里第一个能聚焦的元素（× 或「关闭」「返回报告」）；上一次操作是键盘时（如按 ESC 关过一次窗口、键盘打开），浏览器在它上面画默认聚焦框，鼠标点开也一样。
- 改法：打开时焦点不落到按钮上。需要填写的窗口落到第一个可填的输入框（新建内容优化 `autofocus` 在标题框；模型窗口 `models.js` 在 `showModal` 后聚焦，新增落渠道编码、编辑落渠道名称，与项目创建窗口一致）；查看、确认类窗口落到标题（`h2` 加 `tabindex="-1" autofocus`），`components.css` 新增 `dialog h2[tabindex="-1"]:focus { outline: none; }`，按 Tab 仍从标题后的按钮开始、键盘用户照常能看到聚焦框。覆盖：内容详情、预发布平台确认、发布记录详情、诊断任务四个窗口、诊断报告四个窗口、平台登录窗口、诊断方案「查看」（`diagnosis-plans.js` 原来聚焦「关闭」，改为标题）、导出网页里的证据和回答弹窗（`diagnosis-report-export.js`）。项目列表两个窗口原来就聚焦名称，人工接管窗口第一个是画面区域（有自己的聚焦样式），都没改。
- 资源版本：`components.css` 11 页改为 `20261203-focus1`；`models.js`、`diagnosis-plans.js`、`diagnosis-report-export.js` 改为 `20261203-focus1`。另一会话同时在改 forms.css、project-smart-create.js（版本 `20261203-frame1`），这次没碰它们；projects.html、models.html、prompt-templates.html、project-info-import-export.html 只动了 components.css 版本那一行（models.html 另加 models.js 版本）。
- 验证：会话草稿目录的焦点检查 19 项（先按 ESC 再打开，逐个窗口确认焦点位置、标题无框、Tab 能走到按钮）全过；反证：临时去掉标题框的 `autofocus`，焦点回到 × 且 `outline: auto`，与截图一致；导出网页实际下载后打开，「看证据」焦点在标题、无框，Tab 到「返回报告」；`http-pages-check`、`shared-pages-check`、`diagnosis-lifecycle-check`、`navigation-layout-check`（22 场景）、`markdown-view-check`、`project-smart-create-check` 全过，无脚本报错；前端单测 68 项全过。截图看过新建内容优化、发布记录详情。另一会话也用 18765 端口，我的检查改用 18799 端口跑。
- 没验证的：Safari；运行中的 8010 上没点过（只改静态文件，刷新即可，不用重启）。
- 没改（可另议）：用户主动按 Tab 到 × 时仍是浏览器默认聚焦框，如需统一成页面的聚焦样式可给 `.close-button:focus-visible` 加样式；诊断方案有未保存修改时关窗，会聚焦「继续编辑」按钮（有意为之，上一次是 ESC 时会出框）。

## 交接：项目创建、模型配置改为列表页上的弹窗，不再单独占菜单（2026-12-02，纯前端；连同下面的表格调整已由用户提交为 d2ddf30）

- 用户要求（2026-12-02）：项目创建不单独占菜单，改成弹窗；我推荐居中弹窗（沿用已有弹窗写法，不新做抽屉组件），用户同意，并要求模型配置一起改。
- 结果：
  - 删除 `project-create.html`、`model-config.html`（`git rm`，已暂存）；`shared/navigation.js` 去掉这两项，菜单 4 组 11 页，「项目管理」下只剩「项目列表」。旧地址收藏会打不开，不留跳转。
  - `projects.html`/`projects.js`：「＋ 创建项目」打开弹窗，字段、校验、提交内容与原页面相同；成功后关窗、清空查询回到第一页刷新并提示「项目创建成功，项目 ID：X」，失败在窗口底部提示、内容保留。
  - `models.html`/`models.js`：「＋ 新增模型」和每行「编辑」打开同一个弹窗（标题分别是「新增模型」「编辑模型配置」，编辑时渠道编码只读、密钥不回显）；先读调用策略（编辑时再读渠道），读完才能保存；关窗时取消未读完的请求并清空表单（含密钥）。新增成功清空查询回第一页，编辑成功留在当前页。
  - `shared/dialog.js`：新增 `guardForm`（关闭前比较表单内容，改过先确认「填写的内容还没有保存，确定放弃吗？」，保存中不关）；`bind` 改为在按键上处理 ESC。原因是实测 Chrome 拦下一次关闭后、用户没有其他操作时，下一次 ESC 不让拦，窗口照关，确认会失效；输入法选字中的 ESC 不处理。诊断任务、诊断报告两页也用 `bind`，行为相同（能关就关，不能关就拦），只是连按 ESC 也拦得住了。
  - `styles/forms.css`：新增 `.form-dialog` 一组样式，标题和底部按钮固定、中间表单滚动，宽 940px，600px 以下贴边；没用 `.modal`，因为它的 label 规则会改掉 `.form-field` 和勾选框的排法。
  - 资源版本：`navigation.js`、`forms.css`、`dialog.js` 及两页脚本改为 `20261202-dialog1`。
  - 测试与文档：`navigation.test.cjs` 改为 11 页；`dialog.test.cjs` 新增 ESC 按键和 `guardForm` 共 5 项；`.test/http-pages-check.js` 改为走弹窗并加关闭确认、新增窗口不带入编辑内容的检查；`.test/navigation-layout-check.js`、`layout-snapshot.js` 去掉两页；`src/test/js/README.md`、能力列表三篇（项目档案、大模型渠道、前端公共能力）同步，前端公共能力「已知待改」里两条过时的（11 个失败、README 页数不符）删掉。
- 验证：
  - `node --test src/test/js/*.test.cjs` 68 项全过。
  - 本地静态服务加接口替身，用本机 `playwright-core` 带系统 Chrome 跑：`http-pages-check` 8 项、`navigation-layout-check` 22 个场景、`diagnosis-lifecycle-check` 8 项（含 ESC 逐层关闭）、`shared-pages-check` 4 项、`markdown-view-check` 10 项全过，无脚本报错。本机没有 `playwright-cli`，运行器在会话草稿目录，没放进仓库。
  - 另测：填了内容连按 4 次 ESC（焦点在输入框里、在窗口空白处两种情况），每次都确认、选不放弃，窗口都不关；点窗口外面同样；确认放弃后关窗并清空；空表单 ESC 直接关、不确认。
  - 截图看过：两个弹窗的 1440、1280、390 宽度，船亿深色，必填提示，保存失败时窗口底部的错误提示；无横向滚动，底部按钮始终可见。
- 没验证的：真实后端上点一次创建项目、新增/编辑模型（接口与提交内容没变）。8010 在运行；`target/classes` 已由编辑器自动同步成新文件（两个旧页面也已不在），刷新即可，不用重启，但页面要登录，我没核对运行实例上的实际内容。
- 已知小问题（没改）：390 宽时右下角的「配色」按钮会压住弹窗底部按钮的一小块，其他弹窗也一样，是配色试用按钮的位置问题；编辑时只读的渠道编码看起来和可填的一样，原页面就是这样。
- 同日追加：项目列表表格改成放不下就横向滚动（用户截图里「官网／资料」被挤成一字一行、时间和「查看信息」折行）。`projects.html` 表格加 `project-table`；`forms.css` 末尾：表头和 ID、资料链接、创建时间、操作列不换行，名称列最小 220px、行业列最小 320px 可换行；`forms.css` 版本改为 `20261202-table1`。用接近真实的 4 条数据量过：表格最窄约 1080px，1440 宽放得下，1280 及以下在表格内横向滚动，表头都是一行，页面本身不横向滚动；`http-pages-check`、`navigation-layout-check` 复跑通过。只改了项目列表，其他列表页没查。
- 同日追加：其他列表页逐页检查（用户要求）。用较长的接近真实数据在 1280、1440 宽下量每列表头行数和单元格行数，再逐张看截图。
  - 有问题并已改：浏览器登录管理（检测时间、「重新登录」「检测」折行）、内容优化记录（「选择」表头一字一行，发布概览、平台草稿、时间折行）、诊断方案（「重复执行次数」表头、时间折行，「查看」「编辑」上下错开）、诊断任务列表（「查看」折成「查/看」，进度、成功/失败、时间折行）、任务详情的逐次回答（「48231 ms」「查看回答」折行）、诊断报告列表（「查看」折成两行，时间、判定进度折行）。
  - 改法统一：`styles/components.css` 新增公共类 `.nowrap-table`（表头和各列不换行；跨整行的提示 `td[colspan]` 照常换行），各表加这个类，再在各页样式里按列号把长文本列（名称、方案 / 项目、问题、平台、账号等）放开换行并给 180～260px 最小宽度；放不下时在原有的 `.table-scroll` 里横向滚动。项目列表改用同一个公共类，`forms.css` 里自己的不换行规则删掉。`styles/diagnosis.css` 加 `.panel-heading > h2` 不收缩不换行，诊断任务页的方案下拉框变宽时标题「诊断任务」不再被挤成两行（只影响直接放在标题栏里的短标题，报告详情和导出网页的标题在内层，不受影响）。
  - 提示词管理的变量表在约 360px 的侧栏里，没做横向滚动（会把说明藏到右边）：变量列保底 196px，现有最长的变量名 `{{optimizationPreference}}` 整行放得下，更长的才折行；说明列保底 140px。
  - 没问题、没改：发布记录（原来就有最小宽度和横向滚动）、数据导入导出、效果回收、模型列表。
  - 验证：改后同样数据复测，所有表头一行，短列不折行；1280 下内容优化记录、项目列表横向滚动，其余放得下；390 宽 11 页页面本身都不横向溢出；前端单测 68 项、5 套浏览器回归（http-pages、navigation-layout、shared-pages、diagnosis-lifecycle、markdown-view）全过，无脚本报错。改动的样式文件版本改为 `20261202-table2`。`target/classes` 已由编辑器同步，内容一致。
  - 测试数据里报告的阶段值是我编的（"DONE"），列表上出现了「undefined」，真实阶段只有 JUDGE、CONTENT，不是页面问题。
- 长期记忆没写成：用户同意把「新建、编辑类表单做成列表页弹窗，不单独占菜单」记入 `.claude/memory/modules/admin-ui.md`「页面构件」，但写入被权限检查拦下，待用户放行或自己加。

## 当前交接：.doc 目录整理（2026-12-02，文档 + 记忆 + Java 注释，未提交）

- 最终结构（用户确认）：`.doc/` 下 `HANDOFF.md`、`TODO.md`、`能力列表/`（系统现状）、`项目迭代/`（每次做功能的设计、验收、检查、改库步骤）、`行业标准与参考/`（外部 GEO 标准与论文 PDF，原名 `系统规范/`）。
- 项目迭代：去掉分支文件夹，平铺并按 `模块-主题-类型` 改名，规则与登记表见 [项目迭代目录](项目迭代/README.md)。用户要求以后每次做功能都放这里、按这个规范命名，已写入 `.claude/memory/project-practices.md`（`runtime-env.md`、`能力列表/提示词管理.md` 的改库位置同步）。
- 清理（用户授权“没用的清理、能整合的整合”）：删除 20 份过时文档（10 月大模型检查记录 5 份、前端分批验收与 Markdown 检查 6 份、知乎/浏览器登录早期说明 3 份、内容投放旧链路、诊断任务实施计划、功能地图、投放客户端移入验收、协作规则重构验收 2 份），判断依据是现状已写进能力列表或与代码不符；两份大模型联网资料合并为 `大模型-各厂商联网接入-参考.md`（旧 curl 示例里半截 API Key 未带过去）；功能地图的总览图移到 [能力列表首页](能力列表/README.md) 并补上提示词管理。原文都可从 Git 历史找回。
- 其他：删除 `src/main/resources/生产部署SOP.md`（只覆盖非容器部署、停在 10 月知乎试点，部署以 `deploy/README.md` 为准）；`src/main/resources/config/` 两份说明移出 jar 后因过时一并删除；4 个 PDF 进 Git，保持暂存。
- 引用：全部链接按新位置改写（HANDOFF 历史里指向已删文档的链接只留文字）；6 个浏览器发文类注释里的文档路径同步；历史交接中不是链接的旧文件名按快照保留。
- 验证：`.doc`、`.claude`、`deploy`、`src/main/resources` 全部 Markdown 链接扫描 0 失效；`check_context.py` 0 错误；除 HANDOFF 历史外搜不到旧路径和旧文件名；`mvn -o compile` 通过（Java 只改注释）。移动、删除已用 `git mv`/`git rm` 暂存；改链接的文字改动和新文件 `项目迭代/README.md` 未暂存，提交时一并加入。

## 当前交接：项目导入去掉渠道限制，当作一份数据导入（2026-12-01，后端 + 页面文案，待用户重启 8010，未提交）

- 用户决定（2026-12-01）：导入不再要求目标环境先配好渠道，也不关联目标环境的同编码渠道；不自动补建渠道。原有“按编码精确匹配、缺失一次提示、加锁”的做法删除（代码里本来就没有自动补建渠道的逻辑）。
- 现在的行为：方案的测试渠道（`planChannels`）不导入；任务、结果、报告里的每个渠道编码在导入事务内借渠道表的自增 ID（插入临时行后立即删除，渠道表不留记录），只用来区分模型，名称和模型从快照显示。代价：导入的报告不能重跑判定（提示“判定渠道已被删除”），失败回答不能重试；可以重新生成报告；继续诊断需先在方案中选择渠道。
- 改动：`ProjectInfoImportExportService`（`confirmTargetChannels` 换成 `reserveChannelIds`，不再插入方案渠道）、`ProjectInfoImportExportDao`（删除 `lockChannelCodes`，新增 `reserveChannelId`）、`ProjectInfoImportExportBusiness`（导入结果不再报方案渠道数量）、`ProjectImportResponse` 注释；导入页说明和导入中提示文案（html、js）；`.doc/项目迭代/项目数据-导入导出-验收.md`、`.doc/能力列表/项目档案与导入导出.md` 同步。导出和文件格式没变，旧文件照样能导入。
- 验证：`ProjectInfoImportExportServiceTest` 把“缺渠道拒绝”改为“一个渠道都没有也能导入，不同渠道 ID 不同、展示资料保留、渠道表不新增”，往返测试改为断言不关联目标环境的同编码渠道、导入项目能再导出再导入；导入导出与诊断方案、任务、报告相关 9 组 73 项全过（H2）。本机 MySQL 只读核对：渠道表非空无默认值的列只有借号插入时填的四列。
- 没验证的：服务未重启；真实 MySQL 上的实际导入（会写入一份项目副本，需用户同意或用户自己在页面上导一次）。
- 自增 ID 会因借号出现空隙，渠道列表里的 ID 不连续，属正常。

## 当前交接：修复项目 16 导出失败——导出查询不再让数据库排序（2026-12-01，后端，待用户重启 8010，未提交）

- 现象：数据导入导出页导出项目 16（Olight）时提示「项目数据迁移失败，请检查数据库与服务状态」。
- 原因：导出 SQL 带 `ORDER BY id`，报告表查询走文件排序，MySQL 要把整行连同 `summary` 放进排序缓冲（`sort_buffer_size` 默认 256 KiB）。项目 16 有一份报告单行约 254 KiB，加上排序开销放不下，MySQL 报 1038 `Out of sort memory`，接口统一转成上述 500 提示。复现：本机库直接执行原 SQL 报 1038；同一会话把缓冲调到 512 KiB 就成功。其余三个项目最大单行约 105 KiB，不受影响。导入只做 INSERT/DELETE 和小字段排序，不受影响。
- 改动：`ProjectInfoImportExportDao.listProjectRows` 去掉 `ORDER BY id`，取回后用新方法 `sortRowsById` 在程序内按 ID 升序排列，导出文件内容和顺序不变；归属条件和绑定值抽成 `buildProjectCondition`、`buildProjectParameters`，逻辑原样搬移；类注释改成模板格式，「说明」段记录了这个原因。数据库配置、`application.yml`、compose 都没有改。
- 验证：新测试 `ProjectInfoImportExportDaoTest.shouldSortExportRowsByIdWithoutDatabaseOrdering` 先在旧代码上失败（SQL 含 ORDER BY），修改后通过；DAO、领域服务、控制器三组导入导出测试 21 项全过。真实 MySQL：按新写法对项目 3、13、15、16 的八张表执行查询全部成功，项目 16 读取完整字段（报告约 400 KB、结果约 19 MB）在默认 256 KiB 缓冲下无报错。
- 没验证的：服务未重启，页面上的真实导出要用户重启 8010 后点一次；导出文件导入到另一环境。
- 未处理（已向用户说明，等决定）：控制器 500 日志只记异常类名，没有 SQL 错误码；导出失败也提示「导入失败的记录已回滚」，文案有误导。
- 工作区里同时有前端品牌改名的未提交改动（见下一条），不是这次的修改。

## 当前交接：品牌改名「船亿」、侧栏加 Logo、新增「船亿」配色（2026-12-01，纯前端，已在 target/classes，未提交）

- 起因：用户给了 Logo 图片（白色圆角方块上的藏青帆船），要求品牌字样去掉「汇」、左边放 Logo，并按 Logo 的颜色加一套叫「船亿」的配色。
- 结果：
  - `shared/navigation.js`：`brandName` 改成「船亿」；侧栏品牌区加一个 `brand-logo` 图形。诊断报告抬头的「出具方」取的是这个名字，所以也跟着变成「出具方：船亿」（详情窗口、导出网页、打印都是）。
  - `styles/components.css`：品牌字样的图形删掉「汇」的轮廓，宽度从 2452 收到 1685；新增 `.brand-logo`，是把用户给的图片描成的内联矢量图（描出的帆船与原图重合约 98%），颜色固定为 Logo 本身的白和藏青 `#0d2151`，不随配色变。描图脚本在草稿目录，没放进仓库。
  - `styles.css`：品牌区改成 Logo 在左（48px，跨两行）、右边上面字样（75×38）、下面平台名称；900px 以下 Logo 缩到 40px、平台名称字距收到 1px，否则侧栏放不下。
  - `styles/theme-preview.css`、`shared/theme-preview.js`：新增「船亿」配色（`chuanyi`），浅色、深色各一版，排在「原来的藏青金」后面。侧栏、按钮、标题用 Logo 的藏青；深色底上的品牌字样和选中标记用白色；浅底上的细线和标记用同一色相的亮蓝 `#3f74d9`。默认配色仍是墨黑正红，没有改。
  - `src/test/js/navigation.test.cjs`：读屏名称改成「船亿 内容运营工作台首页」，并断言 Logo 图形存在且对读屏隐藏。
- 验证：前端单测 65 项全过；本地静态服务加空接口替身，用 Chrome 截了默认（墨黑正红）、原来的藏青金、船亿浅色、船亿深色、900 宽、390 宽和配色列表展开 7 个场景，品牌区不溢出、页面不横向滚动、无脚本报错；「船亿」配色的文字对比度逐组核对过（浅色版最低的是弱化文字在浅灰底上，约 4.6）。
- 没验证的：真实数据下的页面；诊断报告抬头改名后的样子（只改了名字的取值，没看页面）；Windows；登录页（按约定不放品牌，没动）。
- 运行实例：8010 由用户启动着，5 个页面文件已复制到 `target/classes`，刷新就能看到；后端没有改动，不用重启。
- 长期记忆 `.claude/memory/modules/admin-ui.md` 里还写着「品牌是船亿汇」「没有单独的 Logo 图形」，没有改，等用户确认后再更新。
- 同日追加（试用中，等用户看效果）：侧栏的品牌名从毛笔字图形改成思源黑体文字「船亿」（`navigation.js` 渲染 `.brand-text`；`styles.css` 26px 半粗、字距 4px，颜色和毛笔字一样；`theme-preview.css` 在各配色下用 `--accent-on-dark`）。毛笔字图形 `.brand-wordmark` 没删，换回时把 `navigation.js` 里的 `element("span", "brand-text", brandName)` 改回 `decoration("brand-wordmark")`，再删掉 `.brand-text` 的两条样式，并把 `navigation.test.cjs` 的断言改回去。验证：前端单测 65 项全过；Chrome 截图看了 7 个场景，没有溢出和脚本报错；通过浏览器开发者协议核对，这两个字确实是用网站自带的思源黑体半粗画的，不是系统字体。已同步到 `target/classes`。

## 当前交接：前端重构——公共小函数、时间格式统一、长函数拆分（2026-12-01，纯前端，已在 target/classes，未提交）

- 起因：用户要求检查前端是否需要重构、本次只改前端。评估后用户确认做五项，时间统一成 `2026-12-01 09:43:00`；配色按钮不动。提问意图在方案页、报告、任务详情三套叫法不同，用户暂未决定是否统一，没改。
- 结果：
  - 新增 `shared/dom.js`（`AdminDom`：`byId`、`element`、`button`、`showMessage`），13 个登录后页面在头部同步加载；删掉各页各写一份的同类函数（导航、人工接管、提示词、方案、任务、报告三件、项目、导入导出、内容、发布）。
  - `shared/format.js` 的 `AdminFormat.dateTime` 改成 `2026-12-01 09:43:00`，全站时间都走它（原来有 `2026/1/5 …`、把 T 换空格、带微秒、原样显示 4 种）；方案、任务、提示词、项目、浏览器登录 5 页补加载 `format.js`。
  - 拆长函数：`browser-login.js` 的 `loadPlatforms`、`startLogin`，`diagnosis-plans.js` 的 `openPlan`、`questionTable`，`publications.js` 的 `createRecordRow`；方案页、任务页一行多条语句拆开。
  - `contents.js`、`publications.js`、`url-utils.js` 包进函数作用域并开严格模式，链接函数改为 `window.UrlUtils`（只给 `appendDraftEntry`、`appendWebLink`）。`browser-login.js` 的测试直接调它的全局函数，没包。
  - 修了一处显示错误：任务冻结配置里品牌范围「竞品比较」原来显示成「对比」（三种选项共用一张翻译表）。
  - 测试准备代码：Node 单测的假页面补空 Cookie（`http.js` 写请求读跨站令牌），11 项失败由此而来；`.test` 三个浏览器回归补 `/browser-takeovers`、`/content-publish/titles` 替身，生命周期检查的假定时器不接管人工接管的轮询；`markdown-view-check.js` 改为从界面点开内容和发布详情（原来调全局函数）。
- 验证：Node 单测 65 项全过（改前 64 项 53 过）；`.test` 下 7 个浏览器回归全过（改前补齐替身后也全过）；改前改后用同一套替身数据拍 14 页 24 个场景的页面结构对比，差异只有时间写法和「竞品比较」，无脚本报错；报告「导出网页」下载、抬头时间、字体嵌入、离线切页签和「看回答」弹窗正常。
- 没验证的：真实后端数据下的页面（替身数据之外）；Windows。
- 没做的：模型、提示词、项目、报告页里还有少量一行多条语句，不在这次范围；提问意图叫法统一等用户决定。
- 运行实例：8010 由用户启动着，页面文件已在 `target/classes`，刷新即可，后端没有改动不用重启。
- 同日追加：诊断报告页签去掉圈数字编号（用户觉得不专业；⓪～⑦ 不在思源黑体里，由系统字体代画，和正文对不齐）。页面和导出网页的页签只写名称；打印时每部分标题前用普通数字「1 诊断概览」～「7 地域报告」，大盘不编号；正文里提到别的页签改成「优化建议」这样的书名号写法（7 处）。代码注释和文档里的 ⓪～⑦ 是内部叫法，没改。验证：页签文字与截图、打印模式下 8 个章节标题、单测 65 项、两个按页签名找元素的浏览器回归、快照对比只有页签名变化。

## 当前交接：诊断大盘增强——要点、竞品对照、环形图、漏斗、下钻到逐题明细（2026-12-01，代码完成，后端待重启，未提交）

- 起因：用户问诊断大盘还有什么优化空间（“搞点下钻、搞点环形图”），列出 9 项后用户回复“全部都做”。设计与字段见 [详细设计第九步、接口十三](项目迭代/诊断-地域报告-详细设计.md)。
- 结果（页面，`static/admin/`）：
  - `diagnosis-report-view.js`：大盘自上而下改为 本次要点 → 被看见五张卡 → 推荐漏斗 | 声量份额环形图 → 被信任四张卡 | 被喜欢（情感环形图、卖点覆盖率）→ 品牌趋势。指标卡新增在竞品里的名次与竞品最好的数、指标名右边的历次小折线、底部可展开的各模型数、「看明细」。原来的情感占比条和两张柱状图去掉（`barChart` 已删）。② 新增「逐题明细」一段。`section()` 给每段写上 `data-section`，供跳转定位。
  - `diagnosis-reports.js`（`openReportSection`）与 `diagnosis-report-export.js`（内置脚本）：处理「看明细」，切到目标页签、选好子页签、滚到那一段；留给页签栏的高度按实际量，不写死。
  - `diagnosis-reports.css`：新增内容的样式和打印规则；删掉不再使用的柱状图、占比条样式。`history-report.html` 四个资源版本改为 `20261201-board1`。
- 结果（后端，`domain/service/diagnosis/report/content/summary/`）：`ReportDashboardSummarizer` 的品牌行加 `recommendRate`；`ReportVisibilitySummarizer` 新增 `questionVisibility`；前三的判断移到 `ReportAnswerFacts.isTop3`，大盘和逐题明细共用。不改库、不改接口地址、不调用模型。
- 逐方法注释审计（Java）：

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| ReportAnswerFacts#isTop3 | 单阶段：判断一个品牌条目是否进前三 | 通过：写明规则、参数、返回，以及大盘与 ② 共用 | 不适用 | 通过：写明判定为首推但没写排名也算，避免首推率高于前三率 | 通过 |
| ReportDashboardSummarizer#buildBrandRow | 两阶段：数出各类回答与名次 → 除以非品牌回答数并组装 | 通过：`@return` 补了 recommendRate 及其与 ① 同算法 | 通过：两段各一条分段注释（本次补上） | 通过：没有带名次的回答时平均排名留空而不是 0 | 通过 |
| ReportVisibilitySummarizer#buildVisibility | 单阶段：把五个字段拼在一起 | 通过：参数、返回的五个字段 | 不适用 | 通过：保留意见看全部问题、选择标准与顾虑只看非品牌且没提到目标的回答 | 通过 |
| ReportVisibilitySummarizer#listQuestionVisibility | 三阶段：非品牌回答按题分组 → 题内按模型成行 → 写题目信息 | 通过：用途、返回的每个字段 | 通过：1、2、3 编号 | 通过：回答全部判定失败的题不列，题数可能少于大盘的题数 | 通过 |
| ReportVisibilitySummarizer#buildQuestionChannelRow | 单阶段：一道题在一个模型上的各项次数 | 通过：逐字段说明，含 rankSum 与 rankedAnswers 为什么分开给 | 不适用 | 通过：两个诊断结果 ID 何时为 null | 通过 |
| ReportVisibilitySummarizer#findResultId | 单阶段：找一条提到或没提到目标的回答 | 通过 | 不适用 | 通过：找不到时为 null | 通过 |

  `ReportVisibilitySummarizer` 的类注释已按模板重写；`ReportSummarizer` 只改了类注释里的一处说明，没有改方法。
- 架构与差异复核：新字段都是规则统计，放在所属页签的汇总类里；同一个判断只留一处（前三）。没有新增模型、表、接口地址、配置和依赖。页面仍只用设计变量取色，环形图、漏斗、小折线都是内联 SVG 或普通元素，没有引入图表库。
- 验证（本地静态服务加接口替身，样例数据虚构；临时脚本在草稿目录，未入库）：
  - 后端单测 9 个类 81 项全过，其中 `ReportSummarizerTest` 19 项（含新增的逐题明细两项：按题按模型列出、逐题相加等于大盘合计）。
  - 大盘检查 31 项全过：要点、名次与竞品最高、小折线、各模型展开、两个环形图的块数与中间的数、漏斗五步与流失最多的一步、14 个链接逐个点过都到了对应页签的对应位置、逐题明细各分类题数与按样例数据另算的一致、看回答、切走再回来记得分类、按模型筛选、窄屏不横向溢出、导出网页断网后下钻可用、打印时不出现小折线和链接、早期报告的提示与退回。
  - 原有报告检查 22 项、「配色」按钮检查 14 项、导航布局检查 26 个场景全过；前端单测 64 项中 53 过、11 项失败，与改动前相同（都在 `http.test.cjs`、`browser-login.test.cjs`，原有问题）。
  - 截图看过：默认配色的大盘各屏、石墨青蓝深色、390 宽窄屏、点进逐题明细后、导出网页、A4 打印的前 5 页（共 17 页）。
- 验证中发现并已处理：小折线在窄卡片上压住指标名（改成和指标名同一行、放不下自动折行）；对照文字把数字单独甩到下一行（拆成两小段）；打印时被信任、被喜欢整块甩到第二页留下大片空白（纸上改成各占一行）；逐题明细的长表不能拆页导致前一页空出大半（允许按行分页，并且不印只有链接的最后一列）。
- 没验证的：真实报告上的效果（后端没重启，现有报告也都没有新字段）；Windows 上的效果；题目上百道时逐题明细的长度和导出耗时；深色配色只看了石墨青蓝一套的大盘。
- 上线与使用要知道的：
  - 后端要重启才有新字段。8010 是用户 2026-12-01 00:53 启动的，三个汇总类是当天 09:43 改的，所以运行中的还是旧逻辑；页面文件已同步到 `target/classes`，刷新就能看到新排版。
  - 已有报告要点「重新生成报告内容」才有漏斗和逐题明细，其余新内容不用。重新生成会整段重做第 2 段，建议和地域策略会再调用模型重写一遍，原文字被替换。
  - 导出网页时逐题明细每道题多读一条回答原文，题多的报告导出会慢一些、文件大一些（样例 40 题时 3.14MB → 3.17MB，样例回答很短，真实回答会更大）。
- 已知的小处：一道题归哪一类按“最好的那次回答”算，问了多次、只有一次首推也归到「首推过」；打印时子页签只印当前选中的那一类（默认「全部」）。
- Git 未提交。

## 当前交接：配色预览，8 套候选配色各出浅色、深色两版（2026-11-30，临时功能，等用户选定，未提交）

- 2026-12-01 更新：用户要求默认用「墨黑正红」。现在浏览器里没记过选择时就是墨黑正红浅色版；「配色」按钮仍保留，可以换别的。第一项改名「原来的藏青金」，选它也会记下来（以前选它是删记录，现在删记录就回到默认）。改了 `shared/theme-preview.js` 和 `shared/html-export.js` 的一行注释，已同步到 `target/classes`，刷新即生效，不用重启。验证：模拟脚本 8 种记录状态全过；本地静态服务的项目列表页上，默认是正红点缀、列表选中浅色列的墨黑正红、选回藏青金后刷新仍是藏青金、无脚本报错。以前选过别的配色的浏览器仍保持原选择。登录页没接入，仍是藏青金。还没收尾：并进 `styles.css`、删除预览文件，等用户决定是否留着按钮。

- 起因：用户给了 8 张参考配色图，要每套都做出样子，并能一键切换比较。用户确认：浅色、深色两种都要；切换做在真实系统里。
- 这是临时功能，用户选定后要收尾：把选中的那组值并进 `styles.css`（必要时把 `--navy-*`、`--gold` 改成不带颜色的名字），删除 `styles/theme-preview.css`、`shared/theme-preview.js`、13 个页面里引用它们的两行，以及 `shared/html-export.js` 里沿用配色的那一行。登录页没有接入预览，选定后要单独改 `login.css`（它的弧线装饰是写死金色的内联图形）。
- 怎么用（同日按用户要求改过一次）：最初做成默认隐藏、地址加 `?theme-preview=1` 才出现的右下角面板，用户找不到入口，要求“有按钮可以一键选择整体颜色”。现在是顶栏右侧「退出」前面常驻一个「配色」按钮，点开列出 17 个选项（现在的 1 个，8 套各有浅色、深色），点哪个整站立即换成哪个；选「现在的藏青金」即恢复。所选配色只记在当前浏览器的 localStorage（键 `admin-theme-preview`），不请求接口。地址参数已取消。
- 注意：按钮现在对所有登录的人都可见，不再只有用户自己看得到。上线前要么选定配色后删掉，要么由用户决定留作正式功能。
- 结果：
  - `styles/theme-preview.css`：8 套配色（bronze 古铜金、azure 明蓝暖橙、indigo 藏蓝紫黄、graphite 石墨青蓝、mint 靛蓝薄荷、violet 炭灰亮紫、crimson 墨黑正红、coral 深灰珊瑚），各有浅色和深色（配色名加 `-dark`）两组变量，写在 `:root[data-theme=…]` 上；只换变量的值，不改变量名。另有三段共用规则：深色底上的亮色单独取值并把报告抬头的弧线改成按亮色着色；深色版里把侧栏、主按钮、选中的子页签、报告抬头的底色换成专用变量，并给弹窗指定底色；「配色」按钮和配色列表的样式。深色版只在屏幕上生效，打印时退回同一套配色的浅色变量。
  - `shared/theme-preview.js`：在页面头部同步执行，先写 `<html data-theme>` 再画页面；「配色」按钮平时在顶栏，有弹窗打开时挪到最上层弹窗的右下角（否则被弹窗挡住点不到），关闭后挪回顶栏。
  - 13 个登录后的页面在 `styles.css` 后面各加了两行引用；`shared/html-export.js` 加了一行，让导出的网页沿用页面当前所选配色。
- 取色规则：每套里的深色做侧栏、按钮、标题和报告抬头，亮色做线条和选中标记，再由它们推出页面底色、线条色和三档文字色；状态色（成功、失败、警告）各套不变。变量由草稿目录里的脚本按统一规则算出并逐组核对对比度，脚本没有放进仓库，想改某一套直接改它的变量块。
- 和参考图不完全一样的地方：
  - 明蓝暖橙那套的蓝（#36A1D4）偏亮，白字压不住，侧栏和按钮用的是加深后的 #1E7AB4；浅色版里标题色在页面底上的对比度是 4.4，低于正文要求的 4.5，但标题是大字，按大字的要求（3）是够的。
  - 炭灰亮紫那套的紫写在深灰底上看不清，深底上的品牌字样和标记用的是调浅的紫。
  - 石墨青蓝、炭灰亮紫、墨黑正红、深灰珊瑚四套的深色都是炭灰或黑，套到浅色内容区后整体相近，主要差别在点缀色。
- 验证（本地静态服务加接口替身）：「配色」按钮 14 项全过（不带参数就在顶栏、点开有 17 个选项、点选立即生效且列表不收起、点别处收起、换页面后记住、报告弹窗里可点选且列表不出屏幕、导出带所选配色且不含按钮、关闭弹窗回到顶栏、选回现在的配色后不留记录、窄屏不出屏幕）。17 个样子（现在的 1 套加 8 套浅色、8 套深色）各截了诊断任务列表和报告大盘两张，拼成总览图逐套看过，另放大看了古铜金深色的报告和藏蓝紫黄深色的列表。带深色配色的导出网页在打印版式下退回浅色，已核对。没选配色时页面只多出顶栏的「配色」按钮，其余样式规则不生效（改成常驻按钮之前核对过，那时截图与改动前逐像素一致）；前端测试、导航检查、报告检查、登录页检查的结果与换字体后相同；登录页能访问的 5 个文件里没有预览相关的引用；页面脚本里没有按“弹窗里的全部按钮”取元素的写法会误碰这个按钮。
- 没验证的：真实数据下各套的效果（要用户自己切换着看）；深色版只逐套看了列表页和报告大盘，其他页面（方案编辑窗、浏览器登录、提示词管理等）没有逐套逐页看；Windows 上的效果。
- 运行实例：8010 由用户启动着，静态文件已同步到 `target/classes`，刷新页面即可看到「配色」按钮，没有重启。
- Git 未提交。新增未跟踪文件：`styles/theme-preview.css`、`shared/theme-preview.js`。

## 当前交接：全站字体换成思源黑体（2026-11-30，代码完成，待用户看效果，服务未启动，未提交）

- 起因：用户要把项目字体换成思源黑体。评估后告知用户“只改重点”不省事（成本在字体文件，不在改几处样式），用户确认三项：大标题也换成思源黑体、导出的报告嵌入字体、登录页不换；并同意后端只给字体文件开缓存。
- 结果：
  - 字体文件：`static/admin/vendor/fonts/noto-sans-sc-5.3.1-400.woff2`、`-600.woff2`（各约 1.1MB），取自 `@fontsource/noto-sans-sc` 5.3.1（Noto Sans SC 是 Google 发行的同一套字形），SIL 开源字体许可 1.1，许可全文 `vendor/noto-sans-sc-LICENSE.txt`。实测覆盖 7946 个码位、其中汉字 7333 个；项目页面用到的 893 个非英文字符里只有 12 个不在里面（圈数字 ⓪～⑦ 和几个箭头），由系统字体显示。
  - 样式：`--font-sans` 以 `"Noto Sans SC"` 开头；`--font-serif` 和 5 处宋体标题全部去掉。字体声明写在登录后才加载的 `styles/components.css`，登录页不请求字体文件，「登录」两个字从宋体变成系统黑体。只带两个字重，样式里的 500 按常规、650 和 700 按半粗显示。
  - 导出：`shared/html-export.js` 的 `downloadPage` 改为异步，把页面字体声明里的字体文件读出来写成数据地址；读不到（含登录过期被转到登录页）时导出失败并提示。`diagnosis-report-export.js` 等它完成。导出文件从约 150KB 变成约 3.07MB。
  - 后端：新增 `infrastructure/config/web/AdminFontCacheConfig`，只对 `/admin/vendor/fonts/**` 设置 `Cache-Control: max-age=2592000, private`（30 天，只存在用户浏览器里）；没有改 `AdminSecurityConfig` 和 `application.yml`，字体目录仍要登录才能访问，其他静态文件仍不缓存。
- 逐方法注释审计（Java）：

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| infrastructure/config/web/AdminFontCacheConfig.java#addResourceHandlers | 单阶段：登记字体目录的访问地址和缓存时间（一条链式调用，同一目的） | 通过：写明功能、参数，以及为什么它生效后安全配置不再加“不缓存” | 不适用：只有一个阶段 | 通过：类注释「约束」写明只对字体目录生效、文件名带版本号、缓存只存用户浏览器及原因；「不负责」写明登录控制归 AdminSecurityConfig | 通过 |

- 架构与差异复核：只新增一个 Web 配置类，不涉及模型、事务、数据库和外部调用；没有新增放行地址。新依赖只有两个字体文件，已核对许可并保留全文。前端 `fetch` 只用于读站内静态字体文件，业务接口仍走 `AdminHttp.requestJson`。
- 验证：
  - Java（JDK 17 加 IDE 自带 Maven，离线）：`AdminFontCacheConfigTest` 3 项通过（登录后取到字体且带 30 天缓存、未登录被转到登录页、其他响应仍是 no-store），`AdminSecurityConfigTest` 8 项通过。没有跑全量 Java 测试。
  - 浏览器（本地静态服务加接口替身）：项目列表、诊断报告、提示词管理三页两个字重都是已加载状态；登录页没有字体声明、没有字体请求。报告检查增加到 22 项全过，其中新增三项：导出文件内嵌两个字体且不再引用站内字体地址、文件约 3.05MB、断网打开两个字重都已加载。打印出的 PDF 第 1 页内嵌的是 Noto Sans SC 的常规和半粗，样例报告 15 页。
  - 回归：前端测试 64 项中 53 通过、11 失败，失败项与改版前逐项相同；导航检查 26 个场景通过；14 个页面和 13 个弹窗场景无脚本报错。
- 没验证的：真实服务上字体的缓存响应头（8010 没在运行，Java 改动要重启才生效，只有上面的 MockMvc 测试作证）；Windows 上的显示效果；真实数据下的页面；真实后端上的导出（字体读取走的是登录后的会话，本地静态服务没有登录这一层）。
- 运行实例：8010 当前没有运行。静态文件和编译出的配置类都已在 `target/classes`，用户下次启动服务即生效。
- 项目记忆：`.claude/memory/modules/admin-ui.md` 的「字体」一节已按这次决定更新，结构检查 0 个错误。
- Git 未提交。新增未跟踪文件：两个字体文件、一个许可文件、`AdminFontCacheConfig` 及其测试；另有上一条交接里的 `admin-ui.md` 和 `zhi-mang-xing-LICENSE.txt`。

## 当前交接：全站界面改版四批全部完成，含侧栏品牌字样与报告出具方（2026-11-26 至 27，代码完成，待用户看效果，未提交）

- 起因：用户要让制造业老板在演示、自己登录、收到导出报告三种场景下都觉得专业。用户确认：风格为藏青 + 香槟金 + 暖白；平台名称统一叫「内容运营工作台」；Logo 先占位；登录页先不放品牌；分四批做（1 定调、2 报告、3 登录页、4 其余页面样式），每批做完给用户看。只改前端静态文件，不动类名、页面地址、接口、后端、安全配置和数据库，不引框架、字体和第三方库。
- 第 1 批结果：
  - `styles.css` 顶部新增全站设计变量（颜色、字号、圆角、阴影），外壳、表格、卡片、状态标签改用变量；`styles/components.css`、`styles/forms.css`、`styles/diagnosis.css` 同步改用变量。正文 14px，最小 12px；圆角只有 4px、6px 两档；页面大标题和平台名称用系统宋体。
  - 金色只用在：平台名称下的分隔线、Logo 占位、当前分组图标、当前页面左侧金线、页面标题上方短线。金色文字只放在藏青底上，白底上需要金色文字时用 `--gold-deep`。
  - `shared/navigation.js`：平台名称改为「内容运营工作台」（只在 `platformName` 定义一处）；分组图标改为样式里按 `data-icon` 画的线性图标（自绘，无第三方来源）；Logo 占位在 `.brand-mark` 两条样式规则里，拿到正式 Logo 后替换。
  - 14 个页面：标题后缀改为「内容运营工作台」，去掉英文小标题，公共样式和导航脚本的版本号统一为 `20261126-navy1`。
- 实施中自行定的几处，用户还没看过：去掉了顶栏右侧的「管理平台」和侧栏底部的文字（平台名称只在侧栏顶部出现一次）；子菜单不带图标；主按钮在各页面统一成一种（原来普通页面和诊断页面各一套）；表格行内操作统一为不带边框的文字链接；窄屏下列表表格最小宽度 760px 并横向滚动（原来诊断页面一列会被挤成一字一行，改前截图可见）；发布记录页的删除保持红色，选择器改为 `.text-button.delete-button`。
- 验证：`node --test src/test/js/*.test.cjs` 64 项中 53 通过、11 失败，失败项与改动前逐项相同（`http.test.cjs` 2 项、`browser-login.test.cjs` 9 项，改动前已失败，未处理），导航 14 项全过；`.test/navigation-layout-check.js` 13 页 × 两种宽度共 26 个场景通过，无脚本报错和资源加载失败（该脚本原先写死 11 个菜单项并假定菜单文字前有一个图标字符，已按现状更新）；14 个页面加 3 个弹窗用样例数据截图逐张看过；20 组文字与背景的对比度都不低于 4.5，金色在白底上只有 2.66，只作装饰。
- 第 2 批结果（用户看了第 1 批后说「继续」）：
  - 报告抬头：藏青底的一块，写项目名（宋体大字）、方案、诊断任务、完成时间、判定模型、报告语言，右下角几道金色弧线是内联 SVG 装饰。由 `DiagnosisReportView.buildReportHeader` 生成，详情窗口和导出网页共用，导出时多一项导出时间；只用详情接口已有的字段。原来的一行说明 `buildReportNote` 已删除，详情窗口标题下只剩状态（`buildReportStatusText`）。
  - 详情窗口：接近全屏、高度固定；正文暖白底，各段内容是白色卡片；页签栏滚动时停在顶部，当前页签用金色下划线。
  - 大盘：三段标题统一为宋体加左侧金线，不再用蓝绿黄三色标签；图上目标用藏青、竞品用低饱和色、不分品牌的柱子用暖灰。图的颜色和字号不再写在脚本里：网格、坐标、柱子按类名由 `diagnosis-reports.css` 定，各条线引用 `styles.css` 的 `--chart-*` 变量，画图时写进元素的 style。
  - 导出网页：自动带上以上全部样式。新增打印版式（另存为 PDF）：页签栏不出现，8 个页签依次排开，每部分另起一页并用页签名当标题；「看证据」「看回答」和小问号不打印。页签名由导出脚本记在 `data-export-title` 上。
  - 回答正文样式 `markdown-view.css` 的颜色也换成了变量，因为回答弹窗会随报告导出。
- 第 2 批顺带修掉的一个原有问题：大盘「品牌趋势」右上角的指标切换（提及率 / 首推率 / 前三率 / 平均排名）点不动，被标题盖住了。用已提交的版本对照过，改版前就这样（标题为了给小问号定位设成了 relative）；给指标切换也加了 relative 后可点。
- 第 2 批验证：用一份虚构但结构完整的报告数据（接口替身），检查 17 项全过：抬头、8 个页签、子页签切换、图上颜色取自变量、窄屏无横向溢出、导出文件名、导出网页无外链和按钮、断网打开后页签和地域子页签可切换、证据弹窗可开、打印时 8 个页签全部排开且不出现页签栏和查看入口、生成 PDF（17 页）。暂停在第 2 段、判定进行中两种状态各截图看过。前端测试、导航检查结果与第 1 批相同。
- 既有脚本 `.test/diagnosis-lifecycle-check.js` 现在不能当回归用：它没有给全站人工接管的轮询接口 `/browser-takeovers` 做替身；在草稿副本里补上后仍报「关闭后轮询未清理」，原因是人工接管每 3 秒的轮询被它当成了没清掉的报告轮询。已提交的版本和当前工作区结果相同，与这次改版无关，仓库里的脚本没有改。
- 侧栏品牌字样（用户看了第 2 批后提出，给了草书参考图）：侧栏品牌区改成左边 Logo 占位、右边上面是金色草书「船亿汇」、下面是「内容运营工作台」。
  - 字形取自开源字体“刘建毛草”（Liu Jian Mao Cao，SIL 开源字体许可 1.1，可商用，2026-11-26 取自 google/fonts 仓库），只取了三个字的轮廓画成一个约 8KB 的内联 SVG，网站不加载字体文件；许可全文存为 `vendor/liu-jian-mao-cao-LICENSE.txt`。和字体原样并排截图核对过，一致。
  - 这款字体把「亿」「汇」写成繁体草书的样子（億、滙），和用户给的草书参考是一路，但不少人认不出这两个字；已告知用户，备选是同为开源许可的“志莽行书”（行草、简体、好认），未采用。
  - 图形放在登录后才加载的 `styles/components.css`（`.brand-wordmark`），品牌名文字只在 `shared/navigation.js`（给读屏用）。登录页能访问的 `styles.css`、`login.*`、`shared/http.js` 里核对过没有品牌名和品牌图形，符合「登录页先不放品牌」。
  - 验证：导航测试 14 项全过（新增一条：品牌字样是装饰图形、品牌名写在链接名称里）；导航浏览器检查 26 个场景通过；14 个页面无脚本报错；桌面和窄屏放大截图看过。`styles.css`、`components.css`、`navigation.js` 的版本号改为 `20261126-navy3`。
- 第 3 批结果（登录页，用户说「继续」）：只改了 `login.css` 和 `login.html` 里它的版本号（`20261126-navy4`），页面结构、文字和 `login.js` 没动。背景是藏青由中间向四周略微加深，右下和左上各有几道内联的金色弧线；卡片白底、顶边一道金线，标题用宋体，按钮是藏青实底。按用户决定不出现品牌和产品名。
- 第 3 批验证：默认、密码错误、已退出、输入框聚焦、窄屏五种情况截图看过；页面上的文字只有「登录、用户名、密码」和提示语；登录页只请求了放行清单里的 5 个文件；这 5 个文件里没有品牌名和平台名称；窄屏无横向溢出、无脚本报错。运行实例上的 `login.css` 用未登录请求核对过，已是新内容。前端测试、导航检查结果与前几批相同。没有实际提交登录表单（没有凭据）。
- 第 4 批结果（收尾，用户说「继续」）：8 个页面自有样式文件（`browser-login.css`、`contents.css`、`diagnosis-plans.css`、`diagnosis-tasks.css`、`models.css`、`project-info-import-export.css`、`prompt-templates.css`、`publications.css`）里写死的颜色、字号、圆角全部换成设计变量，选择器和布局没动，版本号统一为 `20261126-navy5`。顺带改的几处：浏览器登录页自己的一套蓝色按钮改成全站的白底描边按钮，当前选中的登录方式是藏青实底；方案编辑窗里输入框和下拉框原来跟着标签一起加粗，改回正常字重；浏览器登录列表首尾两列和标题对齐。
- 收尾清理：没用到的 `--gold-deep` 已删（白底上不用金色文字）；两处相同的浮层阴影收成 `--shadow-popover`。
- 全站现状：样式文件里的颜色值从 165 种降到 30 种，全部定义在 `styles.css` 顶部，其余样式文件和脚本里没有写死的颜色；圆角除 2px 的条形和 50% 的圆以外只有两档变量；正文和辅助文字的字号都走变量，标题、大数字和回答正文里各级标题还有 26 处直接写数值（13 种）。
- 第 4 批验证：方案编辑窗、任务详情、浏览器登录列表和弹窗、内容详情、预发布、发布记录和详情、提示词管理、数据导入导出、模型列表共 13 个场景用虚构数据截图逐张看过，无脚本报错。四批合在一起的最终回归：前端测试 64 项中 53 通过、11 失败，失败项与改动前逐项相同；导航检查 26 个场景通过；14 个页面无脚本报错和资源加载失败；报告检查 17 项全过；登录页只请求未登录可访问的文件；全部自有脚本语法检查通过；页面引用的样式和脚本文件都存在。
- 打印分页补查（2026-11-27）：把导出的样例报告按 A4 逐页打印成 PDF 再转成图片看过。发现纸面比屏幕窄，大盘落到了窄屏的单列排法：卡片两列、对比图撑满整页并被单独推到下一页、有标题留在页尾。已在打印样式里修正：大盘恢复多列并压紧，抬头略收，标题和内容不分页，对比图按原始大小居中，「① 诊断概览」紧接大盘不另起一页。修正后第 1 页是抬头加全部指标卡加趋势图的一页摘要，样例报告从 17 页减到 16 页；其余章节仍是每章另起一页。分页只用这一份样例数据看过，真实报告内容更长，分页位置会不同。
- 同日另收掉三处字号（回答正文、回答里的小标题、方案编辑窗的分区标题改用变量）；仍直接写数值的字号是各处标题和大数字（15、18、22～30px 等）以及图表里按图形坐标算的字号，没有再动。
- 2026-11-27 用户定下四项，均已完成：
  1. 品牌字样换成行草：改用开源字体“志莽行书”（SIL 开源字体许可 1.1）的轮廓，简体写法，三个字都好认；许可全文换为 `vendor/zhi-mang-xing-LICENSE.txt`，原来“刘建毛草”的许可文件已删。上面「侧栏品牌字样」一条里的草书做法已被这一条取代。
  2. 去掉侧栏的 Logo 占位方框：品牌区只剩上面的字样和下面的「内容运营工作台」，`.brand-mark`、`.brand-text` 的样式和节点都删了。
  3. 报告抬头加「出具方：船亿汇」：品牌名由 `shared/navigation.js` 通过 `AdminNavigation.brandName` 提供，`buildReportHeader` 取用，详情窗口、导出网页和打印都带上。
  4. 界面约定写进项目记忆：新增 `.claude/memory/modules/admin-ui.md` 并登记到记忆索引，诊断模块记忆里加了一行指向它。`python3 .claude/scripts/check_context.py` 0 个错误，检查器自带的 13 个用例通过。
- 这一轮的验证：导航测试 14 项全过；报告检查增加到 19 项（多了详情窗口和导出网页抬头里有出具方两项），全过；其余回归与前面相同；未登录可访问的 5 个文件里仍没有品牌名和品牌图形。相关样式和脚本的版本号改为 `20261127-navy6`。
- 更正：之前在代码注释和本交接里写过「SVG 的颜色变量要写在 style 里才生效」，实测当前 Chrome 里写在 fill 属性里同样生效，这句已从注释和交接里改掉；代码仍把颜色写在 style 里，行为没有变化。
- 没验证的：Windows 上宋体的实际效果（本机是 macOS）；真实数据下的页面（我没有登录凭据，截图用的是接口替身）；没有实际提交登录表单；没有在真实后端上点过保存、发布、登录平台等会写数据的操作（这次只改样式和少量展示脚本，没碰这些逻辑）。
- 运行实例：8010 由用户在 IDE 里以调试方式启动，静态文件从 `target/classes` 读取；IDE 会自动把改动同步过去，我也核对过两边一致，页面刷新即可看到，没有重启服务。
- 下一步：等用户看完整体效果后提交。仍未决定的只有一项：按账号隐藏内部菜单（提示词管理、模型配置等），需要先做多账号，见 TODO。按账号隐藏内部菜单不在这次范围内，用户尚未决定；报告要不要落款也没定。诊断模块记忆里还没写「报告抬头由 `buildReportHeader` 生成、图的颜色走设计变量」这两条，需用户同意后补。
- Git 未提交。

## 当前交接：指标说明小问号（2026-11-26，纯页面，已同步到运行目录）

- 用户要求整份报告的指标都配一句话解释，点小问号才显示；并同意把 ①–⑦ 标题下常驻的说明收进小问号、大盘的「卖点提及率」统一为「卖点覆盖率」。
- 结果：⓪ 每张指标卡和三处图表标题旁、①–⑦ 每个区块标题旁都有小问号。每个指标一句话，集中在 `diagnosis-report-view.js` 的 `metricHelps`（23 个），全报告共用；区块说明在 `sectionHelps`（26 段）。这份报告特有的情况（未计入的条数等）仍直接显示。方案见 [详细设计第八步](项目迭代/诊断-地域报告-详细设计.md)，解释清单与验证见 [验收记录第十六步](项目迭代/诊断-地域报告-验收.md)。
- 验证：无头 Chromium 41 项通过（含导出网页）；前端 Node 测试与基线相同。页面文件已同步到 `target/classes`，8010 没有重启，刷新页面即可看到；我没有登录，未在运行实例上亲眼核对。
- 运行实例（2026-11-26 19:08–19:09，用户确认后执行）：本机业务库已执行 `制题提示词写明品牌范围.sql`（两个制题提示词各新增第 2 版，旧版保留）；8010 已重启为新代码，仍是命令行启动（主类 `GeoBoot`、项目根目录、JDK 17、`target/classes` 加运行期依赖），日志 `target/geo-boot-8010.log`，上一次的日志改名为 `target/geo-boot-8010.prev.log`。启动无错误，登录页 200、未登录访问接口 401。执行前没有进行中的任务或报告。
- 生效后的状态：新校验已生效，方案 29、30、31 要先改题才能保存和发起诊断；报告 #14、#15、#16 需各自点「重新生成报告内容」才按新规则显示。
- 尚未在运行实例上验证：真实制题、保存被拦、重新生成报告 #16（接口需要登录，我没有凭据，等用户操作后可从库里核对）。
- 未提交 Git。

## 当前交接：品牌认知题、竞品比较题必须问到本项目；⑦ 计数可核对（2026-11-25，代码完成待检查，本机库与运行实例未更新）

- 起因：用户发现报告 #16 的 ⑦ 显示「正面 2」而「正面评价」为暂无。排查出两层原因：页面上计数与证据口径不同、计数点不开；方案 31 的 4 道品牌认知题、6 道竞品比较题问的全是竞品（系统生成）。方案 29、30 也有这类题。证据见 [验收记录第十五步](项目迭代/诊断-地域报告-验收.md)。
- 用户确认三项都做，均已实现，方案见 [详细设计第七步](项目迭代/诊断-地域报告-详细设计.md)：
  1. 制题：两个制题提示词写明品牌范围的定义；`validateQuestions` 新增“品牌认知题、竞品比较题必须出现项目名称或别名”，按题号一次列出。
  2. 统计（2026-11-26 按用户意见修正）：只去掉算错的，其余照旧，并在页面写明。问别的品牌的“点名题”不算品牌认知；问题里没有目标的对比题仍算对比题，只有维度胜负逐条核对文字里有没有点到目标。条数记在 `sample.offTargetBrandAnswers`、`offTargetComparisonAnswers`、`competitor.excludedDimensionResults`。
  3. ⑦：宣传状态列出计为正面、负面的回答（问题、模型、计入原因、看回答），左栏标题改为「点名问题里的正面评价 / 负面评价」。
- 用户需要知道的后果：新校验同样用在发起诊断任务上，方案 29、30、31 上线后保存和发起都会被拦，要先改题（题号可用服务器执行文档第 1 步的查询列出）；报告 #14、#15、#16 重新生成报告内容后部分数字会变，改前改后的逐项对比在验收记录里；方案 31 要拿到品牌认知数据需改题后重新诊断。
- 用户的要求（2026-11-26）：要真实的报告。落实为：真实出现过的内容不删，包括对目标不利的；没有数据显示没有数据，不显示成 0；有内容没计入时页面写明条数和原因。
- 修正经过：第一版把没问到目标的题整道排除，报告 #16 的两条“对比问题中输给竞品”会消失、推荐份额会变高。用户指出要的是真实的报告；读第 49 题原文后确认这两条是真实的（回答把团油列为独立平台的例子，说这类平台稳定性不如油企自有服务），已改为逐条核对。修正后报告 #16 的规则问题仍是 18 条、推荐份额仍是 12.5%，只去掉了 3 条把“高德对比支付宝”记成团油赢的胜负；报告 #15 去掉 55 条竞品之间的胜负和由此产生的 3 条假的“输给竞品”。
- 验证：全量 577 项仅既有 `shouldRejectDisabledExactTaskChannel` 失败；迁移脚本在本机 MySQL 临时库执行两次并与 `001_init.sql` 逐字比对；报告 #7、#15、#16 用新旧代码各算一遍逐字段对比；无头 Chromium 页面与导出网页 27 项通过。
- 本机业务库的提示词迁移和 8010 重启已于 2026-11-26 19:08–19:09 执行，见上一条交接。
- 服务器：按 [制题提示词写明品牌范围-服务器执行](项目迭代/提示词-制题写明品牌范围-服务器执行.md)，未执行。
- 未做：没有用真实模型验证新提示词；方案页「品牌认知」「竞品比较」的叫法没改；诊断模块记忆里还没写这两条新规则（品牌范围须与原文相符、统计排除），需用户同意后补。
- Git 未提交。

## 当前交接：⓪ 诊断大盘（2026-11-25，代码完成，待检查，后端未重启）

- 用户提供参考图（四张指标卡、趋势图、竞品提及份额对比），决定按它做报告首页签，面向老板和决策者。用户确认：页面不加口径说明文字；①–⑦ 不改，与大盘重复也保留；确认设计后要求开始实施。
- 结果：报告新增首页签「⓪ 诊断大盘」，一屏三段：被看见（5 张卡）、被信任（4 张卡）、被喜欢（情感占比条加 2 张卡），下面是品牌趋势（提及率 / 首推率 / 前三率 / 平均排名）和竞品提及份额对比；数字在统计步骤算出存 `summary.dashboard`（合计一份、每个模型一份），趋势与「较上次」在打开详情时现读同方案更早任务的大盘数字，随 `dashboardTrend` 返回。不改库、不调用模型。方案、口径与字段见 [详细设计第六步、接口十](项目迭代/诊断-地域报告-详细设计.md)。
- 同日第二轮：用户给了参考产品的完整大盘图，要求把可取的加上。原先按“两个子页签”做的版面改为一屏三段（参考图里那是段标题），补了前三率卡、我方内容被引用次数、官网引用率、卖点提及率、情感占比条、平均排名趋势、竞品对比的较上次；去掉了上午做的口碑趋势图。没采纳的（日期范围、分组筛选、平均提及次数、说明图标、词云）及原因见详细设计第六步。
- 实施中自行定的两处：预设竞品多时，趋势图只画目标加提及份额最高的 5 个竞品；对比图超过 6 个品牌改成横向排行，仍列出全部。
- 验证：全量 568 项仅既有 `shouldRejectDisabledExactTaskChannel` 失败；本机报告 #7、#15 的真实判定数据重算后，大盘数字与 ①③④⑤ 逐项一致；无头 Chromium 页面与导出网页 32 项通过、1 项跳过（导出网页里 ⑦ 的地域子页签切换，手头真实报告没有多个地域，未实测）。审计与明细见 [验收记录第十四步](项目迭代/诊断-地域报告-验收.md)。
- 运行实例（2026-11-25 20:08，用户授权重启）：停掉了 IDE 调试启动的旧进程，用命令行以同一主类 `GeoBoot`、项目根目录、同一 JDK 17 和 `target/classes` 加运行期依赖启动新代码，端口 8010，日志 `target/geo-boot-8010.log`；IDE 运行配置里没有环境变量和启动参数，配置全走 `application.yml` 默认值。重启前库里没有执行中的任务或报告。现在服务不在 IDE 里，也没挂调试器；要回到 IDE 需先停掉这个进程再在 IDE 里启动。
- 真实生成（20:42）：用户在页面对报告 #15 重新生成报告内容，成功；库里保存的大盘数字与 ①③④⑤ 及离线重算逐项一致，见验收记录。我没有登录凭据，页面显示未亲眼核对。其余旧报告仍需各自点「重新生成报告内容」才有大盘。
- 未做：没有在运行实例上真实生成带大盘的报告；趋势的三条查询未在真实 MySQL 上执行；本机没有同方案跨天的多次任务，真实趋势都只有一个点。
- 既有偏差未整改：报告的领域服务与 Business 直接调用 DAO，新方法沿用了现有写法。
- 子页签现在按组记忆、只处理本组（`selectSubtab`、导出脚本、`diagnosis-reports.js`）；诊断模块记忆里“页签内的子页签”一条还没写这一点，需用户同意后补。
- Git 未提交。

## 当前交接：能力列表（2026-11-22）

- 新建 [.doc/能力列表](能力列表/README.md)：一项能力一个文件（分层图、时序图、核心类、新业务接入改哪里、约束、已知待改），共 12 份，事实均对照当前代码核实；旧设计文档中已过时的内容未改写，以能力列表为准。
- 核实中新发现、待用户决定：停用的渠道仍会被诊断任务调用（旧设计要求拦截，与 `LLMStrategyRouterTest` 既有失败同源）；公开发布 `ContentPublicationService.publishDraft` 无调用方；停在“预发布中”的记录无处理入口；`ContentOptimizationException` 无异常映射。
- 顺带修正：`history-report.html` 引用 `diagnosis-reports.js` 的版本参数改为 `20261122-summary1`，避免浏览器沿用旧标签脚本。

## 当前交接：规范检查后的第一批修正（2026-11-22）

- 全项目规范检查结论见 [项目规范检查-2026-11-22](项目迭代/全局-项目规范-检查.md)。本批只做小项，未提交 Git。
- 凭据：曾修改 `application.yml` 口令默认值并取消跟踪 `deploy/.env`，用户确认管理员默认值有意保留，并已把 `application.yml`、`.gitignore`、`deploy/.env` 全部恢复原样。用户要求：`.env`、`application.yml` 等已有外部配置，未经明确要求不要修改，检查发现的问题只报告；经用户授权已写入 [项目入口「协作与授权」](../.claude/CLAUDE.md#协作与授权)，结构检查 0 错误。
- 删除 `GeoDiagnosisTaskService` 未使用的 `LLMStrategyRouter` 注入及单测设置；`ContentOptimizationController` 三个处理方法改为与 Business 同名（接口路径不变）；两类类注释改为模板。
- 全量测试 558 个，仅 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败（既有）。该测试要求停用的冻结渠道被拒绝，代码不检查，诊断模块记忆写“只有被删除才失败”，需用户决定产品规则。
- 未处理、待用户决定：`TestController` 去留；`ContentOptimizationRecordDao` 反向依赖随内容模块分层整改一起做。
- 诊断报告第 2 段子步骤“统计 ①–⑦”易被理解为 ⑥⑦ 的模型内容已提前生成（实际只算 ⑥ 规则问题与 ⑦ 地域状态和机会），用户选定改名为“统计指标、规则问题与地域机会”：页面 `diagnosis-reports.js` 与 `DiagnosisReportContentProgress.Step.SUMMARY`（拼暂停原因）同步修改，其他描述计算内容的注释仍准确未改。相关 Java 测试通过；前端 node 测试 64 个中 11 个失败，与 HEAD 一致且无用例覆盖该页面，未在浏览器中查看新标签排版。

## 当前交接：发布平台客户端移入策略包（2026-11-22）

- 用户要求只移动、不合并逻辑：16 个 `publish/browser/<平台>/XxxBrowserClient`（含无调用方的小红书客户端）与 `PublicationBrowserProperties` 原样移到 `publish/strategy/browser/`，与对应策略同包；14 个客户端测试同步移动。`publish/browser/` 已删除。中途一度误做成“把客户端逻辑合并进策略”，已整体撤回到 HEAD 后重做。
- 代码逻辑零改动：33 个相关文件去掉注释、空白和 package/import 后与 HEAD 逐一一致；客户端仍为原注入方式（9 个构造器注入未改）。按注释规则，客户端与策略类注释改为模板，客户端方法补齐入口编号、`@throws` 与决策说明，东方财富、简书 `createDraftInBrowser` 缩进对齐，审计见 验收记录。
- 测试：发布包 101 个全过、全量 558 个仅 1 个失败，均与 HEAD 干净编译基线一致；唯一失败 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 是既有问题。未启动服务，Spring 装配与真实平台行为未验证。改名由 `git mv` 进入暂存区，未提交。VSCode Java 扩展会把编辑中途的代码编进 `target/classes`，验证前需 `mvn clean`。
- 登录态读取（方案 A/B）、发布模型归属、可选平台列表、`DraftCreated` 归位等仍在 TODO「平台登录与内容投放的分层整改」。

## 当前交接：第四轮确认协作者目录与应用查询边界（2026-11-22）

- 用户确认规则协作者放 `domain/service/<业务>/`，数据仍统一归 `domain/model/`；Business 禁止互调，共同职责提取为领域能力或应用协作者，不能借协作者转发到另一 Business。正文并入 [项目分层约定](../.claude/memory/project-conventions.md#分层与数据流)，不新建重复规则文件。
- 用户选择跨能力查询严格由 Business 分别调用各领域 Service 批量读取并组装，未采纳应用层直调基础设施专用查询或跨能力联表绕过领域边界的例外。保留分页输入校验、共享模型、列表与总数同条件要求，避免逐条查询和分页后筛选破坏语义。
- 修正旧分页条款的职责表达：ORM 分页由基础设施持久化能力执行，接口分页响应由 Business 组装，避免旧“Service 使用 .last”与已确认边界冲突。本轮仅改文档，业务代码未整改，未提交 Git。

## 当前交接：第三轮确认后台分层、规则复用与接口（2026-11-22）

- 用户确认后台用例统一经过 application，由 Business 或应用执行器编排；Worker 只负责领取、调度和生命周期。写入 [项目分层约定](../.claude/memory/project-conventions.md#分层与数据流)，并替换诊断模块旧 Worker 按段业务编排条款；原状态、并发、暂停与重跑规则保留，业务代码尚未迁移。
- [通用开发规范](../.claude/rules/engineering.md) 合并共享业务规则协作者要求，禁止借其转发其他领域 Service 或承接跨 Service 编排；默认具体类，有替换或边界隔离价值才定义接口，保留已有必要契约。不新增协作者固定包路径等尚未确认要求。
- 真实回归流程不再把 Service→DAO 直通当成默认目标链路，改为按项目分层核对真实调用链。仅改文档，未提交 Git。

## 当前交接：第二轮确认服务依赖与拆分粒度（2026-11-22）

- 用户确认领域 Service 禁止互调，统一由 Business 分别调用并传递结果；项目选择写入 [项目分层约定](../.claude/memory/project-conventions.md#分层与数据流)，与领域服务调用基础设施持久化能力区分。
- [通用职责与结构规范](../.claude/rules/engineering.md#职责与结构) 明确变更：旧的“有独立目的或重复规则才抽方法”替换为每个业务阶段抽私有方法，入口呈现步骤，即使阶段短且仅用一次也执行；同一目的赋值不逐行拆分，禁止无业务目的的多层转发。保留已有阶段编号、关键决策与方法说明要求。
- 同一对象同一职责的 CRUD 先集中在一个 Service；出现独立规则、依赖或生命周期形成的职责边界再拆类，行数只作提醒。项目记忆引用通用正文，避免第二份拆分标准。
- 本轮仅改文档，未整改业务代码、变更 hook 或提交 Git。

## 当前交接：交互确认编排、持久化与事务边界（2026-11-22）

- 用户确认 Business 组织完整用例并决定跨 Service 顺序；领域 Service 处理自身业务规则，通过基础设施持久化能力访问数据库，基础设施封装 DAO 和存储映射。已更新 [项目架构约定](../.claude/memory/project-conventions.md#分层与数据流)，不复制通用模型目录表。
- 用户随后确认事务原则，已写入 [通用事务与外部调用规范](../.claude/rules/engineering.md#事务与外部调用)：单领域原子操作由领域 Service 控制，跨 Service 的纯数据库原子操作由 Business 控制；HTTP 默认在事务外，按业务决定幂等、结果核对及补偿，需要可靠恢复才使用持久化任务或 outbox。补充事务代理、同一事务参与及提交后回调的可靠性限制，项目记忆和可靠性规范只引用唯一正文。
- 仅修改架构文档，未整改业务代码或修改 hook，未提交 Git。

## 当前交接：模型目录与跨层约束归一为通用规范（2026-11-22）

- 用户确认把完整五类模型目录表和跨层要求变为通用规范，唯一正文现在在 [engineering「模型归属」](../.claude/rules/engineering.md#模型归属)；规范适用于采用 domain/application/infrastructure 分层的代码，不依赖本项目记忆才能确定目录。
- 已完整迁移目录表、转换职责、依赖方向、数据职责、Map 限制、标量及复用边界与模型迁移同步要求；五行目录表逐行一致。memory/project-conventions 移除重复正文，只记录本项目采用情况、旧决策替代、未整改状态和例外情况。
- 报文规范、公共流程、入口、记忆索引和 LLM 模块统一直接引用通用来源。历史项目章节标题保留以兼容旧链接，正文不再维护第二份规则。
- 验证：结构与文档引用、13 项既有用例及 diff 检查通过。仅改文档；未移动业务模型、改库、重启或修改检查器/hook，未提交 Git。

## 当前交接：严格模型归属与能力边界（2026-11-22）

- 用户明确要求严格执行模型归属：领域服务自有数据在 domain/model；调用基础设施时使用提供能力一侧 infrastructure/<能力>/model 的契约模型。详见 [项目模型归属](../.claude/memory/project-conventions.md#模型归属与跨层调用)，通用原则在 rules/engineering。
- 新要求替代“简单 CRUD 直接使用数据库实体”“Request→Entity→Response 直通”“LLM 数据库实体直接交策略且禁止同字段配置模型”等旧例外。必要跨层显式转换保留，持久化实体归 repository/model；不以现有 repository/entity 路径免检。
- 入参、出参、中间业务模型都按能力归属放 model，不散放在 Service/Client 旁或服务内部 DTO；基础设施契约不反向依赖上层。Map 许可限于基础设施内部临时报文，不用于逃避跨层模型契约。
- 读取入口、报文规范、大模型决策和公共流程验收已同步。结构检查、13 项既有用例、文档链接及 diff 检查通过；用户原暂存内容未改变。
- 本次只修改规范，未搬动业务类、修改数据库/运行实例或提交 Git。现有实现尚未按新规范逐项整改，不能声称代码已经符合。记录见 新模型归属要求。

## 当前交接：区分通用规范与项目记忆（2026-11-22）

- 用户纠正归档标准：项目专属业务、架构选择、已确认约定和环境属于 memory；可跨项目复用的开发规范放 rules，通用执行顺序放 workflows。此前 memory 只放环境的定义错误，已修正入口、维护说明与记忆索引。
- 五个项目专属文件已迁移：跨模块约定到 [项目约定](../.claude/memory/project-conventions.md)，四模块到 memory/modules；其中 [诊断](../.claude/memory/modules/diagnosis.md) 等四份正文去掉原 paths 头后逐字保留。具体 ORM、安全库配置、DDL 和文档位置归入 [项目工程实践](../.claude/memory/project-practices.md)。
- 已确认项目决策迁入记忆不降级，按主题必须读取并遵守；状态快照与决策区分，遇实现冲突报告差异。通用规范仍保留前次补回的 Python 硬要求和 Java 模板。
- 校验器删除旧项目约定文件名的作用域豁免；13 项回归、结构与引用检查、diff 检查通过。未改客户端 hook/权限、业务源码或数据库，Git 未提交。复核详情见 归档分类纠正。

## 当前交接：规则保留性复核与遗漏修复（2026-11-22）

- 用户担心上次精简丢失有效约束，已以 `2df0c67` 的 56 个受控文件为基线复核，记录 80 个条款组及不等价清单。文件有去向不等于要求保留，上次只报结构检查不足以证明等价。
- 已恢复 Python 专项文件、方法四段与阶段/关键片段要求，并接回入口；补回重构前回归基线、默认验证和复核、风险触发矩阵、字段语义迁移、接口兼容默认、结构约束与专项交付细节。Java 原硬规则与四模块未再改动。
- 上次已按整体方案调整的测试复用、按需前置条件、授权范围、可靠启动和安全替身等行为与旧版仍不完全一致，明确列入复核表，不宣称原样等价。
- 维护规范增加“逐条原要求→目标位置→约束强度”验收，不能再凭文件数量、行数或 hook 通过声称没有遗漏。
- 验证：结构检查 0 错误/0 长行重复候选，检查器既有 11 项回归通过，复核表本地链接和章节通过，diff 检查通过。无业务代码、检查器、hook 或权限变更；未运行外部接口、重启或改库，Git 未提交。本次未批量补旧 Python 脚本注释。

## 当前交接：协作规则整体合并与自动检查（2026-11-22）

- 用户确认整体重构 `.claude`，同步根 AGENTS、项目 memory、本机权限配置与项目级 hook；规则入口现在是 [CLAUDE.md](../.claude/CLAUDE.md)。旧角色文件和重复工作流已合并，历史交接中的旧路径仅作追溯，不再作为读取入口。
- `.claude` 从 57 文件 / 3925 行收敛为 23 文件 / 1238 行（包含新增脚本、用例和配置）；Markdown 从 56 文件 / 3879 行收敛为 19 文件 / 803 行。旧文件逐个去向与限制见 规则重构验收。
- Java 注释原 §1 至 §6 除修正内部引用外逐字保留；四个模块正文保留，提示词模块修正 ContentOptimizeService 名称，LLM 只删一句重复条款。开发/命名、可靠性、测试、文档各自维护唯一规范；公共流程、调查、真实回归分别负责执行步骤。
- 加入共用只读检查器、11 项回归用例、Claude/Codex 的 SessionStart 和 Stop 配置；专题 rules 增加 paths 限定，避免全部自动加载。校验 0 错误 / 0 长行重复候选，11 项测试与 diff 检查通过，两套配置的四个事件命令直接运行通过。
- Codex CLI 0.147.0 的 hooks 功能开关开启；新定义仍需客户端审阅信任，真实生命周期触发未验证。说明见 [维护与 hook](../.claude/maintenance.md)，不要把命令测试通过写成客户端已启用。
- 核对发现 application.yml 的默认值与“未配置密码哈希拒绝启动”要求不一致，已在规则注明；本次未改业务配置，未启动服务、改库、部署或运行业务测试。源码、数据库和旧测试状态须后续现场验证，旧失败清单不作为自动豁免。
- Git 未暂存、未提交；用户级 Codex memories 未修改。本机 settings.local.json 未受 Git 跟踪，已移除历史一次性执行白名单。

## 当前交接：content 包按子步骤拆为四个子包（2026-11-22）

- 用户反馈 `content/` 下三个包看不出做什么和顺序；确认：加 `content/package-info.java` 写顺序，`tactic/` 拆为 `advice/`（`AdvicePrompt`、`AdviceGenerator`）与 `strategy/`（`RegionStrategyPrompt`、`RegionStrategyGenerator`），四个子包对应页面四个子步骤与进度键。规则写入 `rules/modules/diagnosis.md`「代码分包」。
- 中途用户曾在 IDE 把 `content/` 改名为 `generate/` 并提交了 `content/` 布局（`b9f4fe2`），后决定改回；已用 `git mv` 搬回，路径与 HEAD 一致。曾讨论把枚举 `CONTENT` 也改为 `GENERATE`，因枚举值存在库里、需改库和迁移脚本而放弃。
- 代码：`TacticGenerator` 按子步骤拆成两个生成器，方法体逐行搬移，`isFailed` / `isSkipped` 各认各的状态；执行器注入两个生成器；子步骤进度、Business 注释、报告页注释同步。
- 验证：全量 558 项，仅既有 `shouldRejectDisabledExactTaskChannel` 失败；审计见[验收记录第十三步](项目迭代/诊断-地域报告-验收.md)。
- 运行实例：8010 未启动，未真实跑报告。Git 未提交（搬移已在索引中）。
- 补充（2026-11-22）：用户问维度归一会不会 token 过多。查本机库：提示词只送去重后的维度名，最大一份报告 1475 个、平均不到 5 字，输入不是瓶颈，风险在输出回显（416 个实测通过，上千个未验证）。已把规模边界写进 `DimensionNormalizer` 类注释「说明」段；“只输出需要合并的名称”的模板改法记入 TODO.md。规则：`comment.md` §3 加“外部调用的规模边界”一条，`comment-java.md` 1.2 的「说明」段点名规模边界并要求实测数字注明来源。
- 仍待定：`shouldRejectDisabledExactTaskChannel`；`ContentOptimizationServiceTest` 未随 `ContentOptimizeService` 改名搬包。

## 当前交接：优化建议全被丢弃时记失败（2026-11-21）

- 用户决定：优化建议与地域策略统一，模型输出校验后没有一条有效条目时记失败（第十步遗留待定项已关闭）。规则写入 `rules/modules/diagnosis.md`「诊断报告分段执行」。
- 代码：`AdvicePrompt.parseAdvice` 在发现与建议都为空时抛 `IllegalArgumentException`，`TacticGenerator.generateAdvice` 既有 catch 记为 FAILED；只有一类为空仍成功，页面显示“暂无”。页面、执行器、Service 不改。
- 验证：全量 557 项，仅既有 `shouldRejectDisabledExactTaskChannel` 失败；新增 3 项测试，`DiagnosisReportWorkerTest` 三处空建议替身改为带一条有效发现。审计见[验收记录第十二步](项目迭代/诊断-地域报告-验收.md)。
- 运行实例：8010 未启动，未真实跑报告。Git 未提交。
- 仍待定：`shouldRejectDisabledExactTaskChannel`（精确渠道入口是否检查停用）；`ContentOptimizationServiceTest` 未随 `ContentOptimizeService` 改名搬包。

## 当前交接：report 目录按两段分包（2026-11-19）

- 用户确认：`domain/service/diagnosis/report/` 改为按段分包，包名对应 `DiagnosisReportStage`：`judge/`（原 `analyze/` 的 3 个类）、`content/`（原 `dimension/`、`summary/`、`tactic/` 原样挪入，字母序仍是子步骤顺序）。取代 11-18“字母序即步骤序”的约定；规则写入 `rules/modules/diagnosis.md`「诊断报告分段执行」。
- 结果：27 个 Java 文件用 `git mv` 搬移，只改 `package` / `import` 行（另有 `DiagnosisReportWorker`、`DiagnosisReportContentProgress` 及两者测试的 import）；类名、方法、注释正文和逻辑不变。全景文档「代码分工」、详细设计的文件路径与第五步分包表已改为新路径。审计见[验收记录第十一步](项目迭代/诊断-地域报告-验收.md)。
- 验证：去掉 package/import 行后 27 个文件与搬移前逐个比对无差异；旧包名在 src 下残留 0 处；编译通过，report 下 8 个测试类加执行器、子步骤进度两个测试共 53 项全部通过；全量未重跑。
- 运行实例：8010 仍是搬移前的代码（纯分包，行为不变），下次重启自然用新布局。
- Git：重命名已进入索引（`git mv`），这些文件里提示词那轮未提交的修改原样留在新路径；未提交。

## 当前交接：TacticGenerator 与 DimensionNormalizer 注释补齐（2026-11-19）

- 结果：两个类的类注释按恢复的 comment-java 1.2 模板改写（首行说明是什么，负责 → 核心入口 → 约束 → 不负责），并补齐方法参数与返回说明、4 段阶段编号和判断处的决策说明；三处挤在一个表达式里的“组装提示词 + 调用模型”拆成两句。行为不变。
- 验证：去掉注释后的代码对比只有语句拆分；TacticGenerator、DimensionNormalizer、执行器、两个提示词类的定向测试全部通过；全量未重跑。逐方法审计见[验收记录第十步](项目迭代/诊断-地域报告-验收.md)，其中更正了第五到第八步对这两个类的审计结论。
- 规则：用户确认恢复 2026-10-12 定下的“负责 / 核心入口 / 不负责”类注释模板（2026-10-14 精简规则时被删），已写回 comment-java 1.2 并加“不得删除”保护说明；之后新增或修改的类都按它写，已有的段落式类注释不追溯修改。
- 待定：优化建议的条目全被校验丢弃时记成功（页面显示“暂无”），地域策略同样情况记失败，口径不一致；是否统一待用户决定。
- Git：未提交；工作区里还有用户正在进行的 `ContentOptimizationService → optimize/ContentOptimizeService` 重命名等改动，本次没有碰。

## 当前交接：.claude 规则整理（2026-11-19）

- 用户确认：这套 `.claude` 只服务本项目；agents 精简并删掉用不到的角色；项目约定拆出模块决策；授权修改 memory、`settings.local.json` 和根目录 AGENTS.md。
- 结果：
  - 项目约定只留跨模块约定（约 25KB → 12KB），模块决策原文移入 `rules/modules/`（diagnosis、prompt-template、llm、browser-takeover），项目约定末尾「模块设计决策」有原章节对照表；每次必读的入口内容约 30KB → 18KB。
  - 删除：支付通道规则 `channel-integration.md`；未被任何文件引用的 `ai-rules.md`（安全底线并入 CLAUDE.md，“禁止编造”并入 code-scope）；`.claude/AGENTS.md`（根目录 AGENTS.md 的旧副本）；5 个空分组文件；角色 15、17、23、25、28、29（本项目没有对应的设施或流程），30 并入 routing-policy。
  - 改成本项目做法：异常处理（ProblemDetail + 标准异常，不再写 BizException / 业务码）、接口文档模板、命名示例（取自项目真实方法名）、技术详细设计（角色、标题、落盘路径按 `.doc` 已有文档）、运行时回归（去掉 Apollo / Redis / ContextUser，改为登录会话 + XSRF 令牌；写 memory 须用户同意）、Workflow C（故障排查）与 E（Java 版重构收尾）。
  - 补上注释规则空白：只有本次没改的方法才不补注释；搬到新类的方法全量审计；一个表达式里的多个动作按动作计阶段；审计表一个方法一行、写明判定依据。
  - 21 个角色文件统一为短格式（职责 / 何时使用 / 执行 / 交付）；风险升级集中到 routing-policy；根目录 AGENTS.md 只留 Codex 入口与记忆维护说明。
  - memory：运行时环境换成本项目本机与服务器环境，去掉与规则重复的条目；`settings.local.json` 62 → 32 条，删掉其他项目条目、旧路径和一条带明文数据库密码的规则。
- 验证：本地链接、对已删文件和角色的残留引用、章节号与「章节名」引用、每个规则文件的读取入口都已脚本检查（只剩模板占位符和说明文字里的省略号）；项目约定 15 节逐字核对去向；comment-java 1.1 未改动。
- 未做：`comment-python.md` 的示例保留原样（只是格式示例）；Git 都未提交。
- 下一步：审阅 `.claude` 与 AGENTS.md 的 diff；之后的会话按新入口工作，留意有没有漏掉的读取触发条件。

## 当前交接：提示词管理（2026-11-19）

- 用户确认：
  - 提示词放进库里，在「基础配置 → 提示词管理」按步骤维护；枚举 `PromptTemplateKey` 把 key 和描述对应起来，执行时按 key 取，页面用下拉选择要编辑的提示词。
  - 另外确认三点：保留版本历史、初始内容只放在库里、变量用英文名加中文说明。规则已写入项目约定「提示词管理」。
  - 先做诊断报告的四个提示词，随后按要求把制题（生成母题、按地域改写）和内容优化（正文优化）也接进来，共七个；枚举声明顺序即页面下拉顺序，按业务流程排。
- 代码：
  - 新表 `geo_prompt_template`，每次保存新增一版。
  - `GeoPromptTemplateService` 负责读写和变量校验；`PromptTemplateRenderer` 一次扫描填变量；`/prompt-templates` 接口与 `prompt-templates.html` 页面。
  - 诊断报告：四个 `*Prompt` 类改为“模板 + 数据 → 提示词”，不访问数据库；判定提示词“点名问题附项目资料”仍由代码算好填入。
  - 执行器：判定段开始时冻结判定提示词版本（`prompt_version` 记 v + 版本号，初始模板为第 2 版、即原来的 v2），续跑沿用；重判（含判定段的重试）换最新版；第 2 段开始时读一次当前版本；提示词缺失时报告暂停并写明缺哪个。
  - 制题与内容优化：`QuestionGenerateService`、`ContentOptimizationService` 在校验之后、调用模型之前取当前版本并填变量，取值算法不变；删除写死的 `OPTIMIZATION_RULES`。提示词缺失时返回 404「提示词未配置：…」，不调用模型。
- 库：`001_init.sql` 已含建表与七段初始模板。
  - 本机库 2026-11-19 已执行 [提示词管理.sql](项目迭代/提示词-新建模板表-改库.sql)：先写入四个报告提示词，接入制题与内容优化后再执行一次补上三行，原有行未动（执行前备份了提示词表）。
  - 服务器命令见 [提示词管理-服务器执行](项目迭代/提示词-新建模板表-服务器执行.md)，已同步为七个提示词；需在“诊断报告分段执行”的改库之后、发新代码之前执行。
- 验证：
  - 全量 555 项，仅既有 `shouldRejectDisabledExactTaskChannel` 失败；前端 Node 测试 11 项既有失败不变。
  - 改造前用原代码导出七段模板和 13 组基准提示词（报告 8 组、制题 3 组、内容优化 2 组），改造后用库里模板和新代码拼出的结果逐字一致。
  - 迁移脚本在新建库、旧结构库（按手册 heredoc 执行两次）、已执行过旧版本脚本的库上分别核对通过。
  - 提示词管理页 24 项与七个提示词的 8 项、报告页 39 项无头检查全部通过。
  - 审计见 [验收记录第八步、第九步](项目迭代/诊断-地域报告-验收.md)。
- 未做：
  - 服务没有用新代码启动，也没有真实制题、优化内容、跑报告或在真实页面保存提示词。
  - Git：都未提交。
- 下一步：
  1. 用新代码启动 8010，打开「提示词管理」看七个提示词，改一处再改回，确认版本递增与回滚。
  2. 在方案页生成并按地域改写一批候选、优化一篇内容、生成一份报告，确认都正常。
  3. 服务器按顺序执行两段改库，再发新代码。

## 当前交接：诊断报告分两段执行（2026-11-19）

- 用户确认：
  - 报告分两段：「判定每条回答」和「生成报告内容」（维度归一、统计、优化建议、地域策略）。断点只设在两段之间，第 2 段失败或中断时整段重做。
  - 判定段全部判完、有失败才暂停，不因连续失败提前停。第 2 段四步跑完再看结果，有失败就先保存本次内容再暂停。
  - 暂停后可以选「重试」（只重做失败的部分）或「忽略失败继续」。已完成的报告也能重判失败的回答，或重新生成报告内容。
  - 「补全报告」删除，由重新生成报告内容代替。
  - 第 2 段只拆显示、不拆重试：页面列出四个子步骤（合并同义维度、统计、写优化建议、写地域策略）的状态与说明，执行中实时刷新。
  - 规则已写入项目约定的「诊断报告分段执行」。
- 代码分工：
  - 执行器 `DiagnosisReportWorker` 按 `stage` 从停在的段开始执行。
  - 段与状态的切换、三种用户操作的前置条件，都在 `GeoDiagnosisReportService`：`rejudgeReport`、`regenerateReportContent`、`skipReportFailures`，加上执行器用的 `updateReportStageContent`、`updateReportPaused`、`updateReportContentPaused`。重新排队锁所属任务行，所有写库都带当前状态条件。
  - 新接口：`/diagnosis-reports/{id}/rejudge`、`/regenerate-content`、`/skip-failures`。响应加 `stage`；报告内容只在已完成、或停在第 2 段暂停时返回。
  - 行为变化：没有已启用渠道、内容生成出错，由“失败”改为“暂停”；冻结的判定渠道被删除仍是失败。
  - 第 2 段子步骤进度：`presentation/task/DiagnosisReportContentProgress` 记录四步状态与说明，执行器每步前后经 `updateReportContentProgress` 保存（写库失败只记警告），完成或暂停时随结果写入，重新排队清空；写地域策略改为执行器逐个地域调用 `TacticGenerator.generateRegionStrategy` 并报 x / y；暂停原因由进度拼出；响应加 `contentProgress`。
  - 页面：两段进度（第 2 段下列出子步骤）、暂停原因与按钮，列表带当前子步骤，状态筛选加“已暂停”；资源版本 `20261119-stage2`。
  - 已删除：`DiagnosisReportSupplementBusiness`、`/supplement`、`SUMMARY_PARTS`、`missingParts`。
- 库：`geo_diagnosis_report` 加 `stage`（`JUDGE` / `CONTENT`）和 `content_progress`（JSON，可空），状态加 `PAUSED`，`001_init.sql` 已同步。
  - 本机库 2026-11-19 已执行 [诊断报告分段执行.sql](项目迭代/诊断-报告分段执行-改库.sql)：已完成的 10 份记为 CONTENT，失败的 2 份为 JUDGE，表结构与新 `001_init.sql` 一致。
  - 加 `content_progress` 后本机库又重跑了一遍脚本：只补上新列，其余步骤跳过，表结构仍与新 `001_init.sql` 一致。
  - 两次执行前都备份了两张报告表：会话临时目录 `scratchpad/backup-20261119-report-stage.sql`、`backup-20261119-report-progress.sql`，重启电脑可能被清掉。
- 验证：
  - 全量 535 项，仅既有 `shouldRejectDisabledExactTaskChannel` 失败。
  - 注意：`~/Documents/maven/apache-maven-3.6.1` 在本次会话后段被系统隐私保护拦截（连 `~/Documents` 都列不出，关闭命令沙箱也不行），后面的测试改用 IntelliJ 自带的 Maven 3.9.11（`/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn`，同一 JDK 与 `~/.m2`、离线）。
  - 前端 Node 测试结果与改动前相同：63 项中 11 项是既有失败。
  - 无头 Chrome 用模拟接口检查报告页 39 项（含子步骤的各种状态），全部通过。
  - 迁移脚本在临时库重复执行，结果一致；服务器内嵌 SQL 的写法也已跑通。
  - 逐方法审计与架构复核见 [验收记录第六、七步](项目迭代/诊断-地域报告-验收.md)；诊断报告全景已同步。
- 未做：
  - 服务没有用新代码启动（本机 8010 当前未运行），也没有真实跑一份报告。
  - 服务器库未改。
  - Git：修改都未暂存，新文件（`DiagnosisReportStage`、`DiagnosisReportContentProgress` 及其测试、迁移脚本、服务器执行步骤）未跟踪，补全的两个文件已删除；均未提交。
- 下一步：
  1. 用新代码启动 8010，打开报告页看已完成报告的按钮；有可用渠道时生成一份报告，看第 2 段子步骤实时刷新，试一次重试或忽略失败继续。
  2. 服务器先按 [诊断报告分段执行-服务器执行](项目迭代/诊断-报告分段执行-服务器执行.md) 改库，再发新代码。

## 当前交接：report 目录按步骤分包（2026-11-18）

- 用户确认：`domain/service/diagnosis/report/` 下的包按报告生成步骤排列，名字按字母顺序即步骤顺序：`analyze/` 1 判定每条回答 → `dimension/` 2 合并同义维度（原 `llm/` 改名）→ `summary/` 3 统计 ①–⑦ → `tactic/` 4-5 写优化建议与地域策略（新包）。只挪位置、拆类，逻辑不变。
- `ReportLlmAnalyzer` 拆为 `DimensionNormalizer`（归一）与 `TacticGenerator`（建议、地域策略），方法体原样搬移；后台执行器、补全报告改为分别注入；`ReportIssueSummarizer` 删掉只在注释里用的 `AdvicePrompt` import。`ReportLlmAnalyzerTest` 拆成两个，测试数 518 → 520。
- 验证：全量 520 项仅既有 `shouldRejectDisabledExactTaskChannel` 失败；报告页 JS 只改注释，语法检查通过。审计见 [验收记录第五步](项目迭代/诊断-地域报告-验收.md)；详细设计“第五步”、诊断报告全景的代码分工已同步。
- Git：7 个文件 `git mv` 记入暂存区（3 个提示词类、`ReportLlmAnalyzer` → `TacticGenerator`、3 个测试），新增的 `DimensionNormalizer` 及其测试与其余修改未暂存；未提交。服务需重启才用上新代码（本机 8010 若已启动，是改名后、拆分前的代码）。
- 下一步：诊断报告分阶段执行。待用户确认：两段（判定 ｜ 生成报告内容）还是三段；第 4、5 步失败时是暂停整份报告，还是报告照常完成、只标记失败以后单独重写；已完成报告能否重跑某段；判定连续 3 条失败立即暂停。

## 当前交接：诊断报告两表改名（2026-11-18）

- 用户确认表名规则：页面上独立管理的对象（方案、任务、报告）用短名，从属的表带所属对象前缀。只改名、不改逻辑，接口路径、页面、导出文件格式不变。
  - 表：`geo_diagnosis_task_report` → `geo_diagnosis_report`，`geo_diagnosis_task_result_analysis` → `geo_diagnosis_report_result_analysis`，11 个索引与约束名同步；`001_init.sql` 已是新定义。
  - 类前缀：`DiagnosisTaskReport` → `DiagnosisReport`，`DiagnosisTaskResultAnalysis` → `DiagnosisReportResultAnalysis`（16 个文件 `git mv`，31 个源文件替换）；用户先改名的 `GeoDiagnosisReportService`、`DiagnosisReportWorker` 字段名同步为 `geoDiagnosisReportService`；`extrateUnprocessReport` 改回 `claimNextReport`。
  - 项目约定命名线与表名规则、`诊断报告全景.md`、本分支详细设计（第四步、库表设计、阶段六、灰度第 10 步）已同步。审计与架构复核见 [验收记录第四步](项目迭代/诊断-地域报告-验收.md)。
- 验证：全量 518 项仅既有 `shouldRejectDisabledExactTaskChannel` 失败；改名脚本 [诊断报告表改名.sql](项目迭代/诊断-报告表改名-改库.sql) 在临时库按“本机真实结构 + 真实数据”和“改名前 001_init.sql”两种情况执行成功，结果与新 `001_init.sql` 的表结构完全一致。
- 本机库已执行（2026-11-18 19:10，用户先停了 8010）：执行前核对为 0 / 6 / 4，无打开的事务和表锁；两表先备份到会话临时目录 `scratchpad/backup-20261118-report-rename.sql`（报告 12 行、回答分析 652 行，重启电脑可能被清掉）。执行后只剩新表名，行数 12 / 652 不变，回答分析 → 报告 → 任务关联 652 行对上，约束与索引全是新名，两表结构与新 `001_init.sql` 完全一致；本机原来缺的按状态领取报告索引已按新名 `idx_diagnosis_report_status` 补建。
- 8010 需在 IDE 里用新代码重新启动；启动前它的 `target/classes` 已是新类。
- 操作失误与恢复：验证脚本时把含 `USE colorful_geo` 的 `001_init.sql` 导入临时库，在真实库新建了两张新名空表（19:01:51、0 行）。已核对只多这两张、无数据后删除，真实库恢复原状（7 张诊断表，报告 12 行、回答分析 652 行）；没有改动已有表和数据。
- 服务器（用户确认直接改库再重启，不必先停服务）：命令见 [诊断报告表改名-服务器执行](项目迭代/诊断-报告表改名-服务器执行.md)：整库备份 → 改库命令里用 heredoc 直接带 SQL（不传文件，上传脚本本来也不带 `.doc`）→ 重建为新代码。用户已在服务器执行整库备份（命令无报错）；第一次改库因脚本文件没传到服务器而未执行，库未改动，之后改用内嵌 SQL 的命令（已用 bash 在临时库跑通）。脚本后来补强两处，改名语句未变：开头自动核对（两张旧表、6 个旧约束、4 个旧索引、新表名不存在），不满足时报错停止、不做任何修改；按需补上 2026-11-15 / 11-16 两次加列。补强后在临时库测了 4 种情况（缺两列有索引带真实数据、有两列缺索引、已改名重跑、约束不符），前两种结果与新 `001_init.sql` 一致，后两种被拦住且库不变；本机按服务器写法模拟，核对失败时不会执行重建。
- Git：16 个改名已由 `git mv` 记入暂存区，内容修改与两个新文件（改名脚本、服务器执行步骤）未暂存；未提交。
- 下一步：用户在 IDE 里用新代码启动 8010，打开报告列表、详情，试一次项目导出导入；服务器按执行步骤改库并部署；之后回到“诊断报告分阶段执行”（三段还是五段等决定待用户确认）。

## 当前交接：功能地图（2026-11-18）

- 新增 功能地图.html：总览加 11 个功能各一张流程图（项目档案、诊断方案、诊断任务、诊断报告、内容优化、预发布、数据导入导出、模型渠道、浏览器登录管理、浏览器人工接管、管理后台登录），依据 `.doc` 文档并按当前代码核对。图用 Mermaid 11.4.1（jsDelivr）在浏览器里画，离线时显示各图源码。
- 与代码不一致的文档：`内容优化与多平台投放执行链路与架构.md` 的接口仍是 `/content-records/*`，代码已是 `/content-optimize/*`、`/content-publish/*`，图按代码画，文档未改。
- 验证：本机 Chrome 无头打开，12 张图全部渲染、无控制台报错；「适应窗口宽度」后无图超出；拦截 Mermaid 脚本时显示离线提示和 12 段源码；逐张截图人工查看过布局。
- 维护：流程变化时改对应区块里 `script.diagram-source` 的源码；补跑失败项、正式发布、效果回收是虚线（未实现），做完后去掉 `todoNode`。

## 当前交接：Sub2API 断连缓解及任务恢复（2026-11-17）

- 已处理 Sub2API 部署（另一个仓库 `/Users/huangry/Documents/huangry-code/open-source/sub2api`）：`deploy/.env` 的 `GATEWAY_OPENAI_HTTP2_ENABLED=false`，`deploy/docker-compose.yml` 镜像固定为官方 `weishaw/sub2api:0.1.177`。已重建网关，未重建 PostgreSQL / Redis。
- 依据：原始错误为上游 HTTP/2 connection lost / EOF；本地源码确认自动降级要求 HTTP 代理，账号 #2 未配置代理。关闭 H2 是缓解，尚不能证明所有 EOF 的根本原因均为 H2。
- 验证：切换后 5 次非流式联网完整响应均 200 / completed，耗时 11.71、12.04、12.35、12.09、10.32 秒；前 4 次为同版官方发布二进制校验后本地镜像，最后一次为官方固定标签镜像。仍需观察长任务。
- 操作失误与恢复：第一次重建前未检查镜像版本，原容器在线更新 0.1.177、原本机 latest 镜像为 0.1.143，短暂回退后模型映射失败。已恢复并固定官方 0.1.177。任务 #44 原成功 46 条保留，00:40:28～00:41:27 因本次操作失败的 160 条按现有 restart 清理字段语义回到 PENDING，任务重排队继续执行；原有 4 条失败保留。不要将这 160 条失败归因原有网络故障。
- 未改 Java / 模型参数；未提交 Git。回滚连接设置为 true 后需重建网关；固定版本应保留，避免重建退回旧镜像。

## 当前交接：任务 #44 的认证及上游 502 排查（2026-11-17）

- 已实查：渠道 #55 的密钥曾与 Sub2API 启用密钥不匹配；只读 `/v1/usage` 对照为渠道旧密钥 401、用户成功 curl 密钥 200。00:04 日志先出现 40 次无效密钥 401，再触发认证限流 429。
- 00:23 的 502 为另一原因：Sub2API 账号 #2 请求 `https://chatgpt.com/backend-api/codex/responses` 时发生 HTTP/2 连接丢失、EOF、unexpected EOF；00:23:08 的运维错误表明确保存 POST 上游 EOF。该请求排除账号 #2 后无可选备用账号，最终返回 502。账号 #2 active、未配置账号代理。
- 实测四次均 200 且有完整完成响应：简单问题流式 1.51 秒、非流式 1.66 秒；联网 curl 参数 17.43 秒；Java 当前参数（结构化 input、required 搜索、temperature=0.2、max_output_tokens=60000、store=false、非流式）13.50 秒。不能把 stream 或参数认定为此次根因。
- 定位为 Sub2API 到上游的间歇连接中断；尚无证据区分网络链路、HTTP/2 连接复用与上游主动关闭。未改代码、网络配置或账号，未重跑整轮任务；不要把 HTTP/2 降级写成已验证修复。

## 当前交接：任务 #44 大模型配置快照修正（2026-11-16）

- 用户要求直接修改数据库快照。已在本机 `colorful_geo` 库，将任务 #44 的方案快照及 210 条失败结果中的渠道 #55 配置同步为当前渠道：`responsesApiOpenAiStrategy`、`http://localhost:20888/v1` 及该地址 SHA-256 摘要；其他配置不变。
- 原结果快照仍使用通用 Responses 策略和 `/v1/responses` 地址，任务快照的地址摘要也已过期；210 条结果均报配置变化。
- 验证：事务已提交，更新任务 1 条、结果 210 条，210 条结果的三项配置均与当前渠道一致。修改前快照备份于 `/tmp/diagnosis-task44-backup/snapshots.tsv`（临时文件）。
- 未修改任务和结果状态，任务仍为 FAILED；未重试、未调用外部模型、未重启服务。下一步可在页面重试失败任务，真实调用结果待验证。

## 当前交接：诊断地域报告（问题带地域 + ⑦ 地域报告 2026-11-15；地域必选、内部调用不联网、报告语言 2026-11-16）

- 需求：诊断报告新增 ⓪ 诊断大盘、⑦ 地域报告，先做 ⑦。现有数据没有地域（问题只有语言），所以分两步：第一步让问题带地域，第二步做 ⑦。方案与用户逐条确认，见 [诊断地域报告-详细设计](项目迭代/诊断-地域报告-详细设计.md)。⓪ 未设计。
- 第一步（输入侧）：问题表加 `region`（可空，最多 50 字，空 = 不分地域，与语言独立）；制题新增「按地域本地化」：先生成母题，再逐行（地域 + 语言，语言可空）调用 `POST /diagnosis-plans/localize-questions` 改写，意图、品牌范围取自母题，整批失败返回 502；任务问题快照带 region；项目导入导出加列，旧文件缺列按空导入。
- 第二步（输出侧）：报告 summary 新增 `region`（不进 `SUMMARY_PARTS`，旧报告 ⑦ 显示空、无补全按钮）。规则部分 `ReportRegionSummarizer`：每个地域的宣传状态（正向/中性/负向/证据不足）、可见度（复用 ① ④）、七类机会（编号 R1-O1 起）；策略 `RegionStrategyPrompt` + `ReportLlmAnalyzer.generateRegionStrategies`：每个有机会的地域调用 1 次判定渠道，只能引用机会编号，失败只记在该地域。页面 ⑦ 有地域子页签（`data-subtab` 链接，页面与导出各自切换），项目约定已补写法。前端版本 `20261115-region1`。
- 验证：全量 514 项仅既有 `shouldRejectDisabledExactTaskChannel` 失败（两步共新增 19 项）；方案页、任务页 7 组与报告页、导出网页 5 组无头 Chromium 检查通过；用报告 #12 的真实判定数据（内存中分成美国、德国两个地域）跑通 ⑦ 规则部分。逐方法注释审计与架构复核见 [诊断地域报告-验收](项目迭代/诊断-地域报告-验收.md)。
- 真实模型未验证：GPT 渠道返回 429 `insufficient_quota`（账号无余额），只发出 1 个请求；改写与策略两个提示词待有可用渠道时各试一次。真实数据验证类已从项目删除，副本在会话临时目录。
- 第三步（2026-11-16，用户确认 A、B、C 一起做）：起因是千问按地域改写单次 75～95 秒，原因是千问、GPT、豆包、DeepSeek 策略对每次调用都强制联网。
  - A 地域必选：生成候选至少一个地域；「问题语言」改名「母题语言」默认中文；`generate-questions` 新增必填 `regions`，母题按这些地域出；制题提示词的项目资料去掉目标市场、目标语言，页面只展示作参考。
  - B 只有诊断执行联网：`LLMQueryRequest.enableWebSearch` 默认 false，只有诊断执行和测试接口用 `withWebSearch`；Responses 父类按开关调用子类 `addWebSearchParams`。制题、改写、判定、维度归一、建议、地域策略、内容优化都不再联网。千帆智能搜索、`gpt-5-search-api` 本身即搜索，不受开关控制。
  - C 报告语言：生成报告时选（默认中文），存 `report_language`；判定（提示词 v2）、维度归一、建议、⑦ 策略按报告语言书写，原文不翻译；规则标题与页面文字保持中文（用户确认）。
  - 验证：定向 123 项、全量 518 项仅既有 `shouldRejectDisabledExactTaskChannel` 失败；无头 Chromium 6 组通过。审计与架构复核见验收记录第三步。规则写入项目约定（「诊断方案制题」「报告语言」「是否联网由调用方声明」）。
  - 真实模型测速未做：准备用千问不联网各调一次母题和改写，自动权限检查拒绝“读取库内密钥调用外部模型”，临时测试类已删除。`qwen3.6-plus` 默认深度思考，去掉搜索后能快多少待实测。
  - 超时 60 → 600 秒（用户确认）：`application.yml` 的 `http.llm.timeout-seconds`。起因：报告 #14（任务 #43，判定渠道 custom-gpt · gpt-5.6-sol，非流式）6 条判定、维度归一（353 个维度，保持原名）、美国和德国地域策略都在 60 秒处超时。该值同时是建连超时，渠道不可达时一次调用最长等 10 分钟；渠道配置里的「超时秒数」仍未被代码使用。报告 #13（判定渠道能链 claude）50 条全部“判定模型不可用”，整份失败。
  - 待用户决定：已完成报告的「重试失败项」（只重判失败的判定，再重做维度归一、建议与地域策略），尚未开发；目前失败的判定只能整份重新生成报告。
- 上线前必须先执行（顺序：先加列再部署）：
  - `ALTER TABLE geo_diagnosis_plan_question ADD COLUMN region VARCHAR(50) NULL COMMENT '问题面向的地域或国家；为空表示不分地域' AFTER language;`
  - `ALTER TABLE geo_diagnosis_task_report ADD COLUMN report_language VARCHAR(50) NOT NULL DEFAULT '中文' COMMENT '报告解析内容的语言；问题、回答、引用等原文不翻译' AFTER prompt_version;`
  - 本机库两句都已执行（2026-11-16；171 道题地域为空，11 份报告为中文）；服务器库部署前仍需执行。`001_init.sql` 只在 MySQL 数据卷首次初始化时执行，已有库不会自动加列。
- 限制：服务未重启，本机 8010 是 IDE 启动的旧代码（2026-11-16 晚确认在运行）；当时报告 #14 正用旧代码汇总，重启前宜等它完成。重启后刷新页面。未提交。
- 下一步：用户检查三步的代码与文档；重启服务后用千问实测一次生成母题和改写的耗时，以及一份英语报告；之后设计 ⓪ 诊断大盘。

## 当前交接：诊断方案问题上限调整（2026-11-06）

- 用户要求：单次自动生成问题上限 30 → 100，单个方案问题上限 200 → 500。
- 改动：后端 `QuestionGenerateService.generate`（校验、提示文案、`@param`）、`GeoDiagnosisPlanService.validateQuestions`（校验与提示文案，补齐方法 Javadoc 参数与异常说明）；前端 `diagnose.html` 生成数量输入框 `max`、问题计数“/ 500”，`diagnosis-plans.js` 生成数量校验与方案上限三处提示；脚本版本改为 `diagnosis-plans.js?v=20261106-limit500`。设计文档 `诊断方案设计与接口.md`、`诊断任务实施计划.md` 同步上限（任务结果行最多 500 × 20 × 10 = 100000 条，仍按每 250 条批量写入）。
- 验证：`QuestionGenerateServiceTest`（越界改为 101）3 项、`GeoDiagnosisPlanServiceTest`（新增 500 通过 / 501 拒绝）4 项通过（JDK ms-17、Maven 3.6.1 离线）；`diagnosis-plans.js` 语法检查通过。未运行全量测试，未真实调用模型生成 100 个问题。
- 风险：一次生成 100 个问题要求模型输出完整 JSON 数组且数量严格相等，生成渠道 `max_tokens` 过小会截断导致解析失败，单次调用受 `http.llm.timeout-seconds=60` 限制；需用实际生成渠道试一次 100 个。服务未重启，改动未提交。

## 当前交接：诊断报告导出网页补全证据与回答，改为页签（2026-11-04）

- 原因：导出时页面按钮全部去掉，「看证据」「看回答」在导出网页里没有内容。现在导出网页与系统页面一样：六个页签切换查看，「看证据」「看回答」弹窗打开，证据弹窗里可再叠开回答弹窗。
- 实现（只改前端）：导出由 `diagnosis-report-export.js` 的 `DiagnosisReportExport.downloadReport` 完成：查看入口是打开弹窗的链接，并收集正文引用到的证据组与回答；证据弹窗沿用 `DiagnosisReportView.renderEvidence`，回答原文用现有详情接口逐条读取（任一条失败就不下载）；`appendExportTabs` 生成页签，`exportPageScript` 以源码写入导出网页，负责切换页签与开关弹窗。`shared/html-export.js` 新增可选参数 `script`，只有诊断报告使用。页面资源版本：`diagnosis-reports.js` 为 `20261104-split2`，渲染与导出模块为 `20261104-split1`，样式为 `20261104-cleanup1`。
- 页面整理第一部分（同日）：证据标题样式由 `#evidence-content` 改为 `renderEvidence` 加上的类 `report-evidence`，修复导出证据标题字号与间距和网站不一致（原为浏览器默认 16px）；`renderEvidence` 改为传入报告数据，不读全局 `report`；列表每页条数提为 `PAGE_SIZE`；修正 CSS 注释与导出按钮提示中「六个页签展开」的过时说法。第二部分见下条。
- 页面整理第二部分（同日）：`diagnosis-reports.js`（681 行）按职责拆成 `diagnosis-report-view.js`（`DiagnosisReportView`，六个页签与证据、回答片段的渲染）、`diagnosis-report-export.js`（`DiagnosisReportExport`，导出网页）和页面本身 `diagnosis-reports.js`；去掉全局开关 `exportRefs`，渲染函数经第一个参数 `context` 接收模型筛选与查看入口（页面是按钮，导出是链接并收集引用）；页签表 `tabs` 带渲染函数与缺失字段；各页签渲染函数注明后端数据来源（`Report*Summarizer`、`ReportLlmAnalyzer`），补齐函数注释；生成报告的提交处理抽为 `submitCreate`。行为不变：用用户提供的真实报告 #10 及派生的两模型、缺内容报告，在无头 Chrome 中采集重构前后的列表分页、生成窗口、六个页签、全部证据弹窗、回答弹窗、模型筛选、补全、导出网页（含导出网页里的页签与弹窗操作）共 86 项，逐项完全一致，页面无脚本错误；采集前同一代码连跑两次结果一致。前端 Node 测试 63 项中 11 项失败，均为既有（`browser-login.test.cjs` 9 项、`http.test.cjs` 2 项），不涉及报告页。比对用的测试服务器与脚本留在临时目录，未放进项目。
- 同日清理：列表翻页、查询处 3 个 `loadList().catch(...)` 为死代码（列表轮询的 `refresh` 已在内部把错误交给 `onError` 提示，不会失败），改为直接调用并注明原因；重跑 86 项比对与留底一致，另验证第二页列表返回 503 时列表上方仍显示错误、无未处理异常。
- 规则：项目约定「诊断报告页面与导出网页」一节：改报告页面时内容只用报告数据同步渲染、查看入口经 `context.entries` 生成，导出自动跟上。
- 验证：用户导出的真实报告 #10 核对 187 个入口均有对应弹窗（证据 14、回答 12），无头 Chrome 截图与网站对比证据弹窗、回答弹窗一致；用该报告内容组装新页签页面，验证切换页签、页签内打开弹窗、地址不跳转；`buildViewEntry`、`loadAnswers` 单独验证。报告页无前端自动化测试，未对新版页签再导出一份真实文件。
- 限制：只为网页查看设计，不考虑打印（用户确认）；导出网页依赖内置脚本，禁止脚本的预览打开时页签与弹窗无反应。回答详情带厂商原始响应，1M 带宽服务器上导出较慢。改动未提交，服务未重启（前端文件已同步到运行实例）。
- 同期小改：`LlmCitationParser` 移到 `llm/tools` 并改名 `LLMWebSearchResultParser`（方法 `collectUrlCitations`、`collectWebSearchSources`）；OpenAI 渠道（`chatgpt`，gpt-5.5）首次真实调用因填了随机性 0.2 被拒（该模型不接受 temperature），需在渠道配置中清空。

## 当前交接：浏览器人工接管的操作按原间隔回放（2026-11-01）

- 原因：原来前端连续移动只保留最新一次，服务端每 100ms 一口气执行完积压的操作，拖滑块的轨迹被压成一串。现在改为如实回放用户的真实操作，不补点、不平滑、不生成轨迹。
- 前端 `shared/browser-takeover.js`（版本 `20261101-replay1`，12 个页面已改）：每个操作带发生时间 `clientTimeMillis`（事件 `timeStamp`）；移动用 `getCoalescedEvents` 取一帧内的全部原始采样点，相邻不足 5ms 的跳过（每个事件的最后一点保留）；每 50ms 打包 `POST /browser-takeovers/{id}/inputs`，一次只有一个请求在途。用 HTTP（非 localhost）访问时浏览器可能不给原始采样点，退回每帧一个点。
- 服务端：`BrowserTakeover.addInputs` 整批校验、整批放入，积压上限 200→500；`BrowserTakeoverSession.dispatchDueInputs` 按发生时间排定执行时刻：每段第一个点推迟 100ms，相邻间隔不变；晚到超过 30ms 的点从它重新计时，30ms 以内照原时刻表补上；停顿超过 1 秒或换了窗口重新对时。`BrowserTakeoverRegistry` 每轮 100ms 确认截图、检查完成条件各一次，轮内按执行时刻等待和执行，队列空时每 10ms 看一次；注入 `Clock`，测试用可拨动的时钟。
- 接口：`POST .../input`（一个操作）改为 `POST .../inputs`（一批）。重启服务后要刷新已打开的管理页：旧脚本请求旧地址会得到 404，被当成“接管已结束”，操作静默丢弃。
- 验证：新增会话计时测试 3 项、登记表回放间隔测试 1 项，原有接管测试改为批量接口；反向检查：去掉“轮内放弃即停”和“晚到容差”后，对应测试会失败。Java 全量 494 项，仅既有 `shouldRejectDisabledExactTaskChannel` 失败。前端只做了 `node --check` 语法检查，未在浏览器里实测；服务未重启。
- 风险与待定：服务器带宽 1M，取画面仍是每 80ms 拉一次完整画面，会占满带宽，操作请求排在画面后面会变慢；回放会自动加大缓冲，表现为拖动中多一段停顿、整体延迟变大。带宽优化（只取新画面、降低画质等）待用户决定。同一接管在多个窗口都能操作，两路操作会混进同一个队列；用户确认以后做多账号、接管与发起人绑定，不做窗口操作权，方案见 `.doc/管理后台多账号-方案.md`。
- 下一步：本机找一个真实滑块（如腾讯验证码）拖一次，看回放效果。

## 当前交接：浏览器人工接管框架 + 人工验证场景，搜狐号试点（2026-10-31）

- 术语（用户确认）：**浏览器人工接管**是框架（技术），服务器 Playwright 页面需要人时把实时画面推到管理页，用户点击、拖动、输入，操作转发回页面，直到调用方的完成条件满足；**人工验证**是第一个场景（业务侧），识别到平台验证就请求接管，验证消失即完成。只有必须直接在平台页面上操作的（拖滑块等）才用接管；代码能处理的（弹窗、协议勾选）和能用管理页表单转交的（填短信码）不用。设计见 `.doc/20261029_login_use_config/浏览器人工接管框架-详细设计.md`（原名“人工验证框架-详细设计.md”）。
- 代码：框架 `infrastructure/client/playwright/takeover/`（入口 `BrowserTakeoverRegistry.requestTakeover(页面, 标题, 原因, 完成条件)`，不引用平台、业务枚举）；场景 `takeover/verification/`（`HumanVerificationRule`、`HumanVerificationTakeover.ensureHumanVerified`）；接口 `MgmtBrowserTakeoverController`（`/browser-takeovers`）；前端 `shared/browser-takeover.js`（12 个管理页引入，`components.css` 版本 `20261031-takeover1`）；配置 `colorful.geo.browser-takeover.timeout-seconds`（默认 600）。
- 关键约束：Playwright 对象只能在创建它的线程使用，所以由请求接管的后台线程循环转发操作、截图和检查完成条件，HTTP 线程只读帧、放操作、标记放弃。
- 搜狐号接入：`/clientAuth` 不再直接失败，改为人工接管；完成后写回登录态（`PlatformBrowserLoginDao.updateStorageState`），下次预发布不再要求验证。
- 验证：新增单测 20 项，Java 全量 490 项，仅既有 `shouldRejectDisabledExactTaskChannel` 失败；本机无头 Chromium 模拟验证页（路由拦截，不访问真实站点）走“人工验证场景 → 接管框架”全链路，点击、输入、拖动滑块均生效，结局 COMPLETED，无验证时 NOT_REQUIRED。前端未写自动化测试，未在浏览器里实际打开窗口。
- 真实实测（2026-10-31，本机）：用户重启服务、重新登录搜狐号后提交预发布，弹出接管窗口，在窗口中完成搜狐安全验证，记录 59 预发布成功（草稿 1095458552）。用户确认可用。
- 未完成：未在服务器部署环境实测；三期（其他平台接入人工验证）未开始。测试草稿：搜狐 1095457765（未触发验证那次）、1095458552。

## 当前交接：一点资讯、慕课网、抖音接入预发布（2026-10-31）

19 个平台已全部登录。无预发布的 6 个中，本次接入 3 个，3 个仍受阻：

| 平台 | 结果 | 要点 |
|---|---|---|
| 一点资讯 | 已实现，真实账号跑通 | `#/Writing/articleEditor`，标题 `input.post-title`（5–64 字，超出在打开浏览器前拒绝），正文 `div.editor-content`。存草稿前端校验：必须选内容声明（未选只弹一闪而过的“请选择内容声明”，不发请求），封面选“默认”可不传图。内容声明固定“内容由AI生成”（用户可要求改）。`POST /model/Article` 返回 `{"id":...}`；草稿地址 `#/Writing/{id}?from=articleEditor`。实测 1141534006604800、1141538193580352。 |
| 慕课网 | 已实现，真实账号跑通 | `article/publish` 切“Markdown”编辑器（`.editor__inner`，同 CSDN），正文为 Markdown 原文。自动保存 `POST /article/savedraft`（`editor=0`，带正文的那次为准）返回 `{"result":0,"data":id}`；草稿地址 `/article/draft/id/{id}`。实测 208443–208446。 |
| 抖音 | 已实现，部分实测 | 文章只有一个草稿位。打开 `content/upload?default-tab=5` 时等页面自身的草稿查询 `POST /web/api/media/aweme/draft`（200），响应带 `draft.creation_id` 即已有未发布文章 → 拒绝不覆盖（“继续编辑”提示晚于“我要发文”约 2 秒出现，不能以提示为准）。否则“我要发文” → 标题（≤30 字，超出拒绝）+ tiptap 正文 → “暂存离开” → “继续编辑”打开 `post/article?enter_from=draft&creation_id=…` 回读，creation_id 为草稿 ID。已实测：被占用时拒绝；各步骤用脚本分别实测。未实测：草稿位为空时的完整 Java 流程（草稿位被测试文章 onufykqd1793431499893 占用，页面无删除入口）。 |
| 51CTO | 受阻 | `blog.51cto.com/blogger/publish` HTML 可打开，但脚本、样式在被拦截的 `static*.51cto.com`，编辑器不加载；需用户在自己浏览器抓保存草稿请求后按接口实现。 |
| 网易号 | 受阻 | 账号仍在审核中，今日可发 0/0。 |
| 人人都是产品经理 | 受阻 | 仍需实名认证。 |

- 新增 `publish/browser/{yidian,imooc,douyin}` 与对应策略、单测（20 个）。Java 全量通过（仅既有 `shouldRejectDisabledExactTaskChannel` 失败）。服务未重启。
- 测试草稿（标题“测试草稿可删除+数字”）：一点资讯 4 篇、慕课网 4 篇、抖音 1 篇（占用草稿位），用户可删除。

## 当前交接：浏览器登录页“检测”按钮防重复点击（2026-10-31）

- 点击“检测”后按钮置灰并显示“检测中…”，结束（成功或失败）后随列表重绘恢复；正在检测的平台记在 `checkingPlatforms`，期间列表重绘仍保持禁用，刷新页面即清空。
- `browser-login.js` 版本 `20261031-check1`；JS 语法检查通过，`browser-login.test.cjs` 仍是既有 9 项失败。

## 当前交接：抖音检测登录态误报“无法确认”（2026-10-31）

- 原因 1：`PlatformScanLoginClient.probeSavedDouyinPageAccount` 调用 `page.waitForFunction(表达式, 选项)`，Playwright Java 的两参数版本第二个参数是传给页面函数的参数，传选项直接抛“Unsupported type of argument”，被捕获后返回无法确认——主页核验从未真正执行。改为三参数 `(表达式, null, 选项)`。全项目其他 `waitForFunction` 均为正确写法。
- 原因 2：兜底的账号接口 `creator.douyin.com/aweme/v1/creator/pc/user/info/` 新格式把账号 ID 放在最外层 `uid`、无昵称，`parseDouyinAccount` 只认 `user_info.uid`、`data.user_id`。补充最外层 `uid`，以 ID 展示。
- 验证：用用户刚登录的数据库会话直接调用 `verifySavedLogin`，修复前 UNKNOWN，修复后 LOGGED_IN（A9.888888888.）；新增 1 个单测，Java 全量 449 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败。服务未重启。

## 当前交接：移除搜狐焦点（2026-10-31）

- 用户确认搜狐焦点是房产平台，不需要。删除 `PublicationPlatformType.SOHU_FOCUS` 及其表单站点、账号解析（含转义还原）、第三方微信入口与协议勾选、前端协议链接、`config/browser-login.md` 说明和对应单测；`PlatformAccountLoginClient` 不再使用的正则 import 一并删除。
- 数据库无搜狐焦点的登录或发布记录。`browser-login.js` 版本 `20261031-no-focus1`。
- 验证：Java 全量 448 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败。服务未重启。

## 当前交接：小红书预发布改为只保存确认稿（2026-10-30）

- 原因：小红书网页版草稿只存在浏览器本地（IndexedDB），系统临时浏览器关闭即消失，用户 App 永远看不到，原“建草稿后返回预发布成功”为假成功。
- 改动：`XiaohongshuPublicationStrategy.execPrePublish` 不再打开浏览器，直接返回预发布成功（远程 ID、草稿链接为空）；确认稿本就保存在发布记录中，发布时再写入并发布（未实现，实现思路写在该类注释）。`XiaohongshuBrowserClient` 保留但未被调用。
- 注意：预发布成功的说明文字不会落库（`savePrePublishResult` 成功时不保存 message），页面只显示“预发布成功”。
- 历史发布记录 #49（小红书，“预发布成功”）是旧逻辑的假成功，用户未决定是否处理。
- 验证：Java 全量 453 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败。服务未重启。

## 当前交接：预发布改为后台执行（浏览器人工接管框架一期，2026-10-30）

- 设计文档：`.doc/20261029_login_use_config/浏览器人工接管框架-详细设计.md`（一期已完成；二期 2026-10-31 完成，见上方交接）。
- 提交预发布 `POST /content-publish/{id}/pre-publish` 只为每个平台插入“初始化”（待预发布）记录后立即返回，不再在请求里调用平台。
- 新增 `presentation/task/ContentPrePublishWorker`：应用启动后在专用单线程池 `prePublishTaskExecutor` 中每秒扫描；`ContentPublishRecordService.claimNextInitializedRecord` 用带状态条件的更新领取（初始化→预发布中，成功才算领到），用记录里的确认稿快照调用平台，再 `savePrePublishResult` 回写。平台间串行；单条回写失败只记日志、记录停在“预发布中”待核对，不影响后续；领取失败暂停 5 秒。开关 `content.prepublish.worker.enabled`（默认 true，关闭后记录停在“初始化”）。
- 服务重启：遗留“预发布中”记录不改动（即待核对），不自动重试；未加数据库会话锁，防重复靠条件更新。
- 删除：原 `ContentPublishRecordService.startPrePublish` 与 Business 对 `ContentPublicationService` 的依赖。
- 前端：内容优化详情弹窗、发布记录页在有“待预发布 / 预发布中”记录时每 3 秒刷新，全部结束即停，最长 15 分钟；提交按钮文案改为“正在提交…”。资源版本 `contents.js` / `publications.js` `?v=20261030-async1`。
- 验证：新增/调整单测（Worker 3、Service 领取 3、Business 1）；Java 全量 452 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败。未启动服务做真实接口回归；服务未重启。

## 当前交接：发布记录按文章筛选，支持拼音搜索（2026-10-30）

- 发布记录页“发布列表”右上角新增可输入下拉框：列出有发布记录的文章（每篇一项，标题取该文章最新一条发布记录的标题快照），输入汉字、全拼或首字母都能模糊匹配（不分大小写、忽略空格），选中后按文章 ID 筛选，第一项“全部文章”清除筛选；支持上下键、回车、Esc。
- 后端：
  - 新增 `GET /content-publish/titles` → `ContentPublishTitleOption`（文章 ID、标题、`pinyin`、`pinyinInitials`）。
  - `/content-publish/list` 新增可选参数 `contentOptimizationRecordId`，列表和总数同一条件。
  - 拼音由 `infrastructure/common/utils/PinyinUtils`（新依赖 `com.belerweb:pinyin4j:2.5.1`）每次请求时现算，不落库、不维护映射表；多音字取第一个读音（“重庆”为 zhongqing）。
- 页面资源版本 `publications.js/css?v=20261030-title-filter1`。
- 代码复查修复（同日）：Esc 收起后按方向键取到旧节点；已选文章的发布记录删光后输入框与列表不一致（现自动回到全部文章）；什么值得买正文首行以转义字符开头时，自动保存识别退化为只认标题的问题。
- 验证：新增/调整单测 10 个；Java 全量 440 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败。前端 `browser-login.test.cjs` 既有 9 项失败；`http.test.cjs` 2 项失败为测试未模拟 `document`（CSRF 读取），与本次无关，未处理。页面未在真实浏览器点测。服务未重启。

## 当前交接：已登录平台补齐预发布（2026-10-29）

范围：数据库中已登录、但还没有预发布策略的 6 个平台。新增代码：`publish/browser/{bilibili,smzdm,sohu}`、`publish/strategy/browser/{bilibili,smzdm,sohu}`。已有预发布的 10 个平台未改动。

| 平台 | 结果 | 说明 |
|---|---|---|
| 哔哩哔哩 | 已实现，真实账号跑通 | 直接打开 `member.bilibili.com/york/read-editor` → 填标题、粘贴正文 → 点“保存为草稿”，读 `article/draft/add` 返回的 `article_id` → 打开 `read-editor?aid=ID` 回读。实测草稿 387105、387106。 |
| 什么值得买 | 已实现，真实账号跑通 | 投稿页 `post.smzdm.com/tougao/` 的 `a.release-new` 给出新文章编号 → 打开 `/edit/编号`，关闭“产品全新升级”弹窗，标题不为空则拒绝（不覆盖已有草稿）→ 写入后等 `api/editor/article/submit` 中带正文的 `auto_save` 返回 `error_code=0` → 重新打开回读。实测草稿 a70p7eko、ad7mel2d。 |
| 网易号 | 受阻：账号审核中 | 编辑页提示“账号信息正在审核中”，今日可发 0/0；没有存草稿按钮，“预览 → PC端预览”会以 `operation=saveDraft` 调 `publishV2.do` 生成草稿（得到 docId），但预览接口返回的正文为空，网易号自己的编辑接口 `editpage.do` 对这篇草稿返回“操作失败”。审核通过后再接。 |
| 一点资讯 | 受阻：账号未通过审核 | 首页提示“您的一点号未通过审核”，“发布”为灰色，编辑器路由跳回首页。需用户在“账号资料”修改后重新提交审核。 |
| 人人都是产品经理 | 受阻：需实名认证 | `/writing` 编辑器（WordPress，标题 `#post_title`，正文 TinyMCE `#post_content_ifr`，“保存草稿”按钮）打开即弹“账号实名制认证”。不绕过该弹窗，需用户先完成实名认证。 |
| 搜狐号 | 已实现，真实账号跑通（2026-10-30） | 账号已实名。打开 `news/addarticle?contentStatus=1` → 关闭“我知道了”提示 → 填标题（5–72 字）、粘贴正文（Quill `div.ql-editor`）→ 点“存草稿”，读 `mpbp/bp/news/v4/news/draft/v2` 返回的 `data`（草稿 ID，`success=true`）→ 打开 `addarticle?contentStatus=2&id=ID` 回读。新设备会被跳到 `/mpfe/v4/clientAuth` 要求滑块+短信验证：已由用户在可见浏览器中完成一次，新登录态已写回数据库，全新无头浏览器复查不再要求；客户端遇到该页面直接提示重新登录。实测草稿 1094637762、1094638615。 |

- 新增：`publish/browser/{bilibili,smzdm}/*BrowserClient`、`publish/strategy/browser/{bilibili,smzdm}/*PublicationStrategy`，依赖用 `@Resource` 字段注入（项目约定）；公开发布未接入，`execPublish` 明确拒绝。预发布平台列表由策略自动带出这两个平台。
- 探查时在用户账号上建了测试草稿，标题均为“测试草稿可删除+数字”：哔哩哔哩 2 篇、什么值得买 2 篇（a70p7eko、ad7mel2d）、网易号 1 篇（LAENPS460556QB4A）。可在各平台草稿箱删除。
- 验证：新增 15 个单测；Java 全量 433 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败。用编译后的客户端加真实登录态跑通两个平台的完整流程（临时脚本，已删除）。服务未重启。

## 当前交接：慕课网登录页促销弹窗遮挡（2026-10-29）

- 慕课网登录页加载后会弹出促销广告（双十一），遮住登录框，微信、QQ、账号、短信入口都点不到，启动时报“登录页未能正常打开”。
- `PlatformAccountLoginClient.closeImoocPromotionPopup`：最多等 3 秒，出现就点广告自带的关闭按钮 `#js-advpop-close`，不出现直接继续；表单登录和第三方授权启动时都调用。已用 Playwright 实测：关闭后点微信能进入 `open.weixin.qq.com` 扫码页。
- 慕课网每次打开登录页最多多等 3 秒（没有广告时）。广告换了关闭按钮会再次失效。
- 验证：Java 全量 418 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败。改了 Java，需要重启服务。

## 当前交接：搜狐焦点、51CTO 接入微信登录（2026-10-29）

- 搜狐焦点按一点资讯的方式接入：表单客户端只登记首页 `house.focus.cn` 和账号接口 `login.focus.cn/passport/getUserInfo`（不开短信、密码），第三方客户端登记微信入口。
  - 流程（已用 Playwright 实际走到微信扫码页）：首页点 `span.login-login` 打开弹窗 → 用户同意后勾选 `.agree-protocol .ratio`（不勾选点微信无反应）→ 点 `.login-container span.wechat` → 当前页跳到 `open.weixin.qq.com/connect/qrconnect`。
  - 账号判定照搬页面脚本 `newlogin.min.js`：`errorCode == 0` 且有 data 为已登录，名字取 `nickName`，空则取 `userName`，并还原转义文本；`errorCode == 401` 为未登录。核验请求带 `Referer: https://house.focus.cn/`。
  - 页面协议链接为《搜狐焦点网隐私政策》，`browser-login.js` 版本 `20261029-focus1`。
  - 未实测：扫码后能否识别登录。若微信账号未绑定手机号，平台可能要求先绑手机，这一步在后台浏览器里，用户看不到。
- 51CTO 放在扫码客户端，页面显示为“用微信扫码”（与人人都是产品经理相同）。
  - 背景：`static*.51cto.com` 对 curl 和自动化浏览器返回 567 拦截页（用户自己的 Chrome 正常），登录页依赖的 jQuery 加载不出来，页面上的二维码不会出现。
  - 做法：按登录页内联脚本的同一流程调用 `home.51cto.com` 接口，不伪装浏览器：打开 `/index` → 请求 `/wechat/get-qr-code` 取 sid 和公众号二维码 → 当前页打开二维码图片供截图 → 每次查进度请求 `/wechat/scan-pull?sid=`（`isok == "1"` 为已确认，`code != 200` 为失效）→ 确认后打开 `/user/reg-login?...` 写入 Cookie → 读 `home.51cto.com/home` 个人首页核验：跳回 `/index` 为未登录，页面顶部 `class="name"` 的 `/space?uid=` 链接给出用户 ID 和昵称。`api-media.51cto.com` 账号接口对自动化浏览器同样返回 567，不能用。
  - 已实测：取码、二维码截图、未扫码轮询；用户扫码后 `reg-login` 成功进入个人首页（首次用 api-media 核验被拦，判为无法确认，已改为读个人首页，待用户再扫一次确认）。
  - 51CTO 改了这几个接口就会失效。
- 现在所有平台都已接入登录，`PlatformBrowserLoginServiceTest.unsupportedPlatformIsRejected` 找不到未接入平台做例子，已删除；`PlatformBrowserLoginRouter.requireSupported` 的拒绝逻辑仍在，暂无测试覆盖。
- 登录弹窗修正（`browser-login.js` 版本 `20261029-scan-default1`）：
  - 列表“登录”按钮原先固定用 `PLATFORM_APP` 启动；没有 App 扫码的平台会打开表单页、没有二维码（搜狐焦点卡在“等待登录”）。现在改用平台第一个扫码方式；简书、搜狐号、一点资讯、慕课网等也会直接进入微信授权。
  - 微信/QQ 协议检查原先在打开弹窗前，未勾选时弹窗打不开；现在先打开弹窗显示协议，提示勾选后点“刷新扫码图片”。
- 验证：Java 全量 418 个（51CTO 改为个人首页核验后数量不变），仅既有的 `shouldRejectDisabledExactTaskChannel` 失败；`browser-login.test.cjs` 仍是既有的 9 项失败。服务未重启。

## 当前交接：移除开源中国、博客园、大鱼号、思否（2026-10-29）

- 从 `PublicationPlatformType` 删除 `OSCHINA`、`CNBLOGS`、`DAYU`、`SEGMENTFAULT`，同时删掉三个登录客户端里这些平台的站点配置、表单操作、账号解析和协议勾选代码。这四个平台没有发布实现。
- 顺带精简：表单客户端的 `readAccountBoolean` 只给开源中国用，已删除；第三方授权入口的“第 N 个按钮”下标只有开源中国用，`LoginEntry` 只保留选择器，点击改为 `.first()`，行为不变。
- 页面：`browser-login.js` 去掉开源中国协议链接和大鱼号扫码说明，版本 `20261029-remove-four1`；`config/browser-login.md` 同步。
- 部署前检查：`platform_browser_login.platform_type` 是字符串，残留行不报错，只是不再显示；`content_publish_record.platform_type` 映射为枚举，若有这四个平台的历史记录，列表读取会报错，需先查清理。
- 验证：Java 全量 414 个，仅既有的 `shouldRejectDisabledExactTaskChannel` 失败；`browser-login.test.cjs` 仍是既有的 9 项失败。服务未重启。

## 当前交接：模型列表增加删除（2026-10-29）

- 新增 `DELETE /llm-channels/{id}`（`GeoLlmChannelService.deleteChannel`）：渠道仍被诊断方案引用时返回 400，并提示“该模型正被 N 个诊断方案使用，请先从方案中移除”；不存在返回 404；成功返回 204。不级联修改方案。
- `confirmTaskChannel` 遇到已删除的渠道时明确失败，提示“渠道已被删除”，不再空指针；历史结果和报告按快照展示，不受影响。
- 模型列表每行增加“删除”按钮，删除前弹确认框（`models.js` 版本 `20261029-delete1`）。
- 验证：全量 `mvn test` 429 个，仅改动前已存在的 `shouldRejectDisabledExactTaskChannel` 失败。服务未重启。

## 当前交接：删除本地模拟大模型策略（2026-10-29）

- 删除 `MockLlmStrategy` 和 `LLMProtocolType.MOCK`；路由、渠道保存与启用不再有“模拟渠道免密钥、免地址”的分支，所有渠道都要求接口地址、模型和 API Key。
- 页面去掉 MOCK 判断和“本地模拟”兜底文字（`models.js`、`diagnosis-plans.js`、`diagnosis-tasks.js` 版本 `20261029-no-mock1`）。
- 单测改用 Mockito 策略替身；`.test/diagnosis-task-api-test.py` 的浏览器验收渠道改用本地 HTTP 模型替身，并把过期 Bean 名 `compatible*ApiStrategy` 改成 `*ApiCommonStrategy`（脚本本次未运行）。
- 部署前检查：库里若有 `strategy_bean_name='mockLlmStrategy'` 的渠道，调用会报“策略 Bean 未注册”，需先停用或删除。
- 验证：全量 `mvn test` 424 个，仅 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败（改动前已存在）。服务未重启。

## 当前交接：模型调用策略显示中文名称（2026-10-29）

- `LLMStrategy` 新增 `displayName()`，10 个策略类各自声明中文名；`/llm-channels/strategies` 多返回 `displayName`、`protocolName`。
- 模型配置页下拉显示“豆包 · Responses”，Mock 只显示“本地模拟”；保存和路由仍用 Bean 名，不迁移数据。`models.js` 版本 `20261029-strategy-name1`。
- 项目约定第 102 行同步修改。模型列表页、诊断方案、诊断任务详情仍显示 Bean 名，未改。
- 验证：`LlmChannelControllerTest`、`LLMStrategyBeanTest` 通过；`LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 为改动前已有失败。服务未重启。

## 当前交接：浏览器语言与时区（2026-10-29）

- `PlaywrightBrowserComponent.openBrowser` 统一设置语言为 `zh-CN`、时区为 `Asia/Shanghai`，登录、核验、发布都生效，只改了这一个类。
- 曾实现“重新登录时沿用已失效会话，以保留设备 Cookie”，但需要从 Service 经 Router 一路传到三个登录客户端，改动面大，用户要求回滚，已撤回；相关类与测试对这部分已无改动。
- 参考了 colorful-unstoppable 的 `GoogleBrowsers`：去除自动化特征（webdriver 覆盖、`AutomationControlled`、伪造 UA）以及 `--disable-web-security`、`--no-sandbox` 等配置，按约定不采用。
- 验证：Java 全量测试只有既有的 `LLMStrategyRouterTest` 失败。未提交。

## 当前交接：登录页打开失败的通用提示与截图（2026-10-29）

- 新增 `infrastructure/client/login/PlatformLoginPageFailure`：
  - 三种登录客户端（扫码、表单、第三方授权）的 `startLogin` 出现 PlaywrightException 时，在关闭浏览器前调用它，截取当前视口。
  - 有截图时提示“××登录页未能正常打开，请对照下方页面截图确认原因后重试”；截不到图时提示“××登录页打开失败，请检查网络后重试”。
- 用户确认不在代码里逐家识别失败原因（滑块厂商各不相同）：最初的腾讯验证码域名识别已删除；各客户端原先各自的失败文案，以及扫码类中只用于拼文案的 `phase` 变量，也一并删除。
- 截图的传递与展示：
  - `PlatformBrowserLoginException` 新增 `screenshotBase64` 字段。
  - `MgmtPlatformLoginController` 有截图时写入 ProblemDetail 的 `screenshotBase64` 字段，不写日志。
  - `shared/http.js` 的错误对象保留这一个字段，所有页面的 http.js 版本统一改为 `20261029-failure1`。
  - 登录弹窗打开失败时，在红色提示下展示截图（`#login-failure-screenshot`）。
- 验证：
  - `PlatformLoginPageFailureTest` 3 项（有截图、截图失败、无页面），控制器测试新增截图用例。
  - Java 全量测试只有既有的 `LLMStrategyRouterTest` 失败。
  - `browser-login.test.cjs` 仍是既有的 9 项失败。
- 未提交，需重启服务。

## 当前交接：什么值得买登录识别修复（2026-10-29）

- 现象：用微信扫码授权后一直显示“等待登录”。实测发现自动化浏览器里已写入 `sess`、`user`、`smzdm_id` 登录 Cookie，说明登录已成功；问题出在核验接口 `jsonp_get_current` 一直返回 `smzdm_id=0`。
- 原因：用用户的会话对比过请求，该接口不带站内 Referer 时，已登录也返回 0；带上 `Referer: https://www.smzdm.com/` 后返回真实 ID 和昵称；未登录时带 Referer 仍返回 0，可以区分。
- 修复：`PlatformScanLoginClient.probeAccount` 对什么值得买补上 Referer，解析逻辑不变。
- 补充：什么值得买 App 二维码用微信扫描也能选择微信登录，所以“微信”入口沿用同一个二维码，不需要单独的微信码。
- 风险：短时间内反复打开登录页会触发腾讯验证码“操作过于频繁”。用户需等风控恢复后重启服务并扫码复测，暂未复测。测试中 26、17 项均通过。未提交。

## 当前交接：什么值得买取消 QQ 登录（2026-10-29）

- 删除第三方入口表中什么值得买的 QQ 授权条目。`PlatformBrowserLoginRouter.scanMethods` 对 CSDN 和什么值得买改为“App 扫码 + 原站微信码 + 第三方入口表”，QQ 只在入口表里维护一处：什么值得买只剩 App 扫码和微信，CSDN 仍保留 QQ。
- 新增用例 `smzdmListsAppAndWechatScanWithoutQq`，全量测试只有既有的 `LLMStrategyRouterTest` 失败。未提交。

## 当前交接：网易号密码登录修复（2026-10-29）

- 现象：提交密码后 39ms 即报 PlaywrightException。
- 定位：用 Playwright 打开 `mp.163.com/login.html` 实测。网易登录 iframe 中有两个占位文字为“密码”的输入框：可见的真实密码框，以及“显示密码”用的隐藏文本框。`getByPlaceholder("密码")` 匹配到两个元素，触发严格模式报错。
- 修复：`PlatformAccountLoginClient` 的网易号分支改为按 `input[type='password'][name='password']` 定位。实测邮箱、密码框和“登录 / 注册”按钮均能唯一定位，但未提交真实登录。短信路径的各定位也都只匹配一个元素。
- 网易号登录页只有“邮箱登录”和“手机号登录”，没有扫码入口。
- 按用户要求删除网易号手机号验证码登录，只保留邮箱密码登录。站点的短信开关已关闭；发码、提交短信码中的网易分支，以及网易专用的协议勾选，都已删除。新增用例 `网易号只支持邮箱密码登录`。全量测试 441 项，只有既有的 `LLMStrategyRouterTest` 失败。
- `MgmtPlatformLoginController` 的登录异常日志新增 `causeSummary`，只记录 Playwright 报错首行（截断 300 字），不含调用日志中的页面片段。
- 未提交，需重启服务后由用户验证。

## 当前交接：移除豆瓣、雪球（2026-10-29）

- 从 `PublicationPlatformType` 删除 `DOUBAN`、`XUEQIU`；这两个平台没有登录和发布实现。
- 测试调整：`PlatformBrowserLoginServiceTest` 的“未接入平台”用例改用 `CTO_51`；`browser-login.test.cjs` 的样例平台名改为 51CTO。
- 验证：
  - Java 全量测试只有既有的 `LLMStrategyRouterTest` 失败。
  - `browser-login.test.cjs` 13 项中 9 项失败；在 HEAD 版本上也是同样的 9 项失败，为既有问题，与本次无关，未处理。
- 未提交。

## 当前交接：人人都是产品经理改为微信扫码（2026-10-29）

- 用户要求只用微信扫码，不要账号密码。本站微信登录页 `passport.woshipm.com/user/wechatServiceLogin.html` 直接展示公众号二维码（`mp.weixin.qq.com/cgi-bin/showqrcode`），扫码后由页面轮询结果并跳回主站，属于原站扫码，不走第三方授权。
- 改动：
  - 站点配置和账号核验 `probeWoshipmAccount`（写作页 uid → 个人资料 uid 一致）整段从 `PlatformAccountLoginClient` 移到 `PlatformScanLoginClient`，核验规则不变。
  - 删除密码填写分支；页面扫码提示为“微信”，`browser-login.js` 版本改为 `20261029-login2`；`config/browser-login.md` 同步。
- 验证：全量测试 423 项，422 项通过，唯一失败为既有的 `LLMStrategyRouterTest`；新增登录方式只剩扫码的用例。未做真实扫码，核验接口也没有用真实扫码会话核对过。微信未绑定账号时，站点会跳到绑定页，需要先在官网绑定。未提交。

## 当前交接：移除语雀平台（2026-10-29）

- 用户要求删除语雀：`PublicationPlatformType.YUQUE`，表单登录站点与 `parseYuqueAccount`，第三方微信授权入口及协议勾选，页面协议链接，以及相关单测和 `config/browser-login.md` 中的提及，都已删除。`browser-login.js` 版本改为 `20261029-login1`。
- 没有发布策略使用语雀；登录表只按平台名查询，库里如有遗留的 YUQUE 行，不会被读到，也不会报错，未删除数据库数据。
- 验证：全量测试 422 项，421 项通过，唯一失败为既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel`；前端脚本语法检查通过。未提交。

## 当前交接：一点号登录核验修正（2026-10-29）

- 问题：扫码登录成功但一直显示“无法确认”。原核验接口 `api/refact-get-main-data2` 只返回统计数据，没有账号字段，已登录也无法识别。
- 修正：`PlatformAccountLoginClient` 改用 `model/Agreement?type=1`，按 `result.userId` 判断，正数为已登录，空字符串为未登录，其他情况为无法确认。账号名取 `result.userName`（用户确认显示名称），为空时显示 ID；不读取手机号和协议正文。删除原接口专用的 204 判定。两种返回都已用真实会话核对过。
- 验证：登录相关单测通过，包括 `FormPlatformPlaywrightLoginClientTest` 19 项。服务需重启后重新扫码，未在页面复测。
- 风险：其他平台的核验接口和字段大多没有用真实返回核对过，可能存在同类误判；出现“无法确认”时，按真实 curl 响应逐个修正。

## 当前交接：诊断查询索引（2026-10-28）

- 新增 `db/mysql/024_diagnosis_query_indexes.sql`，同步改 `001_init.sql`：
  - `geo_diagnosis_task_report` 加 `idx_diagnosis_task_report_status (status)`：报告后台按状态 `FOR UPDATE` 领取，原来扫全表并锁全部报告行。
  - `geo_diagnosis_task` 加 `idx_diagnosis_task_project (project_id)`：项目删除按 `project_id OR plan_id IN` 加锁查任务，原来扫全表并锁所有项目的任务；导出同口径受益。
- 其余查询核对后现有索引已覆盖；名称 `LIKE '%x%'` 用不上索引，表小未处理。
- 验证：`GeoProjectInfoServiceDeleteProjectTest` 4 项、`ProjectInfoImportExportServiceTest` 11 项通过（H2 转换会去掉普通 KEY，只证明 DDL 仍可解析）。
- 限制：未看 `EXPLAIN`。
- 2026-10-29 用户确认删除 002～024 全部增量脚本，`db/mysql` 只保留 `001_init.sql`（完整最新结构，已含上述两条索引）；`deploy/独立部署mysql/README.md`、`生产部署SOP.md`、`config/browser-login.md` 已改为只引用 001。`.doc/` 设计文档中的旧脚本名为历史记录未改。旧脚本可从 git 历史找回；服务器库是否已加这两条索引以 `SHOW INDEX` 为准，未加时手工执行两句 `ALTER TABLE ... ADD KEY`。未提交。

## 当前交接：项目删除（2026-10-27）

- 用户已确认：物理删除，强制删除。执行中的任务和报告也一起删除，不做状态拦截，也不做软删除。
- 新增 `DELETE /projects/{id}`，成功返回 204，项目不存在返回 404 ProblemDetail。调用链为 `MgmtProjectInfoController.deleteProject` → `ProjectBusiness.deleteProject` → `GeoProjectInfoService.deleteProject`。
- `GeoProjectInfoService.deleteProject` 在同一事务内执行：
  - 先依次 `FOR UPDATE` 锁定项目、方案和任务，删除期间并发新建的方案、任务或报告会等待，之后因外键失效被拒绝。
  - 删除顺序：回答分析 → 报告 → 诊断结果 → 任务 → 方案问题、方案渠道 → 方案 → 项目。
  - 任务筛选口径与导出一致：执行时属于该项目，或来自该项目的方案。
  - 不删除模型渠道、内容优化和发布记录。没有新增类或表结构变更。
- 页面：项目列表每行增加“删除”按钮，确认框写明删除范围、执行中数据也会删除且无法恢复，并提示先导出。`projects.js` 版本改为 `20261027-delete1`，`projects.html` 与 `project-create.html` 同步引用。
- 验证：
  - 新增 `GeoProjectInfoServiceDeleteProjectTest` 4 项，使用生产 DDL 转换的 H2 和真实 MyBatis-Plus Mapper，覆盖：执行中数据全删且其他项目保留、方案改挂后历史任务随原项目删除、无诊断数据的项目、项目不存在。
  - `ProjectControllerTest` 新增 204/404 用例。
  - 全量 `mvn -o test`（JDK ms-17）426 项，425 项通过，唯一失败为既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel`。
  - `projects.js` 语法检查通过。
- 限制：
  - 未在 MySQL 实例上联调，未验证真实并发锁行为。
  - 未做浏览器页面验证，服务未重启。
  - 强制删除时，后台正在执行的任务或报告写回会失败，执行器捕获异常后记 error 日志并继续运行。
  - 测试中的 H2 DDL 转换代码与 `ProjectInfoImportExportServiceTest` 重复，未抽取共用。
  - 未提交。

## 当前交接：项目数据导入导出（2026-10-24）

- 用户已确认：基础配置增加数据导入导出，用于环境间迁移；一个项目一个 JSON，包含项目＋方案＋任务＋诊断结果＋报告＋回答分析八表全链路，不带内容优化与发布记录；渠道按编码匹配，缺失整批拒绝；API Key 不导出。存在未结束任务／结果／报告时拒绝导出。
- 已实现 `data-transfer.html/js/css`、唯一导航入口及各页导航版本同步。服务端新增固定字段迁移仓储、文件格式及引用校验、迁移事务服务和 `/project-transfers` 文件接口；无数据库结构变更，未改已有任务执行器。复用统一登录、CSRF、ProblemDetail。
- 导入始终新建项目，不覆盖旧项目；新旧主键、外键、快照及报告证据全部重映射；已删除历史问题只预留追溯 ID，不追加到当前方案。当前方案使用当前渠道编码，历史任务使用各自冻结编码；匹配的目标渠道随导入事务加锁。清空来源任务 request_id，历史状态保留且不自动执行。继续诊断请从导入方案创建新任务；重复成功导入会再建一份项目。
- 文件版本 v1、最大 50 MiB；只含渠道编码及历史展示资料，不迁移地址、策略、生成参数或认证资料。项目 ID 以字符串输出避免浏览器精度损失。报告原有发布网址分类按历史保留，不重新匹配目标发布记录。
- 用户截图反馈的导出异常已定位并修复：MySQL JDBC 可直接返回 `LocalDateTime`，原读取只转换 `Timestamp`，导致裸 ObjectMapper 序列化失败。两种驱动表示现统一输出 ISO 本地时间文本，保留毫秒、不转换时区；新增 3 项驱动边界回归，修复前已复现同一异常。导出按钮增加不换行约束，页面 CSS 版本 transfer2。后端修复仍需业务实例重载／重启才生效。
- 验证：Java 17 定向测试 44 项通过（通用 JSON 5、驱动时间边界 3、迁移数据库 11、接口 4、原项目接口 2、项目校验 11、渠道校验 8）；导航 Node 13 项、JS 语法与 diff 检查通过；Playwright 静态页面＋接口替身验证下载、导入、缺失渠道、CSRF、XSS、按钮恢复和桌面／窄屏布局，pageErrors=[]。H2 仅 test scope，不进入生产包。
- 本轮按用户确认调整分层和工具复用：Response 移至 application/project/model；ProjectTransferBusiness 负责文件大小、JSON 输入输出和响应组装，领域服务只返回新项目 ID。新增通用 JsonUtils 复用 Spring/Jackson 的读写和时间模块构建能力，提供对象遍历；原 ProjectArchiveReferences 取消，业务映射收回迁移服务。原 Format 收敛为 ProjectArchiveValidationService，项目地址和渠道编码分别调用既有业务服务的共享校验入口。未新建业务专用工具类，接口路径和 JSON v1 保持不变。
- 已完成逐方法注释和架构复核，详见 [项目数据迁移验收](项目迭代/项目数据-导入导出-验收.md)。前端原有全量 Node 63 项中 52 通过、11 失败，集中在未修改的浏览器登录／HTTP 测试桩 Cookie 与 document 上下文；未借本任务修改它们。
- 限制：数据库回归使用隔离 H2 和生产 DDL 转换，不是 MySQL 实例联调；未重启业务服务，未完成运行实例／服务器登录迁移闭环，未提交 Git。下一步是部署或重启后，在真实 MySQL 用合成项目核对完整迁移与报告查看。
- 2026-10-26 按用户确认统一命名（逻辑不变）：整组前缀改为 `ProjectInfoImportExport`——`MgmtProjectInfoImportExportController`、`ProjectInfoImportExportBusiness`、`ProjectInfoImportExportService`、`ProjectInfoImportExportValidator`（原 ProjectArchiveValidationService，校验单独成类）、`ProjectInfoImportExportDao`（原 ProjectArchiveRepository）、`ProjectInfoImportExportTable`（移至 `infrastructure/common/enums`），测试类同步；`ProjectImportResponse` 保留。接口路径 `/project-transfers` 改为 `/project-info-import-export`，页面 `data-transfer.*` 改为 `project-info-import-export.*`，页面内 `transfer-*` 标识改为 `import-export-*`，全部页面导航版本改为 `20261026-import-export1`，冒烟脚本改为 `.test/project-info-import-export-ui-smoke.js`。验证：JDK 17（ms-17）+ Maven 3.6.1 离线定向测试 44 项通过、导航 Node 13 项通过、JS 语法检查通过；未运行 Playwright，未重启服务。改名后的新文件均未暂存，旧文件在暂存区仍为新增，需用户 `git add -A` 后识别为重命名。
- 2026-10-26 分支对比 main 的冗余清理（行为不变）：删除导入时与校验器重复的快照结构检查和结果问题 ID 复核；任务幂等键只在 Service 的导出和导入两处置空，删除 Dao 中按字段名的兜底；外键字段清单收敛为 `FOREIGN_KEYS` 常量，导出遍历改用预先计算的分区集合；终态改用 `DiagnosisTask*Status` 枚举名；新增 `JsonUtils.confirmPositiveLong` 替代临时构造对象；去掉完整包名写法；Service、Business、Controller、Validator、Dao 类注释按 comment-java 1.1 改写首句；前端每页条数改为常量，脚本版本 `20261026-import-export2`。验证：离线定向测试 44 项通过，JS 语法检查通过。未处理：前端导出时先解析再序列化（需给 `shared/http.js` 增加文件下载入口，单独处理）。未重启服务。
- 用户已有的 `.test/__pycache__/diagnosis-task-api-test.cpython-312.pyc` 暂存、`.dockerignore`、`.vscode/` 保留。本轮不修改 `.claude/memory/`。

## 当前交接：Linux Compose 部署（2026-10-22）

- 2026-10-26 服务器 rebuild 耗时约 50 分钟，几乎全在镜像内 Maven 下载依赖（每次构建 ~/.m2 为空且直连 Maven Central）。已改：`deploy/Dockerfile` 的 Maven 构建使用 BuildKit 缓存挂载 `/root/.m2`，并通过新增的 `deploy/maven-settings.xml` 走阿里云镜像；README 补充说明。验证：服务器 rebuild 成功（2026-10-27），Maven 构建 2999.5s → 325.8s（空缓存、走阿里云镜像），整体 3003s → 346.5s，app 与 mysql 容器已启动；缓存复用效果待下一次只改代码的重建确认，app 健康检查结果未确认。
- 用户确认：部署文件统一在 `deploy/`，使用 `docker compose -f "$DOCKER_DIR/docker-compose.yaml" --env-file "$DOCKER_DIR/.env" up -d` 启动应用和 MySQL；删除无用 install.sh。
- 已新增 `deploy/docker-compose.yaml`、`deploy/Dockerfile`、本地 `.env` 和可提交 `.env.example`；更新 deploy/README、生产部署 SOP、Git/Docker 忽略规则，删除宿主机安装脚本。无 Java 业务方法变更；未修改用户的 SQL、缓存或 IDE 文件，未提交 Git。
- Compose 使用 MySQL 8.4 持久卷，不公开数据库端口；空卷执行当前 001_init.sql，数据库账号可连接后启动应用。镜像构建执行可执行 JAR 打包并安装项目依赖对应的 Chromium、Xvfb 和字体，以非 root 运行应用。更新代码需 `up -d --build`，已有库升级不重放初始化脚本。
- `.env` 三项密码留空，首次运行前必须填写；未配置时 Compose 明确拒绝启动，不使用源码中的默认凭据。`.env` 已 Git 忽略且权限 600，不进入构建上下文。
- 已验证：Compose 配置解析、缺少必填项拒绝、BCrypt 字面量序列化、MySQL 无公开端口、git diff --check；独立 MySQL 8.4.11 容器用当前初始化 SQL 成功建立 12 张表，应用账号 TCP 查询成功，测试容器及匿名卷已删除。
- 注释审计：无新增/修改 Java 或业务方法，逐方法表不适用；Dockerfile 已说明构建、浏览器版本及虚拟显示生命周期，Compose 已说明空卷初始化边界。部署资源归 Compose 管理，数据归命名卷；未新增业务层或改变接口契约。
- 完整镜像构建验证未完成：基础镜像下载成功，Docker 内 Maven 进入项目构建后，依赖下载阶段数分钟未输出后续结果，已停止本次验证，未留下后台构建；尚未证明应用容器健康或 Linux 服务器实际部署成功。本机无 mvn 命令。后续填写服务器配置、完成完整镜像构建与登录验证，再按需要处理 HTTPS 和本地数据迁移。

> 核对日期：2026-10-14，仓库 `/Users/huangry/Documents/huangry-code/colorful-geo-mgmt`。本文件是协作快照，不是聊天记录或平台联调成功证明。接手者先复核 Git、代码与数据库状态。共同规则见仓库根目录 [AGENTS.md](../AGENTS.md)。

## 当前任务：诊断任务执行与模型 Bean 路由

- 2026-10-21 管理后台登录（用户确认：单账号、只能登录不能注册；对应部署安全方案第 1、2、5 项）：引入 spring-boot-starter-security（6.2.0，已联网下载）与 spring-security-test；新增 `infrastructure/config/security/AdminSecurityConfig`（表单登录、退出、页面未登录跳登录页/接口 401 ProblemDetail、Cookie 跨站令牌、X-Robots-Tag）与 `LoginAttemptLimiter`（同 IP 15 分钟内失败 5 次锁 15 分钟，内存计数）；账号来自 `GEO_ADMIN_USERNAME`/`GEO_ADMIN_PASSWORD_HASH`（BCrypt，未配置拒绝启动），会话 Cookie 显式 SameSite=Lax，HttpOnly 用 Tomcat 默认，Secure 由 Tomcat 按请求是否 https 自动设置（依赖 `server.forward-headers-strategy: native` 读取 Nginx 的 X-Forwarded-Proto，用户确认去掉 `GEO_SESSION_COOKIE_SECURE` 开关）。前端新增 login.html/js/css，`shared/http.js` 写请求带 X-XSRF-TOKEN、401 跳登录页并提供 `csrfToken()`，`navigation.js` 顶栏加「退出」，effect-recovery 补引 http.js，各页版本 20261021-login1；新增 `static/robots.txt`。测试：新增 AdminSecurityConfigTest 7 项（真实过滤链，测出并修复锁定过滤器路径判断缺陷）、LoginAttemptLimiterTest 4 项；`mvn -o test` 397 项 396 通过（原有路由测试）；htpasswd 生成的 $2y$ 哈希经 Spring 校验通过。规范写入 project-conventions「登录与访问控制」，部署说明补登录账号配置。**注意：重启前必须在 IDE 运行配置加 GEO_ADMIN_PASSWORD_HASH，否则服务拒绝启动。** 8010 运行实例仍是旧代码，未做浏览器端到端登录验证。剩余：TestController（/test/llmQuery）处理、Nginx/HTTPS/防火墙/IP 白名单。未提交。

- 2026-10-20 按用户确认调整报告 ② 可见度与推荐：推荐强度 `strength` 改为只统计非品牌问题（点名与对比问题必然提到目标，不反映主动推荐），页面标题改为「推荐强度（非品牌问题中提到目标时）」并补说明；删除「按问题意图拆分」（`ReportVisibilitySummarizer.listIntentMetrics`、summary `byIntent`、`SUMMARY_PARTS` 中的 byIntent、页面渲染与文档说明），④ 竞品优势场景仍用意图标签。新增测试 `shouldCountStrengthOnlyForNonBrandQuestions`；`mvn -o test` 386 项 385 通过（原有路由测试）；静态资源已同步（diagnosis-reports.js 版本 20261020-visibility1），Java 改动需重启生效。已生成报告的 summary 冻结不重算：旧报告 strength 仍含点名/对比问题、byIntent 留在数据里但不再显示；报告 7（迈极炫）另有 24 条推荐类回答判定失败（判定模型开头约 2 分钟不可用），建议重新生成。未提交。

- 2026-10-19 诊断报告「导出网页」（用户先选打印 PDF，后改为导出独立 HTML，PDF 代码已全部删除；纯前端，无 Java/接口/数据库改动）：新增公共模块 `shared/html-export.js`（`AdminHtmlExport.downloadPage`：复制内容、去掉按钮、内联当前页面全部样式，经 DOM 组装后以 Blob 下载 `.html`）；`diagnosis-reports.js` 抽出 `renderTabContent`、`reportNote`、`modelFilterNote` 供页面与导出共用，`exportReportHtml` 依次展开六个页签（沿用当前模型筛选，证据与回答原文不输出，缺失内容在抬头提醒先补全）；报告完成后详情右上角显示「导出网页」，导出版面样式在 `diagnosis-reports.css`（`.report-export*`）。`history-report.html` 引入 format/html-export，版本 20261019-report-html1。验证：JS 语法检查；静态资源已同步 target/classes（删除了旧 print.js/print.css 的构建副本），运行实例无需重启；Playwright 对报告 6 点击导出得到“诊断报告-团油deepseek-6.html”（约 29KB），断网打开样式完整、六部分展开、无按钮/脚本/外链样式。未提交。

### 诊断报告六个页签全部接入（2026-10-18）

- 目录按步骤重排（用户确认，入口 Worker、GeoDiagnosisTaskReportService 不动）：`diagnosis/report/analyze`（② 逐条分析：ResultAnalyzer 从 Worker 搬出、ResultRuleAnalyzer、ResultJudgePrompt）、`report/summary`（③ 汇总：ReportSummarizer 与各 Tab、ReportAnswerFacts、ReportMetrics、ReportDimensionRanking）、`report/llm`（ReportLlmAnalyzer、DimensionPrompt、AdvicePrompt、LlmJsonOutputParser）。只搬位置、改类名，逻辑与测试断言不变。重排脚本曾误改 120 个无关文件的 import 顺序，已从 HEAD 恢复，只保留类名替换；4 个原有改动文件手工恢复 import 原序。`mvn -o test` 385 项 384 通过（既有路由测试）。

- TODO（用户要求记录，待讨论）：各 Tab 的统计数据是在生成时冻结进 `geo_diagnosis_task_report.summary`（现状），还是页面打开时按 `geo_diagnosis_task_result_analysis` 实时统计。

- 用户要求：① 概览拆为 `report/summary/ReportOverviewSummarizer`（sample、models），② 可见度 `report/summary/ReportVisibilitySummarizer`（strength、三类排行、byIntent）；summary 字段不变。Worker `generate` 注释补充“报告由 createReport 建好、状态为待处理，后台捞到后从这里开始判定和汇总”。`mvn -o test` 385 项 384 通过（既有路由测试）。

- 清理与简化（用户要求）：未提交代码中未发现无引用的方法/常量/字段；删除已无用的 `.report-tab[data-pending]` 样式；三处手写“降序取前 20”改用 `ReportMetrics.sortByIntDesc`；补全编排 summary 只解析一次；“带来源回答”统一按规则归类后的来源判断（`ReportAnswerFacts.hasSources()`，去掉重复字段），概览与 ⑤ 口径一致。`.test/__pycache__/*.pyc` 已被暂存，属于 Python 缓存，不应提交，待用户处理。验证：`mvn -o test` 385 项 384 通过（既有路由测试），Playwright 19 项通过。

- 补全改为通用规则（用户要求“通用、简洁”）：`ReportSummarizer.SUMMARY_PARTS` 是报告应有部分的唯一清单，`listMissingParts` 判断缺失；报告详情响应新增 `missingParts`，不为空就显示「补全报告」；补全只写缺少的部分，advice 不缺时不调用模型写建议；写入不再依赖 issues 条件，防重复只靠同一份报告同时只补全一次。验证：`mvn -o test` 全量（唯一失败为既有路由测试），Playwright 19 项通过。

- 补全入口调整（用户确认）：补全是整份报告一次补全 ③–⑥，页面改为详情右上角一个「补全报告」按钮（仅已完成且缺少 ③–⑥ 的报告显示），页签内只提示“报告内容缺失时，点击补全报告可补全”；补全只因报告内容缺失，与版本无关。前端按报告记录补全中状态，不同报告可同时补全；后端 `DiagnosisTaskReportSupplementBusiness` 用内存集合拒绝同一份报告重复补全（“该报告正在补全，请稍候”），写入条件保护保留。资源 `20261018-report-supplement2`。验证：`mvn -o test` 384 项 383 通过（唯一失败为既有路由测试）；Playwright 19 项通过（含报告 4 补全中打开报告 3 仍可补全、报告 4 完成不覆盖当前视图）。

- 写法重构（用户选择“继续”，按其上次“基础类不移动”的要求包结构不变，只改写法，输出不变）：维度归一拆为 `DimensionPrompt`（收集维度、提示词、解析），`ReportLlmAnalyzer.normalizeDimensions` 改为直接接收回答；三处“截出 JSON / 取对象数组 / 校验取值”合并为 `LlmJsonOutputParser`；`.fluentPut` 链一行一个字段；`x.stream().filter(..).count()` 改为 `ReportMetrics.countMatching`；回答事实新增 `isBrandRecommended` / `isBrandFirstChoice`；规则分析来源归类的嵌套三元改为 `classifySource`；修正 `DiagnosisTaskReportBusiness` 类注释中不存在的方法名。验证：`mvn -o test` 383 项 382 通过（唯一失败为既有路由测试），报告相关 41 项断言未改全部通过；前端未改。

- 旧报告补全（用户确认方案 B：页面手动、入口独立）：`POST /diagnosis-reports/{id}/supplement` → 新建 `DiagnosisTaskReportSupplementBusiness`，只做补全：读已保存的判定结果，重算后只把 brand / competitor / source / issues / advice 并入原 summary，①② 保持原结论；不建报告、不重新判定、不改状态；同步调用 2 次模型。写入用 `GeoDiagnosisTaskReportService.updateReportSummarySupplemented`（仅 SUCCEEDED 且 `JSON_EXTRACT(summary,'$.issues') IS NULL` 时写，防重复覆盖）；判定渠道沿用报告冻结的渠道，已删除则拒绝。后台执行器中维度归一、优化建议两段提取为公共组件 `ReportLlmAnalyzer`，执行器与补全共用。页面旧报告显示「补全分析」按钮（资源 `20261018-report-supplement1`）。验证：`mvn -o test` 383 项 382 通过（唯一失败为既有路由测试），新增补全编排 3 项、公共组件 3 项、Controller 1 项；Playwright 拦截接口 16 项通过；本地库只读查询确认条件语法可用，报告 #3–#6 均可补全。未对真实报告执行补全、未重启 8010、未提交。

- 用户要求把报告页 ③–⑥ 全部做完再拆类；命名、注释写直白。报告相关新类用户尚未 add，本次在其上继续修改。
- 已按页签拆类（只搬代码不改逻辑，summary JSON 结构不变）：入口 `ReportSummarizer`（整理回答事实、维度归一、拼 summary）；①② `report/summary/ReportVisibilitySummarizer`、③ `report/summary/ReportBrandSummarizer`、④ `report/summary/ReportCompetitorSummarizer`、⑤ `report/summary/ReportSourceSummarizer`、⑥ 规则问题 `report/summary/ReportIssueSummarizer`；共用 `ReportDimensionRanking`（维度排行）、`ReportAnswerFacts`（回答事实 record，含问题分组与推荐判断）、`ReportMetrics`（比率、分组、观点解析、排行截断的静态方法）。名词方法名改为动词（buildSample、listModelMetrics、listDimensionRanking、calculateRate 等），缺说明的 23 处方法注释补齐，稳定性注释“采样”改为“重复执行”。拆分前原文件备份在会话临时目录，测试断言未改，只改了测试中的组装方式。随后按用户要求，只把五个页签分析类移到 `domain/service/diagnosis/report` 并去掉 `DiagnosisTask` 前缀（类名见上，形如 `report/summary/ReportBrandSummarizer`）；入口汇总类、维度排行、回答事实、计算口径、建议与判定提示词、规则分析、持久化服务等基础类不移动；`ReportAnswerFacts`、`ReportMetrics` 因跨包访问改为 public。用户确认不修改项目命名约定。
- `ReportSummarizer`：summary 新增 `brand`（情感分布、描述准确率、卖点覆盖率、正负面点与卖点排行、负面来源平台、错误信息清单）、`competitor`（目标与预设竞品同口径指标、同题胜率、竞品优势场景、分维度胜负、竞品推荐理由、新出现的同类产品）、`source`（来源覆盖率与各类来源引用率、常引用平台、我方链接、竞品依靠的来源、内容差距）、`issues`（规则按固定阈值挑出的问题，编号 P1…，带数字与证据：回答原文或问题）。维度归一扩大到推荐理由、正负面点、卖点、对比维度。
- ⑥ 与概览“主要发现”（用户确认结合方式）：规则找问题 → 新增 `AdvicePrompt` 组装提示词，Worker 汇总后调用一次判定模型写 findings / actions（类别 6 种、证据状态 ANSWER_STATED / INFERRED）→ 只保留引用已知编号的条目；调用失败或输出无效时 `advice.status=FAILED`，报告仍成功，规则问题照常显示；无问题时 `NO_ISSUES` 不调用。页面每条都有「看证据」弹窗，可继续打开原回答。
- 全局筛选（用户确认只做模型）：详情右上角模型下拉，作用于按模型分行的表格与带模型的规则问题，排行与清单为全部模型合计并有提示。
- 未做：信息完整度中的“目标用户是否被说到”（判定提示词没有该字段，需要改提示词并递增版本）；按问题组、意图、语言筛选。旧报告 summary 没有新字段，页面提示重新生成，不重算。
- 同步了 `DiagnosisTaskReportWorkerTest` 的注入字段名（用户已把 Worker 字段改为 `geoDiagnosisTaskReportService` 等）。前端资源版本 `20261018-report-tabs2`。
- 验证（拆类后重跑）：`mvn -o test` 376 项 375 通过，唯一失败为既有 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel`；新增/修改测试：Summarizer 8 项、AdvicePrompt 3 项、Worker 4 项。62 项前端 Node 测试通过；Playwright 本地静态页面拦截全部接口的 14 项检查通过（①–⑥、证据弹窗、证据中打开原回答、模型筛选、旧报告提示），无 JS 错误。8010 运行的是旧代码，未重启、未用真实报告与真实模型验证建议生成、未提交。

### 前端整理收尾状态（2026-10-17）

用户确认本轮先收尾：前四批已完成，第五批复杂脚本拆分和资源版本治理暂缓，不作为待自动继续的开发任务。先实际使用，再根据具体问题决定后续范围。此前各批记录中的“下一步”是当时计划，以本状态为准。

已完成公共请求、读取生命周期/分页/弹窗、共用展示、导航与基础CSS。沿用第四批验证结果：62项Node测试、22个导航场景、22组选定样式比较、28组浏览器替身交互回归通过；实际平台联调未覆盖。本次收尾仅更新文档，不改代码、不追加测试或提交；保留其他未提交改动。

- 2026-10-17 用户确认第四批，完成11页公共导航与基础CSS提取：shared/navigation.js统一菜单/高亮/面包屑；styles/components.css、forms.css、diagnosis.css承接真实复用；项目/模型/发布/报告解除其他页面CSS依赖，删除提取完的projects.css，ID/路径保留，两种按钮外观保留，资源layout4。62项Node测试、22场景导航与22组选定计算样式前后比较、前三批28组浏览器替身回归通过；截图已检查，无JS/资源错误、无引用缺失。审计和限制见 第四批验收。未改后端/业务接口、未真实平台联调、未执行提交。下一步第五批为复杂脚本职责及版本维护，尚未执行。

- 2026-10-17 用户要求继续，完成前端第三批：内容/发布/登录/方案接入AdminHttp，8个业务脚本现共用请求；方案选项复用完整分页；新增shared/format.js和publishing/status.js，url-utils统一网页链接创建，草稿规则不变。四页shared3，HTTP/分页/Markdown原版本保留。50项Node测试、4组第三批页面替身检查及原Markdown10组通过，无pageErrors；16个自有JS语法、引用及diff检查通过。完整方法/架构审计见 第三批验收。仅前端、无真实业务写入或外部调用、未提交。下一步第四批为导航和基础CSS，尚未执行。

- 2026-10-17 按用户确认完成前端第二批：诊断任务/报告接入公共 HTTP，新增 shared/async.js、pagination.js、dialog.js；统一读请求取代/取消、轮询、窗口关闭清理和滚动锁；报告候选任务完整分页，解决超过100条不可选；旧回答/旧错误不覆盖新视图，网络/429/5xx 可见并延迟重读，业务错误停止，后台任务及写请求不取消/不重试。资源 lifecycle1，HTTP/Markdown版本保留。46项Node测试、8组诊断浏览器替身检查、原Markdown10组通过，均无pageErrors；逐方法/架构及限制见 第二批验收。仅前端，未触发真实业务写入/模型/外部平台、未提交。下一批是其他页面公共请求与实际展示复用，尚未执行。

- 2026-10-17 按用户确认实施前端第一批：新增 shared/http.js（AdminHttp.requestJson），项目与模型两组页面/四个 HTML 接入；统一 ProblemDetail、空响应、HTTP 状态、网络异常、请求头及 AbortSignal，不自动重试。其他页面、CSS、后端不变。资源版本 20261017-http1。新增请求 Node 测试并同步登录旧夹具 detail，28 项全部通过；四个实际静态页面、接口全替身的 Playwright 6 组检查通过，无 pageErrors；依赖/语法/diff 检查通过。入口 src/test/js/README.md，逐方法与架构验收见 前端公共请求第一批验收。未做真实业务写入或外部联调、未提交。后续按分析文档第二批处理诊断弹窗/请求生命周期及报告候选分页。

- 2026-10-17 完成前端全量结构分析，见 前端架构分析与调整建议：11 个 HTML、10 个自有 JS、10 个 CSS，共 4,073 行；建议保留多页面，分批整理公共请求、异步与弹窗生命周期、分页、导航和基础 CSS。定位报告只读前 100 条候选任务、自动刷新失败处理及回答请求归属校验差异，均未修改。10 个 JS 语法检查通过，静态声明相对引用无缺失；登录 Node 测试 13 项中 12 通过，1 项夹具仍返回 message 而当前读取 detail。仅新增分析文档及更新交接，未改生产代码、未调用真实模型/登录/发布接口、未提交。下一步由用户确认首批改动范围后实施；保留原有未提交后端及规则改动。

- 2026-10-17 修复报告 #5 回答中的 LaTeX 公式被当作 Markdown 标题：公共组件加入本地 KaTeX 0.19.0/texmath 1.0.0，使用 MathML 与 trust:false；四页资源版本 md2。只读确认任务 27 结果 210 的原文含 `\[...\]`。公式专用 5 项、原有页面 10 组检查通过，截图已检查。仅前端，不改回答存储与后端；静态资源同步 target/classes 供本地页面刷新。依赖与验证见 Markdown正文展示检查.md。

- 2026-10-17 仅前端公共 Markdown 展示：新增 markdown-view.js/css 与固定版本本地 markdown-it 15.0.3（含 MIT 许可），接入诊断报告/任务回答、内容原文/优化稿、发布正文，共 5 处。错误提示、JSON、配置快照和编辑框保持原文，存储/提交/发布数据不变；四页组件依赖顺序及资源版本 20261017-md1 同步。6 个 JS 语法检查、Playwright 本地静态页面 10 组检查通过（含 6 组危险内容、原文保护、390px 长表格/代码），桌面和窄屏截图已检查，无 JS 异常。逐方法注释/架构审计及依赖来源见 Markdown正文展示检查.md。本次没有修改后端；原有未提交后端/报告改动保留。未重启业务服务、未真实数据接口联调、未提交。

- 2026-10-17 按用户要求把本轮命名与注释的做法写入 `.claude/rules/project-conventions.md`：方法名带业务对象、动词按语义选（find/get/validate/confirm/update…Succeeded）、布尔方法前缀、同名对象带所属对象（TaskResult）、改名定位方法；新增“诊断模块术语与命名线”表（方案/任务/诊断结果/诊断报告/回答分析与类前缀、表名）；注释写实际效果、作用层级、前置条件与保留/清除内容，@param 用业务名称，Controller 与 Business 口径一致。同时把规则中残留的“采样”改为“重复执行”“同一次诊断”（含 comments/comment-java.md 示例）。已检查本地链接与表名一致性。

- 2026-10-17 按 naming.md §3.2（动词 + 业务对象）统一诊断方法名（用户确认第一、二档，私有辅助方法未改）：`GeoDiagnosisTaskService` createTask/createResults/createResultBatch/validateSamePlan/restartTask/claimNextTask/claimNextResult（去掉旧术语“采样”）/confirmTaskChannel/updateResultSucceeded/updateResultFailed/finishTask/interruptTask/recoverInterruptedTasks；`GeoDiagnosisTaskReportService` getTaskResult/updateAnalysisSucceeded/updateAnalysisFailed/findNextPendingAnalysis/getTaskSnapshot/listPublishedUrls/claimNextReport/finishReport/failReport；`ResultRuleAnalyzer` containsAnyName/isSearchPerformed/listTargetNames/convertToStringList；`DiagnosisTaskSnapshots` buildPlanSnapshot/buildQuestionSnapshot/buildChannelSnapshot/parseSnapshot；`ResultJudgePrompt.parseAnalysisResult`、`ReportSummarizer.buildSummary`；三个 Business 与控制器公开方法带业务对象（createTask/restartTask、createReport/listReports/getReport、savePlan/getPlan/listPlans/generateQuestions，控制器与之同名，Plan 控制器 createPlan/updatePlan）。接口路径与行为不变。Maven 离线 compile 通过；诊断相关独立 JUnit 61 项全部通过。未提交。

- 2026-10-17 命名统一（用户确认）：`DiagnosisTaskBusiness` 查询方法改为 listTasks / getTask / listTaskResults / getTaskResult；报告相关类随表与领域层统一为 TaskReport：`DiagnosisTaskReportBusiness`、`DiagnosisTaskReportResponse`、`MgmtDiagnosisTaskReportController`、`DiagnosisTaskReportWorker`、`ReportSummarizer`、`DiagnosisTaskReportStatus` 及对应测试（控制器测试为 MgmtDiagnosisTaskReportControllerTest）。接口路径 /diagnosis-reports 与页面“诊断报告”不变。Maven 离线 compile 通过，诊断相关独立 JUnit 58 项全部通过。未提交。

- 2026-10-17 诊断报告接口改用 `diagnosisTaskId`（用户确认，避免以后与导出等其他任务混淆）：生成报告改为 `POST /diagnosis-reports/diagnosis-tasks/{diagnosisTaskId}`，删除 `CreateDiagnosisReportRequest`；列表筛选 `?diagnosisTaskId=`；`DiagnosisReportResponse`、`ResultResponse` 的 `taskId` 字段改为 `diagnosisTaskId`，注释写明对应 `geo_diagnosis_task.id` 等表字段；前端 `diagnosis-reports.js`、`diagnosis-tasks.js` 同步（版本 20261017-diagnosis-task-id）。内部变量、实体字段 `taskId` 与数据库列 `task_id` 不变。测试 367 项 366 通过（原有路由测试）。
  023 后真实写入验证（用户已重启 8010 为新代码）：方案 23 新建诊断任务 37（requestId `qa-rename-023-20261017043315`），5 条千问采样全部成功；生成报告 6（改名前接口创建，重启后新代码续跑完成），5 条能链 claude 判定全部成功，summary 7 个部分写入；库内 task/task_result/task_report/task_result_analysis 四表行与关联均正确，新列表筛选 `diagnosisTaskId=37` 返回报告 6。测试数据保留未清理。新生成接口仅单测覆盖，未用真实请求调用。未提交。

- 2026-10-17 按用户确认诊断四张表按层级统一改名（新增 `023_rename_diagnosis_task_tables.sql`，RENAME 保留数据，索引与约束同步改名，`001_init.sql` 改为新定义）：`geo_diagnosis_plan_exec_record` → `geo_diagnosis_task`，`geo_diagnosis_plan_exec_record_result` → `geo_diagnosis_task_result`，`geo_diagnosis_result_output` → `geo_diagnosis_task_report`，`geo_diagnosis_result_analysis` → `geo_diagnosis_task_result_analysis`；关联列 `exec_record_id` → `task_id`，分析表 `output_id` → `report_id`、`result_id` → `task_result_id`。实体/DAO/Service 同步为 `GeoDiagnosisTask*`、`GeoDiagnosisTaskResult*`、`GeoDiagnosisTaskReport*`、`GeoDiagnosisTaskResultAnalysis*`，`DiagnosisTaskResultAnalysisStatus/Prompt`、`ResultRuleAnalyzer`，实体字段 `taskId`、`reportId`、`taskResultId`；`.test/diagnosis-task-api-test.py` 与有效文档同步。接口与前端不变（仍为 taskId）。`mvn -o test` 367 项 366 通过，唯一失败仍为原有路由测试。023 已于 2026-10-17 在本地 docker 库 colorful_geo 执行（用户已停 8010，执行时无其他连接、无进行中任务或报告）：执行前核对库内约束与索引名与脚本一致，并备份四表到会话临时目录；执行后行数不变（任务 11、采样结果 141、报告 3、分析 33），约束、索引、外键、列注释均为新名，分析→报告→任务关联 33 行全部对上。服务需用新代码重启后才能读写新表；本条之前的记录使用旧表名和类名。未提交。

- 2026-10-17 按用户确认统一诊断报告相关命名（与“诊断结果”及 `geo_diagnosis_result_analysis` 表一致）：`DiagnosisAnswerJudge` → `DiagnosisResultAnalysisPrompt`（内部 `JudgeResult` → `AnalysisResult`，只组装提示词与解析，不调用模型）；`DiagnosisAnswerRules` → `DiagnosisResultRuleAnalyzer`；`DiagnosisAnswerAnalysisStatus` → `DiagnosisResultAnalysisStatus`；注入字段 `judge`/`rules` → `analysisPrompt`/`ruleAnalyzer`，两个测试类同步改名，`诊断报告全景.md` 同步。`DiagnosisReportSummarizer` 保留。只改名不改逻辑；`mvn -o test` 366 项 365 通过，唯一失败仍为原有路由测试。本条之前的记录仍用旧类名，以本条为准。未重启、未提交。

- 2026-10-17 按用户要求统一列表命名与注释：只给列表用的行类改名为 `XxxPageItem`（`ContentOptimizationRecordSummary` → `ContentOptimizationRecordPageItem`，DAO/Service `listSummaries` → `listPageItems`；`DiagnosisPlanBusiness.PlanSummary` → `PlanPageItem`）；与创建/详情共用的 Response 和领域对象不改。各层列表方法注释改为“XX列表（分页）查询”的直白写法，去掉列表语境的“摘要”，删除写错层的说明（如应用层“避免加载正文”），补 @param/@return 及校验/查询分段注释；JSON 字段不变。删除无引用的 `src/test/.../test/WhatsAppDemo.java`，常规 `mvn -o test` 恢复可编译：360 项 359 通过，唯一失败为原有 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel`。Java 17 主代码编译通过；未重启、未提交。

- 2026-10-17 按用户确认统一分页结构：新增 `infrastructure/common/model/PageResponse<T>`，删除 `ContentOptimizationRecordPage`、`ContentPublishRecordPage`、`LlmChannelPage`、`ProjectInfoPage`、`DiagnosisPlanBusiness.PlanPage` 及 `DiagnosisTaskResponse.PageResponse`，8 个列表接口及 4 个 Controller 测试同步；JSON 结构不变，前端无需改。规范写入 `.claude/rules/project-conventions.md`「列表与分页」。`mvn -o test` 360 项 359 通过，唯一失败仍为原有 `shouldRejectDisabledExactTaskChannel`。未重启、未提交。

- 2026-10-17 按用户确认抽取公共能力：新增 `PageQuery`（分页与关键词校验、offset、LIMIT 片段、组装 `PageResponse`），8 个列表 Business 及项目/模型/发布记录/内容优化记录 Service 改为接收 `PageQuery`，删除各自的分页与关键词校验和 `DiagnosisTaskBusiness.validatePage`；分页报错文案统一为“页码不能小于 0，每页条数必须在 1 到 100 之间”。新增 `GlobalExceptionHandler` 统一 400/404，7 个 Controller 删除重复处理，模块特有映射保留；全局 400 也覆盖原先未处理 IllegalArgumentException 的登录与测试接口（原为 500）。`MgmtPlatformLoginController` 错误改为 `ProblemDetail`，`browser-login.js` 只读 `detail`（版本 20261017-problem-detail）。新增 `PageQueryTest` 6 项；`mvn -o test` 366 项 365 通过，唯一失败仍为原有路由测试。规范见 project-conventions「列表与分页」「接口异常响应」。未重启、未提交。

- 2026-10-17 按用户要求表改名（页面与接口仍称“诊断报告”，避免与单条“诊断结果”混淆，用户已确认）：geo_diagnosis_report → `geo_diagnosis_result_output`，geo_diagnosis_answer_analysis → `geo_diagnosis_result_analysis`，分析表 report_id → `output_id`；实体、DAO、持久化服务同步为 `GeoDiagnosisResultOutputEntity/Dao/Service`、`GeoDiagnosisResultAnalysisEntity/Dao`（实体字段 outputId），索引与约束名同步。新增 `022_rename_diagnosis_result_tables.sql`（RENAME 保留数据，已核对库内索引与约束名与脚本一致），`001_init.sql` 改为新表定义，021 历史脚本不改。诊断相关独立 JUnit 58 项全部通过。
  022 已于报告 5 完成后在本地库执行（期间无 PENDING/RUNNING 报告）：两表与 output_id 列、索引、外键、CHECK 均为新名，数据保留（报告 3 行、分析 33 行），旧表名已不存在。8010 仍为旧代码，需用新代码重启后才能读写新表。
  判定失败观察：报告 3 失败 3/5“判定模型不可用或未返回有效回答”、报告 4 失败 1/5“判定模型调用超时”，判定渠道为能链 claude（上限 1400），与此前风险一致。未提交。

- 2026-10-17 诊断报告接口与页面：新增 `MgmtDiagnosisReportController`（POST/GET 列表/GET 详情，错误映射同诊断任务）、`DiagnosisReportBusiness`（名称取任务快照，`GeoDiagnosisAnswerAnalysisDao.countStatuses` 一次汇总多份报告判定进度，汇总只在详情返回）、`CreateDiagnosisReportRequest`、`DiagnosisReportResponse`；`history-report.html` 由占位改为报告列表 + 生成对话框 + 详情（6 个子 Tab，①② 已接入，③–⑥ 待接入）+ 回答原文对话框，新增 `diagnosis-reports.js/css`（v 20261017-report1）；诊断任务详情新增「生成报告」入口（diagnosis-tasks.js v 20261017-report1）。说明见 [诊断报告全景](项目迭代/诊断-报告全景-说明.md)「接口与页面」。
  注释审计：控制器各接口与异常映射、业务三个公开方法与批量组装方法（3 段编号）均有说明及 @param/@return/@throws，状态计数用显式 switch 不依赖枚举顺序；页面脚本关键规则（原文以文本节点写入、可生成任务筛选与服务端一致、生成中轮询）有注释。通过。
  验证：Maven 离线 compile；JS 语法检查；诊断相关（应用、领域、控制器、执行器）与 LLM 策略独立 JUnit 97 项 96 通过（新增业务 3、控制器 2；唯一失败为既有 shouldRejectDisabledExactTaskChannel）。未重启服务、未做浏览器与真实端到端验证；判定渠道选择待用户决定（默认渠道“能链 claude”本机不可达且上限 1400）。未提交。

- 2026-10-17 诊断报告判定与汇总落地（计划见用户已批准方案，结构见 [诊断报告全景](项目迭代/诊断-报告全景-说明.md)「判定与汇总」）：`LLMStrategyRouter.selectDefaultChannel()`；`GeoDiagnosisReportService` 新增 claimNext（RUNNING 优先续跑）、freezeJudgeChannel、nextPendingAnalysis、saveAnalysis/failAnalysis（仅 PENDING 可写）、finish/fail（仅 RUNNING 可写）、getResult、taskSnapshot、publishedUrls、loadAnswers；新增 `DiagnosisAnswerRules`、`DiagnosisAnswerJudge`（v1）、`DiagnosisReportSummarizer`、`presentation/task/DiagnosisReportWorker`。用户确认报告范围为“一次诊断任务”，报告页按钮与接口下一步做。
  实测发现并修正：竞品名不统一（改为提示词要求预设名 + 解析兜底归一）；原文校验误杀 Markdown 格式差异（比较前去符号，提示词限一句不跨段，保留率 ~50%→31/36）；Set.of.contains(null) 致解析 NPE（改空安全）。默认渠道“能链 claude”在本机内网地址 10.5.0.32 连接超时且输出上限 1400，作判定渠道风险高；qwen3.6-plus 判定 56–115 秒超过 60 秒超时，判定应选不推理快速模型。
  注释审计：新增 4 类及 Service 新方法均有类/方法说明、@param/@return/@throws，多阶段方法编号，规则与降级决策（续跑、名称归一、原文校验、维度归一失败保持原名、汇总失败不重试）有注释；通过。架构：判定、规则、汇总为无 IO 的领域组件，编排在 presentation/task 执行器，持久化与状态在领域服务；无新表、无接口改动。
  验证：Maven 离线 compile；诊断领域、报告执行器、LLM 策略包独立 JUnit 75 项 74 通过（新增 Judge 5、Rules 3、Summarizer 3、Service 2、Worker 3；唯一失败为既有 shouldRejectDisabledExactTaskChannel）；用 qwen-plus 对 6 条真实回答真实判定与汇总并人工核对。未经服务端到端运行（无接口触发、服务未重启），未提交。

- 2026-10-17 诊断报告基础表落地（结构说明见 [诊断报告全景](项目迭代/诊断-报告全景-说明.md) 文末“数据结构”）：用户确认报告表 + 回答分析表两张表，判定用默认渠道（分数最高），手动点击生成。新增 `021_geo_diagnosis_report.sql`（`001_init.sql` 同步）、两个实体与 DAO（`insertPendingFromResults` 一条 SQL 按参数口径建立待判定记录）、三个枚举、领域服务 `GeoDiagnosisReportService.createReport`（FOR UPDATE 锁任务；仅 SUCCEEDED/PARTIAL_FAILED；同任务已有 PENDING/RUNNING 报告则拒绝；排除 finish_reason=length；无有效回答抛异常回滚）。可推导信息（问题分组、引用口径、有无来源、是否联网）不建列。
  注释审计：两实体类与逐字段说明、两 DAO 类与批量方法 Javadoc、三枚举类与各项、`createReport` 方法说明含 @throws 与 4 段编号及决策注释，通过。架构：沿用诊断任务“一个领域服务配多个 DAO”，无空 Service 与 XML；DAO 不判断业务口径，状态与排除原因由服务传参。
  验证：Maven 离线 compile 通过；诊断领域服务独立 JUnit 20 项全部通过（新增 4 项）；021 已在本地 MySQL `colorful_geo` 执行建表，回滚事务中验证任务 30 建 5 条、任务 26 成功 72 条中排除 2 条截断建 70 条，唯一键（1062）与状态/情感 CHECK（3819）生效，回滚后两表为空。判定、汇总、接口与页面未实现；服务未重启，未提交。

- 2026-10-17 与用户确认诊断报告结构，落地 [诊断报告全景](项目迭代/诊断-报告全景-说明.md)：6 个子 Tab（概览、可见度与推荐、品牌认知、竞品对比、引用与内容、优化建议）、按问题类型与是否提及划分的 4 类分析场景、分析口径（只分析成功回答，引用指标同口径比较）。仅文档，未实现；下一步为指标计算、回答分析结果表与判定方式的详细设计。

- 2026-10-17 按用户要求移除「测试连接」功能，以本条为准替代 2026-10-16 测试连接相关各条：删除 `POST /llm-channels/test`、`LlmChannelTestResponse`、`GeoLlmChannelService.prepareTestChannel`、页面按钮/结果区/脚本/样式及项目约定中的对应条目；`LlmChannelBusiness` 及三个测试文件恢复到加入前版本（0ce1e8f、6be745e、941f187）。保留：API Key 控制台链接、默认输出上限 60000（页面提示改为「需按模型调低」）、请求体字节发送带 Content-Length、流式失败带厂商报错、Chat finish_reason=length 判失败。models.js 版本 20261017-keyurl2，models.css 恢复 20261013-bean3。验证：compile、JS 语法通过，相关独立 JUnit 56 项 55 通过（既有失败同前），源码与约定无测试连接残留。注意：分类器/枚举/测试响应在暂存区为 AD，测试文件 LLMCallFailureClassifierTest 为已提交后删除，提交前需同步暂存删除。未重启，未提交。

- 2026-10-16 按用户要求精简测试连接：删除 `LLMCallFailureClassifier`、`LLMCallFailureType` 及其测试（共 268 行），失败改为直接返回 HTTP 状态码与截断 300 字的厂商原文（HTTP 错误取响应体，其余取异常说明）；`LlmChannelTestResponse` 由 10 字段减为 7 个，Business 内联耗时与截断；页面失败显示「连接失败 · HTTP 状态」与原文，models.js 版本 20261016-test2；项目约定同步。保留：prepareTestChannel、流式失败原因、Content-Length 修复、Chat 截断判失败。上一条中分类器描述以本条为准。验证：compile、JS 语法通过，相关 JUnit 60 项 59 通过（既有失败同前）。未重启，未提交。

- 2026-10-16 输出上限：按用户决定新建渠道默认 60000（配置页初始值与提示、`GeoLlmChannelService.DEFAULT_MAX_TOKENS`、001/007 建表默认值、服务测试断言），原 1400 偏小——库内 122 条成功结果输出均值 1347、P99 5009、最大 5502，37 条超过 1400。Chat 父类遇 `finish_reason=length` 判为失败（与 Responses incomplete 一致），新增测试；历史结果 131、177（能链 claude，上限 1400）已以截断正文成功入库，未处理。渠道 49/50/51 经 API 改为 60000（实测千问、glm-5、ernie-5.0 均接受 60000/65536）；ernie-4.5-turbo 上限 12288 会拒绝 60000。实测发现 DeepSeek 账户 `Insufficient Balance`，渠道 48 需充值。渠道 6（能链 claude，1400）、46、48 未改。验证：compile 通过，相关独立 JUnit 63 项 62 通过（既有失败同前）。服务未重启，未提交。

- 2026-10-16 测试连接暴露两处问题并修复：① 千帆 411 `MissingContentLength`：Spring 6.1 HttpComponents 请求工厂不缓冲，Map 经 Jackson 序列化长度未知而分块发送；Chat 与 Responses 普通请求改为发送 `JSON.toJSONBytes` 字节，流式请求显式设置 Content-Length。② 千问失败原因丢失：根因为渠道 51 输出上限 100000 超过千问 65536（配置问题，需用户改为≤65536，建议 8000）；`parseStreamEvent` 失败事件改为带上厂商 code/message（新增 `describeStreamFailure`），并识别千问不含 type 的 error 事件。验证：Maven 离线 compile；相关独立 JUnit 62 项 61 通过（新增 Content-Length 与失败事件说明断言，唯一失败为既有 shouldRejectDisabledExactTaskChannel）；用项目 RestTemplateConfig 连接池直连真实厂商：千帆成功 10 引用，千问 max=100000 返回具体原因，max=8000 成功 44 引用。注释：两处发送点说明 Content-Length 原因，parseStreamEvent 失败判定注释与 describeStreamFailure 方法说明完整。服务未重启，未提交。

- 2026-10-16 模型配置页新增「测试连接」：`POST /llm-channels/test?id=可选`，用表单当前配置（编辑时密钥留空沿用已保存密钥）经 `LLMStrategyRouter.query(request, channel)` 真实调用一次，问题固定为实时问题以同时验证联网；不写库。分层：Controller 映射 → `LlmChannelBusiness.testChannel`（4 步编号编排，抽出 `buildChannel` 与保存共用）→ `GeoLlmChannelService.prepareTestChannel`（复用 validateChannel、补已存密钥、远程无密钥拒绝）→ 路由器（未改）。失败翻译：新增 `LLMCallFailureType` 枚举（只声明分类与中文建议）与 `LLMCallFailureClassifier`（提取状态码与厂商报错，按有序规则表匹配；余额规则在完整响应体中找关键词并排在状态码前，覆盖 DeepSeek 402、OpenAI 429 insufficient_quota、阿里云 code=Arrearage）。返回 `LlmChannelTestResponse`；页面以文本节点渲染成功/失败区块，models.js/css 版本 20261016-test1。诊断业务、策略、路由器均未改。注释审计：分类器类/classify/extractFacts/readProviderMessage/谓词与三个 record 说明完整，规则顺序原因有注释；枚举各项注释；testChannel 四段编号与失败处理说明；prepareTestChannel 三段编号与 @throws；buildChannel、elapsedMillis、preview 说明；Controller test 方法说明；通过。架构：失败解读放基础设施层，业务层不出现状态码判断；无新中间层。验证：Maven 离线 compile、models.js 语法检查通过；策略包 + 分类器 + 渠道业务/领域/控制器独立 JUnit 57 项 56 通过（唯一失败为既有 shouldRejectDisabledExactTaskChannel）；分类样例取自本会话实测报文（智谱 401、千帆 invalid_appId、DeepSeek 模型名 400、智谱 404）。限制：服务未重启，页面与真实厂商的测试连接未实测；阿里云 Arrearage 与 OpenAI insufficient_quota 样例来自文档格式未实测。未提交。

- 2026-10-16 接入智谱、文心：新增 `ResponsesApiZhipuStrategy`（`/api/v1` Responses，web_search + stream，不发被忽略的 tool_choice）与 `ChatCompletionsApiQianfanStrategy`（千帆智能搜索 `/v2/ai_search/chat/completions`，search_source baidu_search_v2，网页 top_k 10，引用取顶层 references type=web 的 url/title）。Chat 父类 parseResponse 在注解后调用新增 protected `collectStrategyCitations(JSONObject, Map)`（默认空实现）；千问来源提取移入 `LlmCitationParser.collectSearchSources` 与智谱共用，类注释同步。两策略声明控制台地址。项目约定与接入说明按授权同步。实测依据：智谱 Responses 流式 46 秒 33 来源、Chat 方式 glm-4.6 来源全无 link；千帆普通对话 ERNIE 非实时问题不搜索、Responses 无 ERNIE 模型、智能搜索每次 10 条带标题来源。注释审计：Chat 父类 parseResponse 第 2 阶段注释与方法说明、新增钩子说明；两新类及 apiKeyConsoleUrl/buildRequestBody/collectStrategyCitations 方法说明与决策注释；collectSearchSources 说明；均通过。架构：复用两协议父类，无新抽象类，共用解析在既有解析器内。验证：Maven 离线 compile 通过；策略包 + 控制器独立 JUnit 41 项 40 通过（唯一失败为既有 shouldRejectDisabledExactTaskChannel）；真实响应解析：智谱 33 条、千帆两次各 10 条带标题。服务未重启、未经服务链路真实诊断、未提交。

- 2026-10-16 接入千问并在配置页展示 API Key 获取地址：新增 `ResponsesApiQwenStrategy`（Bean `responsesApiQwenStrategy`，web_search + tool_choice required + stream，重写 collectStrategyCitations 取 `web_search_call.action.sources` 中 type=url 网址去重为引用）；`LLMStrategy` 增加默认 null 的 `apiKeyConsoleUrl()`，豆包/DeepSeek/OpenAI 两个/千问声明控制台地址，`/llm-channels/strategies` 增加 apiKeyConsoleUrl，model-config 页面在调用策略下方显示链接（仅 https），models.js 版本 20261016-keyurl1。豆包标准 url_citation 仍由父类解析，未下沉。用户授权修改 project-conventions.md 的引用与策略选项约定。实测：qwen3.6-plus 流式联网成功（30 个来源）；qwen-plus 返回错误；智谱 401（Key 缺 secret 段）、千帆 invalid_appId（Key 无权限），二者未实现。注释审计：千问类/apiKeyConsoleUrl/buildRequestBody/collectStrategyCitations 方法说明与决策注释完整；LLMStrategy 默认方法、控制器 strategies 与 StrategyOption 说明同步；各厂商 apiKeyConsoleUrl 方法说明完整；通过。架构：控制台地址由策略单处声明，经现有选项接口下发，无前端重复表。验证：Maven 离线 compile、models.js 语法检查通过；策略包 + LlmChannelControllerTest 独立 JUnit 36 项 35 通过（唯一失败为既有 shouldRejectDisabledExactTaskChannel）；真实千问响应经新策略解析得 30 条引用。控制台地址未逐一登录核对。服务未重启、未经服务链路真实诊断、未提交。

- 2026-10-16 按用户确认 DeepSeek 引用向豆包看齐：Responses 父类 parseResponse 在文本注解后调用新增 protected `collectStrategyCitations`（默认空实现，豆包/OpenAI/通用不变）；DeepSeek 策略重写为将 `web_search_call.open_page` 网址去掉 `#ws_call_id=` 后按 URL 去重写入 LLMCitation（标题/摘要/位置空），search 检索词不计入，已有注解引用优先。入库、接口、页面、数据库无改动。用户授权在 project-conventions.md 补充 DeepSeek 引用口径；接入说明同步并修正 flash 不联网结论。排查：任务 #28（渠道 48，`deepseek-v4-flash`→`deepseek-flash`）5 条结果无 web_search_call、输入仅 46 token，对照实测 flash 静默不搜索、v4-pro 正常，与地址/参数无关；需将渠道 48 模型改为 `deepseek-v4-pro` 后重新发起。注释审计：父类 parseResponse 方法说明同步、新增第 4 阶段编号说明补充来源；collectStrategyCitations 父/子方法说明、参数与只追加语义完整，open_page 筛选决策有说明；stripWebSearchCallId 说明去重原因及 # 追加规则；均通过。架构：仍在策略层复用父类，钩子仅一个实现，为避免复制解析结果的必要扩展点。验证：Maven 离线 compile 通过；策略包独立 JUnit 28 项 27 通过（新增 open_page 转引用/去重/去标识、仅检索为空、注解优先 3 项），唯一失败为既有 shouldRejectDisabledExactTaskChannel；用 4 份真实 DeepSeek 响应跑真实解析：两份分别得 2、3 条引用，仅检索与 flash 为 0。未重启、未经服务链路真实诊断、未提交。

- 2026-10-15 新增 DeepSeek 官方联网策略 `ResponsesApiDeepSeekStrategy`（Bean `responsesApiDeepSeekStrategy`）：继承 Responses 父类，仅重写 buildRequestBody 加 `web_search`（不带 sources）、`tool_choice: required`、`stream: true`；父类、协议枚举、豆包策略、数据库与页面不变（选项来自 Bean Map）。依据官方 Key 真实 curl：Responses 实际执行搜索并返回 web_search_call（search/open_page），正文 annotations 为空，故引用为空，open_page 留在原始响应；不新增 Anthropic 协议。注释审计：类 Javadoc 说明职责/引用边界/资源归属；buildRequestBody 单阶段，参数与返回完整，不传 sources 与强制搜索、流式两处决策有说明，通过。架构：infrastructure/client 策略层，复用父类 HTTP/SSE/解析，无新抽象或数据对象。验证：ms-17 + Maven 3.6.1 离线 compile 通过；策略包独立 JUnit 26 项 25 通过（新增请求契约、实测结构 SSE 解析 2 项与 Bean 7 个注入通过），唯一失败为既有 shouldRejectDisabledExactTaskChannel，未改动。限制：8010 实例未重启（其渠道 Bean 名仍为旧名，疑似未执行 019/020 或旧版本），未经服务链路做真实调用；DeepSeek 渠道 ID 3 仍是旧配置需在页面改为新策略/`https://api.deepseek.com`/`deepseek-v4-pro` 并填 Key。open_page 是否作为“已读网页”入库待用户确认。未提交。

- 2026-10-15 仅在 parseStreamEvent 的失败事件分支新增 WARN：记录 type、responseId、status、incompleteReason、errorCode，机器字段限定字符和长度，不输出正文/error.message，不加耗时。完整方法注释复核：空事件/DONE→失败或进度→完成响应，原异常和落库逻辑不变；未重启、未提交。

- 2026-10-15 按用户确认只补 readStreamResponse 局部日志：接收开始 DEBUG（HTTP 状态、媒体类型、平台请求 ID），两个正常完成返回点 INFO（耗时、非空数据帧数、回答长度、引用数、结束状态），EOF 未完成 WARN（耗时、帧数、最后事件类型），替换原整包结果日志。平台头和最后事件类型限制字符/长度，不输出正文；无新异常结构、落库或上下文框架。完整方法注释复核：JSON 分支→SSE 分帧/计数→EOF 完整性检查，资源仍由 RestTemplate 管理。编译及 21 项策略/SSE 测试通过；未重启、未真实厂商验证、未提交。

- 2026-10-15 按用户确认撤销最近两轮日志重做和失败报文入库，恢复原异常、日志及失败保存行为；保留 SSE、重新发起接口、页面布局和 SSE 注释。撤销新增日志文档/测试，保留 SSE 测试；主代码编译、21 项策略/SSE 与 26 项诊断测试通过，限定差异检查通过。无关暂存修改保留；未重启、未提交。

- 2026-10-15 为 Responses query 的 stream 分支补说明：显式开关及 null 安全、SSE 与 JSON 媒体类型、持续读事件的目的与超时边界、execute 两类回调、同步读取和响应/连接生命周期。仅注释，无逻辑改动；完整 query 方法注释复核及限定差异检查通过，不新增或重复执行行为测试。

- 2026-10-15 任务详情布局：重新发起按钮移至标题栏右侧，与关闭并排；重发说明移至概览下，仅 FAILED/PARTIAL_FAILED 时与按钮同步显示，执行中不留空操作区。概览取消顶部多余外边距，窄屏按钮允许换行，CSS/JS 版本统一 20261015-restart2。修改 openDetail/refreshDetail 完整方法复核，仅增加说明显隐联动，无接口行为变化；JS 语法和限定文件差异检查通过，未浏览器视觉验证、未重启或提交。

- 2026-10-15 当前任务重新发起：新增 POST /diagnosis-tasks/{id}/restart，任务详情增加「重新发起」。仅 FAILED/PARTIAL_FAILED 主任务可操作；事务内 FOR UPDATE 锁住主记录，非 SUCCEEDED 明细恢复 PENDING 并显式清空调用结果/原因/耗时/开始结束时间，主任务恢复 PENDING 并清空开始结束时间。保留成功结果、原 ID/创建时间/提交标识和所有冻结配置，不直接调用模型，后台按原领取流程执行；渠道变更仍按冻结校验拒绝。并发重复请求等待主锁后会因活动状态被拒绝。编译、26 项诊断相关独立测试（新增状态保护、SQL 条件、缺失/空重试、HTTP 路由及错误契约）、JS 语法和限定文件 diff 检查通过；未验证真实数据库事务/锁并发、未浏览器联调、未重启、未提交。

  注释/架构逐方法复核：GeoDiagnosisTaskService#restart（三段：锁主任务与终态校验→按任务排除成功并清空旧数据→主记录同事务排队，资源/锁生命周期与无模型调用已说明）；DiagnosisTaskBusiness#restart（重排后回读，无新事务）；MgmtDiagnosisTaskController#restart（当前 ID 路由，复用错误映射）；JS refreshDetail/openDetail/重发事件（按钮状态、请求禁重、刷新保护与错误显示）；新增四个测试方法均说明业务边界。全部通过；沿用 presentation→application→domain→DAO，无新表、线程或抽象层。

- 2026-10-14 修复豆包联网诊断约 60 秒失败的已知调用方式差异：统一 HTTP 配置仍为 60 秒，豆包新增 stream=true；Responses 父类在 RestTemplate 回调内逐帧读取 SSE，仅 response.completed 中有效完整 response 经现有正文/引用/用量解析后返回。EOF、DONE 前无完成、失败和不完整事件拒绝；其他策略仍为 JSON，保留明确 JSON 网关响应兼容，不重试、不更换模型、不调整工具与生成参数。Chat/Responses 补请求参数摘要，路由补 callId、成功耗时/长度/引用数、失败类型/根因类型/HTTP 状态；不打印密钥、正文或远端错误体。主代码编译与新目录 21 项独立相关测试通过，含实际 1 秒读取超时下持续 1.6 秒 SSE 流、完成元数据、断流与错误事件。逐方法注释/架构复核及有效说明同步。未真实豆包联调、未重启、未改数据库或提交；首响应或事件间隙仍受超时约束，不能声称所有超时已消除。

- 2026-10-14 模型配置表单将“模型标识”改为“选用模型”，占位和说明明确填写平台调用示例中的 model（模型 ID 或接入点 ID），不是供应商展示名称。仅静态文案，字段及保存行为不变；源码差异检查通过，未做浏览器验证或重启。

- 2026-10-14 当前最终结构以本条为准：按用户最新要求将两个协议客户端改为 strategy 包下 AbstractChatCompletionsApiStrategy、AbstractResponsesApiStrategy；五个具体策略继承对应父类，Common 使用默认实现，OpenAI/豆包只重写 protected buildRequestBody 并调用 super。协议声明、query 校验/组装/HTTP/解析集中到父类，父类不注册 Bean，仍共用原 HTTP 连接资源；六个策略 Bean 名保持不变，无新增迁移。Java 17 编译、全新隔离目录 17 项相关测试通过，含 Spring 继承字段注入、五策略本地 HTTP 和工具隔离；注释/架构逐方法复核及有效文档同步。未全量测试、未重启、未真实厂商联调、未提交；此前 019/020 更名迁移仍未执行。

- 2026-10-14 最新结构：按用户确认抽取 ChatCompletionsApiClient、ResponsesApiClient，共用对应协议的基础请求、配置校验、HTTP 与响应解析；五个策略字段注入客户端，只维护默认或厂商参数，Bean 名与页面契约不变。两个客户端不实现策略接口，仍共用 llmRestTemplateWithTimeout 与 LlmCitationParser，没有新连接池、父类、路由或搜索流程。主代码 148 文件编译、全新隔离目录 17 项相关测试通过，覆盖六个策略 Bean、五策略本地 HTTP、请求隔离及引用/元数据。逐方法注释及架构复核见策略独立实现检查；接入和连接池文档同步。未执行全量测试、未重启、未真实厂商联调、未提交；此前 019/020 Bean 更名 SQL 仍未执行，本轮无需新增迁移。

- 2026-10-14 最新命名统一为“协议 + 厂商 + Strategy”：ChatCompletionsApiCommonStrategy、ChatCompletionsApiOpenAiStrategy、ResponsesApiCommonStrategy、ResponsesApiOpenAiStrategy、ResponsesApiDoubaoStrategy，Spring Bean 同步使用首字母小写的新名称。MockLlmStrategy 无协议厂商组合，保持原名。文件、测试类及引用、页面默认选项、OpenAI 搜索模型识别条件、资源版本和有效策略说明同步；新增 020 SQL，在 019 后迁移数据库 Bean 名，均未执行。历史快照保持原样，升级前先结束旧策略的未完成任务，升级后重新创建。主代码编译、全新隔离输出目录的 17 项相关测试、JS 语法及限定文件 diff 检查通过；首次复用旧测试目录误加载已更名测试的残留 class，换新目录后通过。仅重命名，逐方法注释及架构职责复核无变化；未重启、未真实厂商联调、未提交。

- 升级 019 的边界：诊断执行严格比较冻结渠道配置，历史快照不改写；先结束使用旧通用策略的未完成任务，升级后重新创建，避免 Bean 更名被判定为渠道配置变化。
- 2026-10-14 按用户要求将两个通用策略及 Spring Bean 改为 CommonChatCompletionsApiStrategy / commonChatCompletionsApiStrategy、CommonResponsesApiStrategy / commonResponsesApiStrategy；页面新建默认选择 common Chat，模型页面脚本版本同步更新。测试和有效策略文档引用同步，历史 016 SQL 保留，新加 019 迁移已有渠道 Bean 名（尚未执行，升级前需执行）。仅重命名，无方法职责或协议行为变化，沿用并复核现有逐方法注释和架构审计；主代码编译、17 项策略相关独立测试、JS 语法与本次文件 diff 检查通过。未重启、未调用真实平台、未提交。

- 2026-10-14 按用户要求仅收敛现有策略：删除两个协议抽象父类，五个远程策略直接实现 LLMStrategy，独立维护请求、HTTP 与响应解析；共用具名 HTTP 客户端及移到策略包的引用解析器。Mock 及全部六个 Bean 名、协议、页面选项、数据库值、调用与搜索参数保持不变，无通道或数据迁移；未新增国内平台、策略注册表、搜索接口、工具循环或应用侧搜索资料拼接。响应测试迁到具体策略同包，补请求隔离及 OpenAI Chat 本地 HTTP 回归；Java 17 主代码编译、17 项相关独立 JUnit、源码继承/旧包路径扫描与差异检查通过。有效接入/连接池说明同步，逐方法注释及架构证据见 策略独立实现检查。本轮未运行全量测试，原有渠道禁用测试分歧和 WhatsAppDemo 缺依赖限制未处理。未重启、未做真实厂商联调、未改数据库或提交；需加载新 Java 类后生效。

- 2026-10-14 按用户确认统一诊断业务术语：注释、字段说明、提示文案和页面不再使用“采样”，整轮称“诊断任务”，一次问题/模型调用称“单次诊断”，保存的记录称“诊断结果”，重复次数称“重复执行次数”。区分“预计 N 次诊断”和“共 N 条诊断结果”，进度仍包含待执行及已结束记录。相关后端/测试注释、异常提示、方案与任务页面及报告占位说明同步；英文方法/变量、接口字段、状态、SQL 与执行逻辑不变。方案/任务脚本及 11 页相关导航版本统一 `20261014-terms1`。逐项核对快照/响应字段、枚举状态、领取/汇总/恢复方法及页面计数语义，沿用原职责与阶段编号，不引入新流程。Java 17 主代码编译、20 项相关独立 JUnit、两份 JS 语法、术语残留与导航版本检查、diff 检查通过；资源随 Maven 编译同步到 target/classes，但未重启服务、未做浏览器或真实平台验证、未提交。历史 SQL 迁移和既有报告未改写。

- 2026-10-14 按用户确认拆分诊断状态枚举：新增 `DiagnosisTaskStatus`（整轮，含部分失败）和 `DiagnosisTaskResultStatus`（单条采样，不含部分失败），类首句概括用途，枚举项及流转边界有注释。查询、更新、汇总和筛选校验均替换；批量初始化由 Service 设置采样初态，DAO 改绑定 `item.status`，不再写死 SQL 字符串。实体及接口状态仍为原字符串，未改表结构、前端协议、事务或恢复语义。Java 17 主代码编译、20 项相关独立 JUnit（含真实 MyBatis SQL 参数绑定、整轮终态、筛选边界、进度统计、执行组件与 MVC 契约）、差异检查通过；未运行全量测试，原 WhatsAppDemo 缺依赖的限制沿用。未重启、未改数据库、未做真实联调、未提交。

  注释与架构复核：两个枚举只有状态定义，无自定义业务方法；使用现有 common/enums 目录，未增加转换层。实体字段仅更新状态来源说明。全部变更方法均已检查职责、分段和决策：

  | 方法 | 实际阶段 | 方法说明 | 分段/编号 | 决策说明 | 结果 |
  |---|---|---|---|---|---|
  | GeoDiagnosisTaskService#create | 校验/锁定 → 冻结任务 → 初始化采样 | 完整 | 三段编号 | 待执行初态、事务与幂等保留 | 通过 |
  | GeoDiagnosisTaskService#insertSamples | 复用快照 → 组装采样 → 批量写入 | 完整 | 三段编号 | 采样枚举初始化、尾批与唯一键保留 | 通过 |
  | GeoDiagnosisTaskService#claimNext | 查询锁定 → 条件领取 | 完整 | 两段 | 仅待执行任务可进入执行中 | 通过 |
  | GeoDiagnosisTaskService#claimSample | 查询锁定 → 设置开始 → 保存领取 | 完整 | 三段编号 | 写入失败不得调用模型 | 通过 |
  | GeoDiagnosisTaskService#succeed | 映射引用 → 组装回答 → 条件保存 | 完整 | 三段编号 | 仅执行中采样可保存成功 | 通过 |
  | GeoDiagnosisTaskService#fail | 条件写入 → 确认保存 | 完整 | 两段 | 不覆盖终态、失败向外暴露 | 通过 |
  | GeoDiagnosisTaskService#finish | 汇总采样 → 决定整轮终态 → 写入 | 完整 | 三段编号 | 未完成拒绝、部分失败仅整轮使用 | 通过 |
  | GeoDiagnosisTaskService#interrupt | 终止未完成采样 → 汇总整轮 | 完整 | 两段 | 保留已有回答、不重发 | 通过 |
  | GeoDiagnosisTaskService#recoverInterrupted | 读取执行中任务 → 逐轮收尾 | 完整 | 两段 | 唯一锁前提、保留已存结果 | 通过 |
  | DiagnosisTaskBusiness#response | 回读/统计 → 渠道进度 → 组装详情 | 完整 | 三段编号 | 未知持久化状态仍按状态损坏处理 | 通过 |
  | DiagnosisTaskBusiness#validateStatus | 空筛选 → 按对应枚举校验 | 完整 | 两段 | 大小写与原值精确匹配、拒绝跨状态域 | 通过 |
  | GeoDiagnosisPlanExecRecordResultDao#insertSamples | 批量绑定并写入 | 完整 | 单阶段不编号 | 初态由 Service 指定，DAO 不另设规则 | 通过 |

- 2026-10-14 按用户要求整理 `DiagnosisTaskResponse`：五个 record 均改为每个组件独占一行，补任务/采样标识、状态、冻结名称、进度计数、分页、JSON 结构、耗时单位、空值及列表/详情差异的字段注释。仅格式和注释变更；五个 record 的职责及字段逐项核对，无业务方法需阶段审计，架构不变。Java 17 独立编译、五个类型的 javap 构造参数/访问器签名对比及 diff 检查通过；未重复运行行为测试、未重启或提交。

- 2026-10-14 按用户确认统一业务 JSON 为现有 Fastjson `1.2.83_noneautotype`：诊断快照/结果、模型协议响应、制题、表单/扫码账号及东方财富草稿解析已替换；Spring MVC 默认转换器和密钥隐藏等 Jackson 注解保留。快照显式保留空值并统一数字比较；引用 record 在落库处显式映射五个字段，避免 Fastjson 1.x 输出空对象。制题异常分类和测试/回归脚本同步。Java 17 主代码编译、除 WhatsAppDemo 外的独立测试编译、平台回归脚本编译、MVC JSON 契约及 diff 检查通过；JUnit 共 302 项，301 通过，唯一失败为原有 `shouldRejectDisabledExactTaskChannel`（路由和测试均与 HEAD 一致，本次未修改）。常规 Maven 测试编译仍受 WhatsAppDemo 缺依赖阻断。逐方法注释及架构证据见 [Fastjson统一替换检查](项目迭代/全局-Fastjson统一替换-检查.md)。未改数据库、未重启、未调用真实平台、未提交；使用前加载新 Java 类，渠道启停与精确调用的既有测试分歧另行确认。

- 2026-10-14 维护 `DiagnosisTaskSnapshots` 注释：补齐类职责/入口/边界、方案与渠道组装阶段，纠正生成参数不一定发送的表述，说明策略缺失、JSON 空内容与字面量 null、地址展示范围及摘要空值行为。仅注释变更，未改逻辑、未重启或提交；不新增或运行行为测试。逐方法复核如下（类职责通过；纯注释修改，架构检查不适用）：

  | 方法 | 实际阶段 | 方法说明 | 分段/编号 | 决策说明 | 结果 |
  |---|---|---|---|---|---|
  | plan | 方案信息 → 项目资料 → 问题与渠道 | 完整 | 三阶段编号 | 背景不拼入问题 | 通过 |
  | question | 选择问题字段 | 完整 | 单阶段不编号 | 保留原题边界 | 通过 |
  | channel | 渠道资料 → 策略协议 → 生成参数 | 完整 | 三阶段编号 | 白名单、缺策略拒绝、保留空值 | 通过 |
  | read | JSON 解析与结果判定 | 完整 | 单阶段不编号 | 损坏失败，NullNode/MissingNode 交调用方判断 | 通过 |
  | safeUrl | 空输入处理 → 展示地址重建 | 完整 | 两阶段分段 | 未填写与无效地址区分、清洗范围 | 通过 |
  | digest | 完整地址摘要 | 完整 | 单阶段不编号 | null/空串一致、独立密钥不参与、算法缺失失败 | 通过 |

- 2026-10-14 按用户确认改造 .claude 加载与验收体系：CLAUDE 只保留优先级/路由/加载入口；通用注释与 Java 硬规则收简且保持两阶段分段、三阶段编号、业务决策和生命周期要求。新增 workflows/code-change-flow.md，合并 A/D/E 的代码加载、实现、逐方法注释审计、架构检查与验证证据；04/09 只维护实现/复核职责，architecture 引用项目实际约定，不再维护另一套分层。清理各角色/流程的自动加载假设、过时章节引用及强制五个英文输出栏目；多场景按用户目标路由，不强制用户选择内部角色或启动多代理。规则索引复用已读且未变正文，截断须补读，Markdown 引用不算加载。61 文件/7539 行收敛为 62 文件/6598 行（新增公共流程），入口 278→50 行。所有实际本地 Markdown 链接有效（排除技术设计模板占位符），diff 检查通过；Java线程改造、前端修改、普通问答三类加载/验收路径走查通过。未修改业务代码、未修改 memory、未提交；本轮不重跑代码测试。仅规范和执行证据约束，不声称自动保证注释语义无遗漏。

- 2026-10-14 按用户指出的注释缺漏，逐方法核对 DiagnosisTaskWorker：补类职责/入口/边界、执行状态字段语义，poll/tick/execute/acquireLease 的编号主流程，以及模型失败、空回答、落库中断、异常分类和锁释放决策注释；补 SQLException 方法说明。仅修改注释，未改变执行逻辑；diff 检查通过，未重复跑测试、未重启或提交。

- 2026-10-14 Worker 按用户确认改用 @Resource(name="diagnosisTaskExecutor") TaskExecutor：应用就绪仅提交一次后台轮询，按执行后间隔一秒顺序运行；删除 ScheduledExecutorService、Executors、PostConstruct 初始化和自建线程池关闭逻辑。停机只标记停止并中断本组件线程，不关闭共享线程池；数据库会话锁由执行线程退出 finally 释放，避免调用未结束提前接管。补重复启动只提交一次、排队中关闭不领取任务两项测试。diff 检查通过；主代码编译被当前工作区 GeoDiagnosisTaskService 调用已不存在的 router.validateChannel 阻断，相关测试未能运行，不恢复用户路由改动。未重启、未提交；先解决路由调用不一致再复验。

- 2026-10-14 按用户确认收简模型响应：LLMResponse 改为 Lombok 普通数据类，保留正文/引用及诊断需要的模型、用量、结束状态、原始响应字段；删除 withMetadata、withoutCredential、递归脱敏和密钥字符串替换。现有两个 HTTP 模板直接解析 JSON 并显式填充数据，未新增包装层；问答/内容优化/问题生成/诊断落库等调用方同步改 getter。原问答 JSON 仍只输出 content/citations，原始响应现在按厂商原报文存储，不再承诺脱敏，页面提示和有效接口说明同步。Java 17 主代码编译通过；独立编译除原 WhatsAppDemo 外的测试并运行成功，原 Maven 全量测试仍受该演示依赖限制。未重启服务，未做真实厂商联调，未提交。本条替代此前关于响应脱敏的实现描述。

- 豆包响应适配已按用户提供的完整 JSON 核对：现有 RestTemplate 直接 HTTP 请求方舟，未使用 OpenAI SDK；共享 Responses 模板继续映射最终正文、引用标题/URL、实际模型、usage（含搜索工具次数）、completed 状态与脱敏原始响应。引用解析补 summary 到 snippet 映射，缺少 summary 时保留原 text 兼容；site_name/publish_time 等字段保留原始响应，不增加通用模型字段。新增 2 项本地报文回归验证忽略推理/工具调用正文、引用缺少位置保留 null、用量/原始字段完整保留与 text 兼容。Java 17 编译及合计 8 项相关独立 JUnit 通过；未验证真实厂商，未重启服务、未提交。用户 curl 的 stream:true 是 SSE 模式，本项目继续非流式 JSON。

- 豆包搜索策略已按用户确认补齐 `tools.web_search.sources = ["doubao"]`，保留 `tool_choice: required` 和非流式完整 JSON，模型标识仍来自数据库配置；类/方法/适配注释与大模型联网接入说明同步。新增豆包请求契约测试，覆盖来源、强制工具、模型、独立问题、输出上限及不启用流式；Java 17 主代码离线编译通过，独立 JUnit 运行该测试、Spring Bean 路由测试、HTTP 连接与引用回读测试，共 6 项全部通过。未调用真实厂商、未改渠道或任务数据、未重启服务、未提交；需重启加载新策略，再用已开通模型小规模验证实际引用。

- 诊断任务详情交互已按用户确认调整：任务详情保留弹窗，回答从底部展开改为独立弹窗；冻结配置、Token 用量、原始响应均为只读子弹窗。冻结配置按本轮概览、项目资料、问题列表、模型配置分组，Token 明细使用中文标签并保留实际字段路径与零值，原始响应格式化 JSON。阅读子弹窗时不重建回答列表，终态回答不反复刷新；关闭返回原入口，Escape 只关闭顶层，全部关闭后解除页面滚动锁。11 个页面导航及任务 JS/CSS 统一 task2。使用 8016 临时只读代理加载最新静态资源、读取 8010 现有任务 #26 验证四类弹窗、返回焦点、滚动锁与 393px/1280px 布局，无新建任务/模型调用/数据库写入；JS 语法、7 项字段展示断言、diff 检查通过，浏览器无错误。预览见 `.test/diagnosis-task-dialog-preview.jpg`。未重启或替换 8010 原实例，实际页面需重新加载最新静态资源；临时代理验收后停止，未提交。

- 诊断任务第一版已按用户确认实施：新增 `/diagnosis-tasks` 创建、列表、详情、采样分页和单条回答接口；事务冻结项目/问题/非敏感渠道快照，requestId 强制校验与并发去重，结果按 250 条批量初始化。后台单线程逐条执行，数据库会话锁限定唯一执行者；精确渠道 ID 调用、密钥轮换兼容、配置变化拒绝、失败继续、空回答失败、保存失败停止、重启保留已存回答并终止不确定采样均已实现，无自动重试/换模型/Mock 降级。模型响应补实际模型、用量、结束原因和脱敏响应体，普通问答 JSON 保持 content/citations。任务页面接入创建预览、实时进度、渠道统计、分页回答、引用与用量；11 个导航入口及任务 CSS/JS 统一 task1，方案页提示同步。验证：Java 17 编译、292 项独立 JUnit、9 组真实 API/MySQL 场景、重启恢复、浏览器 24 次采样/第二页/回答详情与宽窄布局、JS 语法/diff 检查通过；常规 Maven 测试仍受原 WhatsAppDemo 缺依赖阻断。共享业务库存在其他执行会话，新旧版本混用曾误判配置；未停止该会话，后期完整验收迁至临时隔离库。测试模型为本地 HTTP 替身/显式 Mock，真实厂商权限和质量待验证。原 IDE/旧 jar 未替换，实际使用前统一共享库实例版本。详见 [功能与接口](项目迭代/诊断-任务功能与接口-说明.md)、[回归报告](../.test/诊断任务功能回归报告.md)。验收结束清理临时资料/触发器/隔离库与 8016 实例；暂存发布客户端代码保留，未提交。下一步小规模真实模型验收，再规划诊断报告；本条替代下述“执行服务/页面未实现”的旧快照。

- 两张执行表 ORM 已完整核对并验证：`GeoDiagnosisPlanExecRecordEntity/Dao` 与 `GeoDiagnosisPlanExecRecordResultEntity/Dao`，字段映射原已完整，本轮补齐双实体字段语义、JSON/空值/时间说明及 DAO 职责；JSON 保留 String，不增加转换层。Java 17 主代码离线编译通过，独立 MyBatis-Plus 工厂与真实 MySQL 验证两个 Mapper 的增删改查、自增主键回填、快照/响应/时间字段及默认值、两个唯一键均通过。独立验证程序初次默认事务配置造成临时项目/方案残留，已按 ID 精确清理；改用显式 JDBC 事务后复验通过，临时项目、方案、任务和回答无残留。此条替代下条“未验证 DAO 运行时调用”；未重启服务、未验证 Spring 容器内业务事务、未实现执行接口或模型调用，未提交。下一步仍为任务创建与执行逻辑。

- 用户确认先落实诊断任务表结构：本地 MySQL 已核对两张执行表及快照字段，新增 `request_id`（VARCHAR(64)、ascii_bin、历史可空）与唯一索引，完整快照注释补项目资料。018 已本地执行，001/011 与执行记录实体同步；任务接口后续必须提供 requestId。真实事务验证快照、回答、引用和用量回读、请求/采样唯一键、状态/重复次数约束及历史 NULL 标识兼容，全部通过，测试数据回滚后两表仍为零条。使用 IDEA 内置 Maven 与 Java 17 离线主代码编译通过，diff 检查通过；未跑全量单测、未重启服务、未验证 DAO 运行时调用、未调用外部模型。迁移已有 011 的库只执行 018 一次，新库用最新版 001/011，不重复执行 018。详见 诊断任务实施计划 和 [诊断方案设计与接口](项目迭代/诊断-方案设计与接口-说明.md)。下一步待确认后实现创建快照与指定渠道执行；自动重试、取消、定时和报告后续处理。暂存发布客户端改动保留，未提交。

- 用户确认去掉宽泛的模型前缀判断：删除 temperatureExcludedModelPrefixes 及接口字段，随机性改为可选，留空提交/保存 null 且不发送，填写原值由接口校验。删除后台补 0.3；实体温度字段允许清空，启停改为只更新 enabled 避免连带清空温度。017 已本地执行并同步 001/007，已有值保留；真实 MySQL 事务验证 NULL 写入后回滚。bean6 页面及构建资源已更新，29 项相关独立 JUnit、Node VM 和 diff 检查通过。Java 服务尚未重启，旧服务仍可能补默认值，使用新规则前须重启。此条替代上轮前缀过滤，无外部模型联调。

- 按用户要求，大模型 strategy 及 template 目录的单行 if 分支统一补齐花括号，包括 throw/continue/return 和参数赋值；只调整写法，逻辑不变。主代码打包与差异检查通过，本次未重复跑测试。

- 纠正 Responses 一律禁用生成参数：模板发送 max_output_tokens 和通常的 temperature；OpenAI 已知推理前缀 gpt-5/o1/o3/o4 当前不传随机性（没有推理模式配置），仅此厂商适用，兼容/豆包正常传参。策略接口返回同一份前缀，页面 bean5 读取规则，避免前后台重复维护；旧服务缺字段时要求重启。构建、28 项相关独立 JUnit（实际 HTTP 参数及引用回读）、Node VM 表单与 diff 检查通过；资源已同步，Java 服务未重启、无数据库变更、未做真实厂商联调。此条替代上一轮 Responses 全禁用规则。

- 修复模型页面与真实请求不一致：移除渠道超时输入及 timeoutSeconds/sslVerify 提交；生成随机性/token 仅普通 Chat 可编辑并发送，Responses/Mock/OpenAI gpt-5-search-api 当前不发送，页面禁用并明确提示。制题超时错误改为检查统一 HTTP 配置。bean4 资源已在 8010 HTTP 回读确认；主代码构建、28 项相关独立 JUnit、Node VM 表单切换/提交、JS 语法和差异检查通过。没有新增数据或真实模型调用，新 Java 错误提示需重启；方案渠道有效性检查本次未扩展。

- 本轮模型/方案创建评审：确认渠道 HTTP 参数已不生效但页面仍可填写、Responses 生成参数未发送、制题超时提示仍指向渠道配置、方案保存只核验启用未核验实际策略存在。详见 模型与诊断方案创建检查。8010 三个列表 GET 200；未修改业务源码或新建数据，未做本轮创建/外部模型联调。

- 菜单规则按用户最新要求调整：各页面仅为当前高亮链接所在分组添加 open，其他组默认收起。已同步 target/classes，HTTP 验证 8010 全部 11 页面均仅展开当前所在分组；无需脚本或状态缓存。此条替代此前全部收起规则，旧 jar 实例仍未重启。

- 用户反馈菜单未生效：实测 8010/8014/8015 仍返回旧 HTML（4 组均 open）。已运行 Maven resources:resources 更新 IDE 8010 使用的 target/classes 资源，HTTP 回读全部 11 页面/44 组无 open。8014/8015 是旧 jar 实例，未重启，仍使用旧菜单；未做浏览器点击验证。

- 管理后台 11 个页面的 44 个侧栏菜单分组已去掉 open 属性，初次加载默认收起，仍可点击展开，保留当前菜单高亮。未引入状态缓存或脚本；源码扫描确认没有默认展开残留，差异检查通过。本次未执行浏览器验证，运行服务需加载最新 HTML。

- 移除 RequestConfig.Builder 已弃用的 setConnectTimeout，连接建立超时改由连接池 ConnectionConfig 管理；获取连接/响应超时仍在 RequestConfig。配置值及调用契约不变，Java 17 打包及差异检查通过，本次未重复运行测试。

- 用户进一步要求提前注册具名 Bean、使用处直接注入：已改为 @Bean("llmRestTemplateWithTimeout") 和 llmHttpClient，两个协议模板 @Resource 按名称注入。删除动态创建方法、默认 Bean 和双客户端生命周期代码；超时/证书统一取 application.yml 的 http.llm。渠道 timeoutSeconds/sslVerify 仍保留但不影响 HTTP，页面清理待后续处理；主代码构建、25 项相关独立 JUnit 和差异检查通过。无数据库迁移、服务未重启。此条替代下述动态超时/双池说明。

- 已按用户确认改为 infrastructure/config/RestTemplateConfig 共用 RestTemplate + HttpClient 5 连接池，删除 LlmHttpClientFactory。默认 Bean 和按超时创建的轻量客户端共用池；证书策略分池、默认校验、禁用重试/重定向/Cookie，Spring 关闭资源。两个协议模板 @Resource 注入，认证/请求体/引用规则不变。Java 17 构建、25 项相关独立 JUnit 通过（实际 TCP 复用、独立超时及协议 HTTP 回读）；常规测试仍受 WhatsAppDemo 依赖阻断。本轮未重启服务、未改数据库、未做真实模型/TLS 联调，见 共用HTTP连接池。

- 按用户要求补齐 strategy 及 template 共 12 个 Java 文件的类、方法、参数和关键流程注释；说明通用 Bean 用途、厂商搜索参数边界、Mock 非自动降级、引用来源和证书配置。修正模板的旧 SDK/官方渠道描述，并如实注明当前 Responses 基础请求不发送生成参数。本轮仅注释变更，主代码打包及差异检查通过；之前包迁移导致的 5 处测试访问错误仍待修复，未宣称测试通过。

- 用户将协议模板/接口/共用工具移入 strategy.template，主源码引用同步且 Java 17 跳过测试打包通过；LlmSearchRequestTest 独立编译确认 5 处跨包访问错误。仅做评审，尚未修复测试；建议厂商参数通过本地 HTTP 检验，解析测试迁到 template 同包，不放宽生产方法权限。数据库/Bean 名无需改动，见 策略模板迁移检查。

- 模型列表已拆分渠道名称/渠道编码，新增接口协议独立列，策略列展示 Bean 名。协议使用接口推导值，不增加数据库字段；未知策略显示“策略未注册”。表头/行/空状态统一 10 列，保持横向滚动，移除旧编码副标题样式；模型脚本和样式版本 20261013-bean3。JS 语法及差异检查通过，本次未执行浏览器验证，运行服务需加载最新静态资源。

- 清理复查：删除无引用的 LLMProviderName。发现 Responses 请求未使用页面配置的 temperature/maxTokens、末尾斜杠处理与 Chat 不一致及旧注释/文档残留，详见 大模型清理复查。这些问题尚未修复；本次仅引用扫描和差异检查，未重新构建或联调。

- 当前设计已收敛：geo_llm_channel 直接保存 strategy_bean_name，LLMStrategyRouter/配置校验/页面选项使用 Spring 注入的 Map<String, LLMStrategy>。自建 LLMStrategyRegistry 及 strategyType/strategyCode/strategyName 方法全部删除，不反射、不手工注册、不降级。
- LLMStrategy 只保留 query 和 protocolType。两个协议父类复用 HTTP、基础请求与引用解析；实际子策略处理厂商参数。已按用户要求删除策略名称枚举及 strategyName 响应字段，策略选项只返回 beanName/protocolType；模型列表和诊断方案展示直接使用 Bean 名。重命名 Bean 要迁移数据库。未知 Bean 在保存/调用前拒绝，查询仍可回读并修复配置。
- 本次静态版本 models 为 20261013-bean2，diagnosis-plans 为 20261013-plan12；Java 17 构建、33 项相关测试（含 MVC 接口不再返回名称字段）、两个 JS 语法检查及 diff 检查通过。无数据库迁移，运行实例尚未重启，未做本轮浏览器或外部厂商联调。
- 路由进一步清理：selectOne + 固定 LIMIT 1 选渠道，直接把 GeoLlmChannelEntity 交给策略，删除 LLMConnectionConfig、配置复制、单独密钥传参和解析方法。远程空密钥、未知 Bean、已启用筛选、score/ID 顺序、失败不降级均保留。实体密钥仍不参与 toString 或接口响应。
- 删除未使用的 LangChain4j HTTP 方法及三个依赖；测试入口直接调用 LLMClient，删除 TestLLMBusiness、LLMQueryService 两层纯转发。保留 LLMClient 的异常边界和两个协议父类，不为减少文件数破坏职责。
- 六个实际 Bean：compatibleChatCompletionsApiStrategy、compatibleResponsesApiStrategy、openAiChatCompletionsApiStrategy、openAiResponsesApiStrategy、doubaoResponsesApiStrategy、mockLlmStrategy。普通兼容与原生联网行为保持不变；Kimi/DeepSeek 独立检索未实现，不建立空厂商策略。
- 016 迁移已本地执行，旧 strategy_code 改名并映射成 Bean 名；原六条渠道及凭据、地址、模型、启用状态保留，仅 ID 6 启用。001/007 同步新字段，历史执行快照不修改；新库不要执行旧协议/编码增量。接入与迁移见 [大模型联网接入说明](项目迭代/大模型-各厂商联网接入-参考.md)。
- 页面保存 strategyBeanName，选项来自实际 Bean Map，直接显示选中 Bean 名和推导协议；资源版本 bean1。8014 已重新启动加载新版。真实 MySQL/API 验证通过，浏览器创建/列表/编辑回读通过；临时渠道 ID 16 已按唯一标识清理。
- Java 17 clean 后打包通过，29 项相关 JUnit 全部通过，新增远程空密钥调用前拦截；覆盖 Spring Map、渠道筛选、单次查询、失败不换模型与 HTTP 引用回读。无被删除类/SDK的代码残留引用，diff 检查通过。常规全量测试仍受 WhatsAppDemo 无关依赖阻断，相关测试使用独立编译/JUnit Launcher。
- 8015 加载路由清理版；真实 MySQL/API 创建高优先级 Mock 临时渠道并验证原 /test/llmQuery 成功，不调用外部模型，临时渠道 ID 17 已精确清理。8014 仍是上轮 Bean 配置版，原 IDE 未重启；本轮无数据库迁移。真实厂商搜索仍待联调。
- 原 IDE 实例未重启，需重启读取新表结构。真实厂商账号权限、联网执行与引用质量未验证；用户已暂存的发布客户端改动保留，未提交。

- 新增 geo_diagnosis_plan_exec_record、geo_diagnosis_plan_exec_record_result：一次执行与逐次回答，配套完整表名对应实体/DAO，011 增量与 001 初始化同步，本地 MySQL 已建表。快照 JSON 不包含凭据；结果唯一键为执行记录＋问题序号＋渠道＋重复序号。问题/渠道 ID 不加外键，避免方案编辑重建问题影响历史结果；执行记录与方案、结果与执行记录使用限制删除的外键。
- 本轮范围仅存储结构，未新增执行服务、接口、定时调度或页面。Java 17 离线编译成功，真实 MySQL 事务内插入并回读两层记录及 JSON 成功，测试数据已回滚，diff 检查通过。运行实例未重启，尚未验证 DAO 运行时读写。下一步实现创建执行记录、冻结非敏感快照及逐次调用落库。

- 查看方案的信息区改成浅色紧凑卡片：名称、项目、重复次数三列，渠道占整行；窄屏单列，维持只读。资源版本 plan8，JS 语法与差异检查通过。

- 问题表进一步压缩：输入框默认高度 30px，单元格上下间距 4px，下拉框同步缩小；保留正文滚动与手动拉高。资源版本 plan7。

- 候选问题表的「选用」列移到最左侧，列宽同步调整，方案问题表维持原顺序；资源版本 plan6。JS 语法与差异检查通过。

- 最新页面规则：列表分开「查看」「编辑」；查看以纯文本展示配置和问题，不提供修改或保存入口，仍支持分页。创建与编辑 API 保存成功即自动关闭弹窗并刷新列表；保存失败保留输入，列表刷新失败单独提示已保存。静态版本 plan5。
- 本轮浏览器实测：查看问题区无输入控件，生成和保存入口隐藏；临时方案 ID 7 的创建、编辑均保存后自动关闭，重新查看确认编辑内容。临时测试方案已清理，用户方案 ID 5 保留。JS 语法及 git diff --check 通过。

- 用户已确认实现方案页面和后台，关联项目、独立问题集合、显式被测渠道和重复次数；本轮不实现任务执行和报告。
- 已实现 /diagnosis-plans 创建、编辑、详情、名称筛选与分页；/generate-questions 基于项目资料生成候选，仅返回、不落库。页面支持审核、勾选加入、人工问题、来源/意图/品牌范围/语言编辑、删除、去重和采样规模预览。
- 本轮按用户要求把创建、查看／编辑改成原生 dialog 弹窗，主页面保留列表；支持遮罩、内部滚动、固定头部与操作区，弹窗内显示消息和未保存确认。后台接口不变。静态版本 plan2，8013 运行资源已同步。
- 弹窗验证：创建窗口、窄屏布局及未修改时 Escape 关闭已实际验证，JS 语法及差异检查通过。验证旧 window.confirm 时原生提示阻塞浏览器输入，已替换为弹窗内确认；旧提示需要用户点击取消。替换后的确认及弹窗保存／回读交互尚未完成复测，不宣称全部浏览器回归通过。
- 数据为 geo_diagnosis_plan、geo_diagnosis_plan_question、geo_diagnosis_plan_channel，010 增量 SQL 和 001 初始化同步，本地 MySQL 已执行。聚合事务保存，编辑锁定方案后替换集合；子项失败整体回滚。
- 沿用 @Resource、显式字段映射、完整表名对应实体/DAO。原空 QuestionGenerateBusiness 删除，QuestionGenerateService 已实现实际制题；架构和接口见 [诊断方案设计与接口](项目迭代/诊断-方案设计与接口-说明.md)。
- 验证：全量 266 项单元测试通过；真实 MySQL/API 创建、修改、回读、筛选、非法输入与 404 通过。临时触发器模拟子项插入失败，验证原方案、原问题、原渠道及更新时间完整回滚；触发器已清理。
- 浏览器验证创建、保存、编辑回读、人工问题保留、候选勾选和去重、采样量更新。候选成功链路由本地 OpenAI-compatible 测试替身验证，不算真实模型成功。现有 custom 渠道真实调用失败，异常为 SSLHandshakeException，未关闭证书校验或修改用户渠道。
- 验证结束后所有临时 QA 方案、渠道、触发器已按精确标识清理，本地方案表为零条；本地模型替身已停止。SQL 显式设置 utf8mb4，本轮三张表的中文注释已修正并核验。
- 原 IDE 8010 未重启，新 Java 接口需重启后使用；独立 8013 保留运行供页面预览。用户已暂存的头条、小红书改动保留，未提交；最终 266 项测试、JS 语法、git diff --check 均通过。
- 下一步：恢复真实模型渠道连接后验证问题质量；后续任务冻结项目、问题及非敏感渠道配置，独立执行采样，不向被测模型注入项目背景。
- 生成失败截图排查更新：当前默认 custom 渠道重新实测 HTTP 200，返回 12 条经校验的真实候选，仅生成、不落库。先前日志的 SSLHandshakeException 不能证明截图那次的确切原因。接口现按异常类型区分 HTTPS、无法连接、超时和候选格式错误，按钮旁保留实际安全提示，不输出远程异常原文。静态版本更新 plan3。
- 问题集合改为紧凑行内表格：正文、来源、意图、品牌范围、语言和删除在同一行，候选区沿用同样布局；问题每页 20 条并支持跳页，完整集合仍一起保存，新建问题或追加候选跳至新增位置。静态版本 plan4，8013 已同步。
- 使用 100 条临时问题验证 20 行一页、直接跳第 5 页、首条跨页修改、整体保存及关闭；API 回读确认 100 条完整保留。当前仍每次生成最多 30 条，可多次追加，单个方案最多 200 条，本轮未改变生成接口规模。用户方案 ID 5 保留；临时 QA 方案 ID 6 在验证后精确清理。
- 错误提示验证：全量 269 项测试通过，新增覆盖嵌套 TLS 错误、超时、非法候选与异常原文隔离；JS 语法和 diff 检查通过。自有 8013 已重启加载新处理器，实际 HTTP 502 和 plan3 资源已验证；没有修改用户模型配置，没有关闭证书校验。

## 1. 项目概述与当前目标

本项目是独立的 GEO 内容管理服务：录入内容、调用大模型优化、保存优化记录、确认最终稿、逐平台预发布草稿，并记录状态与平台返回值。`prePublish` 是创建草稿；`publish` 是将已有草稿公开发布，不能混为一谈。

**当前开发主线**：把仍通过 Wechatsync CLI 预发布的平台逐步迁移到自有 Playwright 客户端，并使用数据库保存的浏览器登录会话。用户要求优先完成已有登录态的平台，不能只改一两个便宣称“全改”。每个平台应取得真实可核验的草稿结果；没有有效登录态、账号权限或平台成功信号时，明确保留未完成状态。截至本次，简书已按 CSDN/知乎模式完成预发布代码迁移与单元测试，真实平台联调待已登录会话验证；其余仍走 Wechatsync 的已登录平台逐个进行。

## 2. 技术栈与项目结构

| 项目 | 当前仓库事实 |
|---|---|
| 构建 | 独立 Maven 工程；根目录 `pom.xml` 的 artifactId 为 `colorful-geo-mgmt`，版本 `1.0.0-SNAPSHOT`，Spring Boot Maven 插件已配置。不是原 `colorful-source` 多模块工程。 |
| 运行 | Java 17、Spring Boot 3.2.0；入口 `org.huangry.colorful.geo.GeoBoot`；默认 HTTP 端口 8010。 |
| 数据 | MySQL、MyBatis-Plus 3.5.17；SQL 在 `src/main/resources/db/mysql/`，本地容器说明见 `docker/README.md`。 |
| 浏览器/AI | Playwright Java 1.58.0；LangChain4j 1.10.0；另有 Lombok、Fastjson、WhatsAppWeb4j 依赖。依赖存在不代表对应平台能力已联调。 |

- `application/content/` 编排优化与发布记录；`domain/service/` 承载业务服务。
- `infrastructure/client/login/` 处理浏览器登录；`infrastructure/client/playwright/` 管理浏览器任务；`infrastructure/client/publish/browser/` 执行平台页面动作；`infrastructure/client/publish/strategy/browser/` 路由平台策略。
- `infrastructure/client/wechatsync/` 是尚有引用的旧通道；`infrastructure/repository/` 与 `entity/` 是持久化层。
- `presentation/controller/` 暴露接口；`src/main/resources/static/admin/` 是同服务端口的管理页。
- 详细部署与设计以 `src/main/resources/生产部署SOP.md`、`src/main/resources/config/`、`.doc/` 和当前代码为准；发现旧路径或旧类名时先核实，不照搬。

## 3. 当前进度

### 已完成（代码层面）

- 知乎已使用数据库 Playwright 会话实现草稿创建与已有草稿发布的浏览器客户端。**本次交接未重新执行真实公开发布验证**。
- CSDN、微信公众号已具有自有浏览器客户端和预发布策略；历史联调曾独立创建并回读测试草稿。它们的实际公开发布仍未接入，历史实验不能代替当前 Java 服务端到端验证。
- 简书已完成预发布代码迁移：新增 `JianshuBrowserClient`（恢复 DB 登录态、建草稿、重开回读）与 `JianshuPublicationStrategy`（改 `extends AbstractPublicationStrategy`，弃用 Wechatsync 基类），并补 `JianshuBrowserClientTest`/`JianshuPublicationStrategyTest` 单元测试。编辑器选择器依据简书写作页结构与既有实验（note id `144599844`）推断，未经过本次已登录会话实测，标注“待真实联调”。真实联调前不得宣称草稿成功。
- **百家号、掘金、今日头条、微博预发布代码迁移已完成**（2026-10-07 晚，未提交）：各自新增 `XxxBrowserClient`（恢复 DB 登录态、建草稿、回读校验）与改写 `XxxPublicationStrategy`（改 `extends AbstractPublicationStrategy`，弃用 Wechatsync 基类），并各补 `XxxBrowserClientTest`/`XxxPublicationStrategyTest` 单元测试。选择器来自 `.doc/平台发文入口与选择器.md` 的真实只读探索；草稿 ID 提取与回读校验对百家号/今日头条/微博采用页内软校验（草稿 URL 形态待真实联调确认），掘金按 URL 跳转 `/editor/drafts/{id}` 回读。全部标注“待真实联调”，真实联调前不得宣称草稿成功。
- 迁移后项目的根 `pom.xml` 已使用 Spring Boot starter parent、独立 artifactId 和 Spring Boot Maven 插件；本次不改 POM 或业务代码。
- **小红书已按自管模式重新接入（2026-10-09 晚，未提交）**：与用户确认"全面剔除 Wechatsync 后恢复小红书"后，新增 `XiaohongshuBrowserClient`（恢复 DB 登录态、进创作中心→发布笔记→写长文→新的创作、填标题 textarea 与正文 ProseMirror、离开编辑器前页内回读、`暂存离开` 存草稿）+ 改写 `XiaohongshuPublicationStrategy`（`extends AbstractPublicationStrategy`，`platformType()=XIAOHONGSHU`，`execPublish` 暂抛"小红书草稿公开发布暂未接入"）；并补 `XiaohongshuPublicationStrategyTest`。登录态走 `platform_browser_login`（须 `LOGGED_IN`），与 8 个已自管平台一致。长文草稿 id 进 URL 与否待真实联调确认，无法提取时 `remoteContentId` 返回 null（与微博一致）。`mvn -o clean test` 全量 **216** 通过（原 215 + 新增 1）；`TestControllerPublicationTest` 已覆盖 `XIAOHONGSHU` 路由返回 `DRAFT_CREATED`。**长文"发布"按钮仍待真实联调确认，发布能力未实现**。
- **「平台登录状态」管理页已清理并入「浏览器登录管理」（2026-10-09）**：原 `admin/index.html` + `login-status.js` 是 Wechatsync 时代的只读登录态展示，与 `browser-login.html`（真正的浏览器登录管理后台，遍历全部平台、可登录/登出/最近检测）功能重叠且文案过时（残留"请检查 Chrome、文章同步助手及桥接连接"）。已彻底清理：删除 `index.html`/`login-status.js` 与前端点 `/publication/platforms/login-status`、`PublicationPlatformLoginService.listPlatformLoginStatuses()`、`PlatformLoginStatus` 模型，删除 `PublicationPlatformLoginServiceTest` 整文件并移除 `PublicationPlatformControllerTest` 的 login-status 分支；`contents.html`/`publications.html`/`browser-login.html` 的"平台登录状态"导航项统一并入"浏览器登录管理"，`GeoBoot` 入口日志改为 `browser-login.html`。`PublicationPlatformLoginService` 仅保留 `listConfiguredPlatforms()`（发布页选项仍依赖 `/publication/platforms`）。`mvn -o clean test` 全量 **213** 通过（216 − 3 个被删用例）。

### 进行中 / 待验证

- ~~当前代码中仍有 19 个具体策略继承 `AbstractWechatsyncPrePublicationStrategy`~~ **（已解决，2026-10-09）**：Wechatsync 通道已于 2026-10-09 全面剔除，19 个 Wechatsync 平台策略子类与基础设施全部删除；仅保留 9 个自管 Playwright 平台（知乎、百家号、掘金、今日头条、微博、简书、微信公众号、CSDN、小红书）。小红书为本次新按自管模式重新接入（见上方"已完成"）。其余 B 站、搜狐号、抖音等 18 个平台仍待按需自实现，不等于都有有效登录态或可以发文。
- 2026-10-07 14:24 的历史数据库快照曾显示 11 个 `LOGGED_IN` 平台：百家号、B 站、CSDN、简书、掘金、搜狐号、今日头条、微信公众号、微博、小红书、知乎。其中当时仍待 Java 迁移的 8 个是百家号、B 站、简书、掘金、搜狐号、今日头条、微博、小红书；**简书及百家号、掘金、今日头条、微博已于本次完成代码迁移（预发布）**，实际联调待验证。剩余 3 个（B 站、搜狐号、小红书）仍待迁移。**登录状态可能变化，本次没有重新查询数据库，接手必须复核。**
- 简书有过独立 Playwright 草稿创建与回读实验，本次已落到 Java 策略，但浏览器编辑器选择器仍需已登录会话实测确认。其他平台曾遇到账号权限、风控、编辑器加载或保存失败等问题；具体障碍应重新复现，不把旧观察当成恒定结论。
- **2026-10-07 真实探索（只读）**：重新查询数据库，7 个待迁移平台全部 `LOGGED_IN`；用其 Playwright 登录态在真实 Chromium 中逐个打开创作后台，已定位各平台**真实的发文入口 URL 与编辑器选择器**，详见 [.doc/平台发文入口与选择器.md](项目迭代/内容投放-平台发文入口与选择器-参考.md)。关键结论：百家号 `data-testid=news-title-input`／`publish-btn`；掘金 `input.title-input`＋CodeMirror；今日头条 `div.ProseMirror`＋`预览并发布`；微博分「短微博 composer」与「头条文章 `card.weibo.com/article/v5/editor`」；B 站专栏编辑器在 iframe `york/read-editor`（需 LV1+）；**搜狐号账号未实名，仅能发动态、文章被实名门槛阻断**；**小红书无纯文本文章（图文须带图，另有「写长文」）**。探索阶段未执行任何真实存草稿／发布，未产生平台草稿。
- **2026-10-07 晚真实预发布联调（发布 #16/#17/#18）三条均未成功，已用真实登录态复现根因**（DB 实证：三条记录均为 20:57–20:59，耗时 ≈30s 超时＋启动；全表 `WEIBO`=0 条）。详见 [.doc/平台发文入口与选择器.md](项目迭代/内容投放-平台发文入口与选择器-参考.md) §4：
  - **百家号 #18**（status=5 预发布失败，reason「编辑器无法打开」）＝ **误报，代码 bug**。截图证明编辑器正常打开；正文在 UEditor 的 iframe 内，客户端 `BODY_SELECTOR` 取 `.nth(1)` 实际 count=0（主文档只有标题 1 个 contenteditable），30s 超时被错归为「编辑器打不开」，与登录态/网络无关。
  - **今日头条 #17**（status=1 预发布中/未知，reason「草稿结果未确认」）＝ **误报，代码 bug**。默认视口 1280×720 下编辑页自动弹出「头条创作助手」抽屉＋全屏遮罩 `div.byte-drawer-mask`，拦截正文 `click()`（`fill()` 不受影响故标题已填、卡在正文点击），30s 超时、无草稿产出。另侧栏提示「请完善账号信息」、编辑页会载入历史草稿。
  - **掘金 #16**（status=1，reason「草稿结果未确认」）＝ **账号阻碍＋代码 bug**。`article_draft/create` 返回 `403 must bind phone`（账号未绑手机号）；且客户端用「URL 跳转 `/editor/drafts/{id}`」判成功，但掘金编辑页 URL 不跳转，判据本身必然超时。
  - **代码修复已于 2026-10-08 落到对应 `BrowserClient`（已离线编译全工程通过、9 个相关单测绿灯），待真实联调验收**：①`BaijiahaoBrowserClient` 正文改 `findUEditorFrame` 按 frame 定位 UEditor iframe 的 body（不再用主文档 `.nth(1)`）；②`ToutiaoBrowserClient` 新增 `dismissAssistantDrawer` 在导航后关闭「头条创作助手」抽屉与 `byte-drawer-mask` 遮罩、正文 click 前清理遮挡；③`JuejinBrowserClient` 改用 `page.onResponse` 捕获 `article_draft/create` 响应、按 `err_no` 判定成功，并把 `403 must bind phone` 明确映射为 `PublicationClientException`（确定失败，status=5），不再依赖永不跳转的 URL。④`draftMayExist` 语义未变，但选择器/遮罩修正后正常分支不再误报。
  - 账号侧：掘金须先绑手机，否则代码改完也无法真正建草稿；头条侧栏提示完善账号信息；已清理头条联调残留草稿。
  - **微博在本次批次未产生任何发布记录（全表 `WEIBO`=0 条）——已确认非代码 bug**：微博策略 `WeiboPublicationStrategy` 是正常 `@Component`（`platformType()=WEIBO`），`/publication/platforms` 会把微博列入可选平台；而 `ContentPublishBusiness.prePublish` 会为每个 `platformTypes` 中的平台先建初始化记录再跑策略。微博=0 说明那次批次的 `platformTypes` 根本没包含 WEIBO，属于批次选择问题，下次联调在平台勾选里加上微博即可（其客户端与策略均已就绪）。
- **2026-10-08 第二轮真实联调（#19–#26）与三处跟进修复（已编译+单测通过，待第三轮验收）**：知乎、**今日头条成功（遮罩修复生效）**；简书/百家号/掘金的失败经真实登录态复现均为"草稿已建成但判定错误"或"推断选择器不存在"，详见 [.doc/平台发文入口与选择器.md](项目迭代/内容投放-平台发文入口与选择器-参考.md) §4.7：
  - `BaijiahaoBrowserClient`：回读比较前归一化（UEditor 会在正文后追加含零宽字符 `\u200D` 的空段落，严格相等把已保存草稿误判为未回读）。
  - `JuejinBrowserClient`：成功响应字段实测为 `data.id`（不存在 `data.draft_id`），已加回退。
  - `JianshuBrowserClient`：按真实 DOM 重写——写作页 hash 路由且自动打开旧笔记（URL 已含 `notes/{id}`，须与新建 id 区分）、无 contenteditable/「请输入标题」、正文是 `textarea#arthur-editor`；已用真实会话完成端到端实测并清理测试笔记。
  - 小红书/B 站「未登录」为预期失败（**当时**）：仍未迁移、走 Wechatsync 通道（其 Chrome 登录态无这两个平台）；**小红书已于 2026-10-09 按自管模式重新接入（写长文建草稿），B 站仍待自实现**；微博连续两轮未纳入批次勾选。

### 未完成

- 上述仍有有效登录态的平台逐个迁移、单测和 Java 服务真实预发布验收；不能靠页面打开或 HTTP 200 认定草稿成功。
- 除知乎外的平台真实公开发布及其页面/应用层完整链路，尚不能宣称完成。
- 已无 Wechatsync 残留：源码、配置文档（`config/wechatsync.md` 已删）、部署 SOP 与 SQL 注释均已清理；`config/` 目录仅剩 `browser-login.md` 与 `zhihu-publish.md`。被移除的 19 个 Wechatsync 平台策略子类后续如需恢复，按已自管的 9 个平台模式（知乎、百家号、掘金、今日头条、微博、简书、微信公众号、CSDN、小红书）新建 `XxxBrowserClient` + 改 `extends AbstractPublicationStrategy`，并补真实联调（其中小红书已于 2026-10-09 按此模式恢复，剩余 B 站、搜狐号、抖音等 18 个仍待自实现）。

## 4. 关键决策与约束

- 应用层管理内容记录和状态；每平台策略负责选择能力，平台浏览器客户端负责页面差异；`PlaywrightBrowserComponent` 只提供浏览器基础能力，不收纳平台选择器。
- 当前一个平台一个账号；`platform_browser_login` 保存 Playwright `storage_state`。登录状态快照可能过期，执行前需真实访问校验。账号口令、验证码不作为发布记录保存。
- `content_publish_record.content_optimization_record_id` 关联优化记录 ID，不强制数据库外键；用户确认最终稿后再创建逐平台发布记录，保留确认稿快照。
- 发布状态按 `ContentPublishRecordStatus` 与现有表/接口定义执行。结果无法确认时不得伪报成功，也不得自动重试可能已提交的草稿或公开发布。
- 不把联调稿公开发布；第三方平台可能存在账号资质、滑块、短信或网络限制，不绕过风控。
- 不凭代码生成量判断完成。每个平台至少要验证会话恢复、草稿创建、平台返回 ID/链接或等价成功信号，以及重开同一草稿回读标题和正文。无法达到时写清阻碍与证据。
- 不自动升级依赖、改现有平台/状态枚举编码、表名或公共 `prePublish`/`publish` 契约；如确需变更，先评估页面、数据库和调用方兼容性。
- 仓库中的运行配置可能含敏感值。不要把配置值、Cookie、`storage_state`、后台 token 复制到文档、日志或答复中。

## 5. Git 与本轮改动

- 分支 `20261007_pre_publish`；最近提交依次为 `85b4003 commit`、`8541bf1 项目独立：迁移与拆分`、`54ee63d Initial commit`。提交标题不足以说明实现，以 `git show` 为准。
- **GPT 本轮（文档）**：新增根目录 `AGENTS.md`、更新 `.doc/HANDOFF.md` 为新仓库状态；未改业务代码、POM、数据库或运行配置，未提交。
- **WorkBuddy 本轮（代码，2026-10-07，未提交）**：完成简书预发布迁移。
  - 新增 `src/main/java/.../publish/browser/jianshu/JianshuBrowserClient.java`：恢复 DB 登录态、建草稿、重开回读；选择器标注“待真实联调”。
  - 改写 `src/main/java/.../publish/strategy/browser/jianshu/JianshuPublicationStrategy.java`：改 `extends AbstractPublicationStrategy`，注入 `JianshuBrowserClient`，弃用 Wechatsync 基类；`execPublish` 仍抛“暂未接入”。
  - 新增 `src/test/java/.../browser/jianshu/JianshuBrowserClientTest.java`、`.../strategy/browser/jianshu/JianshuPublicationStrategyTest.java`。
  - 修改 `src/test/java/.../browser/WechatsyncPrePublicationStrategyTest.java`：移除简书案例、断言计数 24→23（简书已不再继承 Wechatsync 基类）。
  - 验证：`mvn -o test -Dtest=JianshuBrowserClientTest,JianshuPublicationStrategyTest,WechatsyncPrePublicationStrategyTest` 全部通过；全量 `mvn -o test` 结果为 225/226 通过，唯一失败是 `WechatsyncClientTest.登录检查超时时不应同步正文`（测 `WechatsyncClient` 登录检查超时文案，与简书改动无关，属独立仓库未重跑测试的预存问题，待单独排查）。
  - 风险：简书编辑器选择器未实测，真实联调前不得宣称草稿成功；接手须复核数据库 `LOGGED_IN` 与简书写作页实际结构。
- **WorkBuddy 本轮（代码，2026-10-09 晚，未提交）：接入小红书自管草稿通道**。
  - 新增 `src/main/java/.../publish/browser/xiaohongshu/XiaohongshuBrowserClient.java`：恢复 DB 登录态（`XIAOHONGSHU` 须 `LOGGED_IN` + 可恢复 storage_state JSON）、进创作中心→发布笔记→写长文 tab→新的创作、填标题（`textarea[placeholder="输入标题"]`）与正文（`div.tiptap.ProseMirror`，聚焦后 `keyboard().insertText`）、**离开编辑器前页内回读标题与正文**、点「暂存离开」存草稿；长文草稿 id 无法可靠提取时 `remoteContentId` 返回 null（与微博一致）。
  - 新增 `src/main/java/.../publish/strategy/browser/xiaohongshu/XiaohongshuPublicationStrategy.java`：`extends AbstractPublicationStrategy`，`platformType()=XIAOHONGSHU`；`execPrePublish` 委托客户端，`execPublish` 暂抛"小红书草稿公开发布暂未接入"（长文"发布"按钮待真实联调确认）。`@Component` 自动接入 `PublicationPlatformStrategyRouter` 与 `listConfiguredPlatforms`，前端 `/publication/platforms` 自动露出、登录态列表自动纳入。
  - 新增 `src/test/java/.../strategy/browser/xiaohongshu/XiaohongshuPublicationStrategyTest.java`（断言返回 `DRAFT_CREATED` 并透传 `draftUrl`/`remoteContentId`）。
  - 验证：`mvn -o clean test` 全量 **216** 通过（原 215 + 新增 1）；`TestControllerPublicationTest` 覆盖 `platform=XIAOHONGSHU` 路由返回 `DRAFT_CREATED`。
  - 风险：写长文选择器（`button:has-text('发布笔记')`、`.creator-tab:has-text('写长文')`、`button.new-btn`、标题/正文、`暂存离开`）来自只读探索记录，未在本账号真实会话实测；长文草稿是否真正落库以小红书草稿箱核对为准，发布能力未实现。
- **WorkBuddy 本轮（代码，2026-10-09，未提交）：东方财富按自管模式接入并真实验证（草稿能力）**。
  - 新增 `EastmoneyPublicationStrategy`（`extends AbstractPublicationStrategy`，`platformType()=EASTMONEY`，`@Component`）与 `EastmoneyBrowserClient`；`execPublish` 暂抛"东方财富草稿公开发布暂未接入"。`@Component` 自动接入路由与 `listConfiguredPlatforms`，前端 `/publication/platforms` 与登录态列表自动露出东方财富。
  - **已真实验证**：用户在「浏览器登录管理」登录东方财富后，`platform_browser_login` 出现 `EASTMONEY=LOGGED_IN`（账号名 股友15R258878p，storage_state 5887 字符）。用 `geo-explore-harness`（真实 macOS headless Chromium + 真实 storage_state）探索并跑通完整链路：创作平台入口 `mp.eastmoney.com/collect/pc_article/index.html#/`、标题 `input[placeholder="标题(1-64字)"]`、正文 `div.ProseMirror.cfh_editor_area`（ProseMirror，聚焦后 `insertText`）、保存「保存并预览」后出现「草稿已保存」、页内回读 56 字正文；重载编辑器出现「您有一篇未编辑的文章」旧草稿提示、点「点击载入」可恢复原稿——即服务端已落库。生产 `createDraftInBrowser` 据此实现（含旧草稿提示处理：载入→清空→重写→保存→回读），`remoteContentId` 取 null（单活跃草稿模型，hash 路由无 id）。**非凭印象推断，已在真实浏览器跑通**。
  - 新增 `EastmoneyPublicationStrategyTest`（断言返回 `DRAFT_CREATED` 并透传 `draftUrl`/`remoteContentId`）。
  - 验证：`mvn -o clean test` 全量 **214** 通过（含路由唯一性与 `TestControllerPublicationTest` 的 `platform=EASTMONEY` 路由命中）；真实浏览器联调在沙箱外 macOS 环境跑通。
  - 待办：`execPublish` 在发布按钮真实确认前保持"暂未接入"；若需发布，先确认编辑器发布触发方式并从保存后状态捕获草稿 id 才能重开草稿。详见 `.doc/平台发文入口与选择器.md` §EASTMONEY。
  - **更正（2026-10-09 稍后）**：上面第 93 条的"已真实验证"仅证明 **Node 探索脚本**跑通；生产 `EastmoneyBrowserClient` 里有**两个 bug 从未被执行到**，导致 UI 上长期显示「预发布中／待核对 · 东方财富草稿结果未确认，请核对草稿箱，勿直接重试」：
    1. 保存按钮用 `button:has-text('保存并预览')`，真实元素是 `<div class="button_preview ...">` → 命中 0 个、`click()` 干等 30s 超时（与记录耗时 ~37s 吻合）；
    2. `page.waitForFunction(expr, WaitForFunctionOptions)` 在 Playwright Java 不存在该重载 → 抛 `Unsupported type of argument: Page$WaitForFunctionOptions`。
    两处都在 `draftMayExist=true` 之后抛 PlaywrightException，被包装为"结果未确认"→ `PRE_PUBLISHING(1)`。
  - **修复与复测**：改为 `page.getByText("保存并预览", new Page.GetByTextOptions().setExact(true))` 与 `page.waitForFunction(expr, null, new Page.WaitForFunctionOptions()...)`（"点击载入"同步改为 `getByText` 精确匹配）。用独立 runner 直接调用真实 `EastmoneyBrowserClient.createDraft`（DAO 用动态代理桩注入 DB 真实登录态），返回 `DRAFT_CREATED`、耗时 14.1s；重载编辑器 → 「您有一篇未编辑的文章」→ 点「点击载入」→ 标题逐字匹配、正文 97 字，确认服务端真落库。`mvn -o test` **214** 全绿。
  - **教训**：探索脚本验证通过 ≠ Java 客户端验证通过；两边选择器不同会让生产路径带病上线。后续平台接入必须用真实 Java 调用（或重启后的 HTTP 端点）复测。
  - **注意**：已存在的 `content_publish_record#30`（EASTMONEY, status=1, "东方财富草稿结果未确认…"）是本次 bug 造成的**误报**，并非真的结果不确定；重启应用后重跑预发布即可覆盖，或按 `.doc` 说明手工订正。
- 接手时重新查看 `git status` 与 diff，保留上述未提交改动；未提交前不要自动清理或批量格式化。
- 本次 `rg -n 'TODO|FIXME' src/main/java src/test/java` 未发现命中；这不等于功能已完成。

## 6. 下一步（按优先级）

1. 阅读 `AGENTS.md`、本文件、`.claude/CLAUDE.md` 和相关设计文档；检查 `git status`、最近 diff，核对登录表中的平台及状态，**不要输出 `storage_state`**。对照 24 个旧策略与已有平台客户端列出现时仍可迁移的平台。
2. 简书，及百家号、掘金、今日头条、微博预发布代码迁移已完成（浏览器客户端 + 策略 + 单测），小红书已按自管模式重新接入（写长文建草稿）；真实平台联调待已登录会话验证；历史草稿 ID `144599844` 不得硬编码。验证通过后即可视为该平台示例闭环，再推进其余 2 个（B 站、搜狐号）。
3. 7 个平台的真实编辑入口、标题／正文／保存／发布选择器已在 `.doc/平台发文入口与选择器.md` 记录（只读探索所得）。百家号、掘金、今日头条、微博的自管浏览器客户端与策略代码已完成、单测通过，小红书已接入写长文建草稿，下一步据此做真实联调验收（尤其百家号/今日头条/微博的草稿 URL 与 ID 提取，以及小红书真实账号下的写长文编辑器与"暂存离开"存草稿链路）；**B 站专栏需处理 iframe 且受 LV1+ 限制；搜狐号文章受实名门槛阻断**，按阻碍单列并保持未完成。按"代码完成/单测通过/真实联调通过"分别记录证据，不做空成功实现。
4. 实际公开发布与页面操作单独验收，必须使用明确获准公开的测试内容。Wechatsync 及过时文档已于 2026-10-09 清理，系统草稿能力由自管 Playwright 通道提供。

## 7. 验证与交接方式

- 运行 `mvn -q test`（JDK 17）；数据库启动和连接按 `docker/README.md` 与运行配置。**本次仅编辑文档，未重跑测试**。旧交接记录曾报告 2026-10-07 14:24 有 234 项测试通过，迁移后的当前结果待重新验证。
- 启动 `GeoBoot` 后查看 `/admin/browser-login.html`、`/admin/contents.html`、`/admin/publications.html`；用测试内容核对接口返回、`content_publish_record` 的状态与平台草稿箱实际内容。不要仅用单测证明第三方平台能力。
- 交给另一工具前更新本文件的时间、当前目标、已完成、未完成、实际改动文件、测试命令及结果、风险与第一步；只写已核实事实，未知项标“待确认”。同一目录只允许一个工具正在编辑，平行工作另开 branch/worktree。

## CSDN 预发布修复（Codex，2026-10-09）

- 本次只修改 `CsdnBrowserClient.java`、`CsdnBrowserClientTest.java` 和本交接段落；百家号、今日头条由 WorkBuddy 负责，未改动其文件，也未重启原有 8010 服务。
- 已用数据库 CSDN 登录态复现原 Java 客户端失败。原因：标题未明确确认时保存为“【无标题】”；正文 `fill()` 丢失 Markdown 换行结构；重开草稿后只等正文非空，会提前读到编辑器欢迎内容。逐行 Enter 还会自动续写列表前缀，不能使用。
- 修复：标题按 Enter 确认并等待展示值更新；全选清空正文后，通过编辑器原生 `paste` 事件传入完整纯文本 Markdown；读取 `saveArticle` 的业务 code 和真实 `data.id`；重新打开该草稿，等待标题与完整正文一致。读取高亮编辑器 `textContent`，避免 `innerText` 为段落额外添加空行。
- 平台明确拒绝保存（如 code=400、频率限制）返回具体原因；受理但缺少 ID、回读超时等仍按结果未知处理，不自动重试。
- 验证：JDK 17 下 `mvn -o -q test -Dtest=CsdnBrowserClientTest,CsdnPublicationStrategyTest` **7 项通过**；真实 Java 客户端创建并回读草稿 `167396363` 成功。
- 独立启动当前服务到 8012，调用 `POST /test/prePublish/CSDN` 返回 HTTP 200、`DRAFT_CREATED`、`remoteContentId=167396374`。输入包含空行、列表、Java 代码块，客户端重开后全文核验通过。验证期间只创建测试草稿，未公开发布；这些测试草稿保留在 CSDN 草稿箱。
- 本次未通过内容列表接口创建数据库发布记录，也未测试 CSDN 实际公开发布；公开发布仍未接入。临时 8012 验证服务已停止，原服务需由使用者重新加载本次代码后再调用。

## 今日头条 / 百家号 预发布接入（WorkBuddy，2026-10-09）

- 两平台**代码早已存在**（`ToutiaoBrowserClient`/`BaijiahaoBrowserClient` + 对应策略 + 单测），之前只停留在"修复+单测通过"，未用真实登录态跑通 Java 客户端路径。本次按纪律**真实跑通**：用独立 runner 直接调真实客户端（DAO 以动态代理桩注入 DB 真实登录态；`PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1` + 干净 `PLAYWRIGHT_BROWSERS_PATH` 绕开坏锁），两平台均返回 `DRAFT_CREATED`：
  - 头条：真实账号「天总会晴朗何必悲伤于此时」，14.1s，`remoteContentId=null`（自动保存模型，URL 无 id）。
  - 百家号：真实账号「是瑞瀛呀」，12.6s，`draftUrl` 带 `article_id=...`，`remoteContentId` 正确提取。
- **顺带修了两个会影响全部浏览器的生产环境 bug（与具体平台无关）**：
  1. **代理污染**：`HTTP(S)_PROXY=127.0.0.1:57162`（本机 AI 工具本地代理）被 Chromium 继承，常规网页请求被路由到非通用代理，导致页面加载异常/`launch()` 挂死。修复：`PlaywrightBrowserComponent.openBrowser` 启动 Chromium 加 `--no-proxy-server`；`PlaywrightBrowserComponentTest` mock 同步改为匹配 `launch(LaunchOptions)` 重载。
  2. **百家号草稿 ID 提取**：`DRAFT_ID` 正则原写 `[?&]id=(\d+)`，但真实 URL 是 `&article_id=...`，匹配不到 → `remoteContentId` 永远 null。改为 `[?&]article_id=(\d+)` 后正常提取。
- **坏锁遗留（AI 工具无权限删除受保护目录）**：诊断时多次强杀 Java 进程把 `~/Library/Caches/ms-playwright/__dirlock` 弄成残留锁，导致任何 `Playwright.create()` 都失败（抛 `Failed to create driver`）。用户重启应用前需清理：删除该锁（`rm -rf ~/Library/Caches/ms-playwright/__dirlock`）或给应用加 `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`。当前 8010 应用已停（探测返回 000）。
- 验证：`mvn -o test` **218 全绿 / BUILD SUCCESS**。改动均未 git 提交，分支 `20261007_pre_publish`。
- `execPublish` 对 TOUTIAO/BAIJIAHAO 仍"暂未接入"（公开发布按钮待真实联调确认后实现），本次只验证草稿建联调。

## Linux 安装脚本（Codex，2026-10-09）

- `Deploy/install.sh` 安装 Ubuntu 22.04/24.04 x86_64 的 OpenJDK 17、Google Chrome stable、Xvfb、Xauth 和字体。固定平台及软件选择，不修改 `.env`、数据库或业务代码。
- `Deploy/README.md` 提供首次安装及 `xvfb-run` 启动示例。脚本通过 `bash -n`，本机 macOS 执行会在安装前拒绝；尚未在 Linux 实际安装或验证头条。Chrome + CDP 生产模式仍待实现，不能将依赖安装误认为平台链路完成。

## 微博预发布修复（Codex，2026-10-10）

- 用户发布记录 44（优化记录 7、WEIBO）仍保持预发布中，未手工改状态或重投用户正文。真实复现：未点击左侧“写文章”时，正文被 `.wb-editor-spin` 遮罩阻挡，旧代码超时后只返回笼统“待核对”。
- `WeiboBrowserClient` 先监听 `/article/v5/aj/editor/draft/create` 成功响应（业务码 100000），使用 `data.id` 等待本次新草稿路由，不能取草稿箱自动打开的旧 ID。正文可点击后再填标题，避免异步加载覆盖标题；正文走原生粘贴事务。
- 保存监听 `/article/v5/aj/editor/draft/save`，要求 HTTP 200 且业务码 100000；重载同一 ID 后核验标题和正文，仅忽略展示空行，不忽略文字、顺序、非空行边界或行内空格。不使用固定等待或页内输入充当成功证据。
- 真实项目 Java 客户端（数据库实际登录态、公共浏览器组件）创建草稿 **4082556** 成功；关闭后再用独立浏览器恢复同一数据库会话重开，完整正文核验通过。测试仅创建草稿，没有公开发布，也没有修改用户发布记录。
- `WeiboBrowserClientTest` 新增创建响应标识、保存成功码、富文本比较及“先写文章、正文可操作后填标题、保存后重载”顺序回归测试。运行微博客户端与策略定向测试；运行中的服务需重启加载改动。
- 排障期间留下专用测试草稿 4082549、4082551、4082552、4082553、4082555、4082556，均未公开。4082549 只用于诊断，曾被早期时序探针追加测试正文；其余部分为空稿。没有操作非测试草稿，后续清理仅能针对这些明确测试 ID。

## 微信公众号回读误判修复（Codex，2026-10-10）

- 发布记录 47（优化记录 7、WECHAT_OFFICIAL_ACCOUNT）显示预发布中。恢复数据库实际会话进入草稿箱，找到平台草稿 **100000006**：标题相同，正文输入 15 行、平台回读 22 行；仅忽略空行后全文一致。已证明此稿实际保存，失败原因是富文本增加展示空行导致严格字符串比较误判，不是登录态失效。
- `WeixinBrowserClient.verifySavedDraft` 强制重载同一草稿，再比较标题与规范化正文。只忽略空行及 CRLF/LF 差异，仍保留文字、顺序、非空行边界和行内空格；后台 token 不返回、不记录日志。
- `WeixinBrowserClientTest` 新增展示空行、丢字、顺序、非空行边界、行内空格及实际回读结果判定测试。公众号客户端与策略定向测试通过。
- 修复后的真实 Java 客户端（实际数据库会话、原公共浏览器组件）成功创建并重开核验专用测试稿 **100000007**，未公开。原草稿 100000006 和用户发布记录 47 没有修改或重投；运行服务需重启加载修复。原稿已存在，不能因数据库仍待核对而再次创建重复稿；如需修复历史状态，应按该草稿标识及完整内容核验后另行处理。

### 公众号草稿入口（2026-10-10）

- 当前入口文字统一为“打开草稿”。公众号仍为普通后台链接，不能直达指定草稿。用户明确要求删除独立预览流程：已移除专用 Controller、Service、模型、截图读取、弹窗脚本及专用测试。后续新增流程必须先简短说明范围并取得确认，不绕开现有标准流程。

- 内容详情、发布列表及发布详情通过共用 `draftEntry` 展示“打开公众号草稿箱”（有平台草稿 ID 时）。实际目标为 `https://mp.weixin.qq.com/`，用户在自己的浏览器登录后台后进入草稿箱按标题查找，不宣称是具体草稿深链；不携带 token，不改数据库 `draft_url`。其他平台原链接逻辑保持不变。
- 4 项行为断言及 3 个前端脚本语法检查通过。针对用户反馈的 `draftEntry is not defined`，内容页和发布页的共用脚本、调用脚本统一增加 `v=20261010-1`，避免旧缓存混用。同步 Maven 构建资源后，以真实 8010 发布列表验证脚本加载及公众号入口；未执行全部管理页面回归。


### 效果回收导航归属（2026-10-10）

- 六个管理页面统一将“效果回收”移入“内容投放”，位于“发布记录”之后；效果回收页面面包屑同步改为“内容投放 / 效果回收”。
- 真实 Chrome 复现旧 HTML 缓存导致内容页仍显示原分组；服务返回页面与源码一致，加版本参数后显示正确。六页导航与首页链接统一增加 `v=20261010-nav1`，同步 `target/classes` 静态页面至运行服务。
- 已在真实 8010 服务逐页点击六个导航入口，核验分组、顺序、当前页选中状态及效果回收面包屑通过，并检查页面截图。效果采集仍为待接入占位能力；已经打开的旧页面需刷新或通过带版本链接进入。

## 项目基础档案（Codex，2026-10-10）

- 当前范围已完成：一级“项目管理”及“项目创建／项目列表”，创建基础档案、按名称分页查询、查看当前页完整资料。尚未增加编辑、删除或监测／分析任务；后续任务可引用项目 ID。
- 分层为 MgmtProjectInfoController → ProjectBusiness → GeoProjectInfoService → GeoProjectInfoDao / GeoProjectInfoEntity；已删除无独立行为的 Project 中间模型，Service 直接校验、保存和查询实体，Business 显式转换 ProjectInfoResponse，接口字段不变。创建输入使用 CreateProjectRequest，ID 和时间由数据库生成。业务及 Controller 同步使用 @Resource。
- 简化验证：删除实体二次拷贝、getProject 查询包装与 Service 的反向转换，保存后直接 getById 回读；全量 260 项测试及差异检查通过，覆盖创建与非空列表响应的 ID、列表资料、时间一致性。数据库结构和记录未修改，运行服务未重启，本轮未做真实接口联调。
- geo_project_info 保存五项必填（名称、资料 URL、行业、核心功能、目标用户）与图中七项可选配置；别名、竞品、关键词为 JSON 列表，ID 自增，时间由数据库生成。URL 只保存且校验 HTTP(S)，不抓取页面。001 空库脚本和 006_geo_project_info.sql 均包含建表定义，docker/README.md 已说明迁移。
- 最新表名调整：本地执行 009_rename_geo_project_info.sql，将 geo_project 重命名为 geo_project_info，原 1 条项目记录保留。实体、DAO、Service 及测试同步 GeoProjectInfo 命名；接口地址、请求和响应字段不变。全量 clean test 257 项及差异检查通过。运行中旧服务需重启，否则仍查询旧表；本轮未重启用户服务。
- 本地数据库已执行 006，仅添加项目表。15 项定向测试通过，离线编译、JS 语法和差异检查通过。独立 8012 服务禁用 SQL 初始化，真实创建返回 201、ID 和时间；名称查询、JSON 列回读、分页排序及输入 400 验证通过。Chrome 实际创建后跳列表、详情、名称查询、无匹配／无项目状态通过；八页导航实际点击和高亮通过，截图核验后补齐 contents.css 共用按钮与分页样式。
- 两条明确 QA 项目（ID 1、2）已按 ID 与测试名称精确清理，项目表当前空；未操作已有内容、发布记录或平台草稿。原 8010 服务未停止，新增 Java 接口须重启原服务加载；独立测试服务完成后停止。导航版本统一为 v=20261010-project1，避免旧 HTML 导航缓存。
- Java 注释检查：新增类均说明职责与边界；创建、资料校验和应用编排按业务阶段添加注释；查询、转换、字段规则、URL 校验及错误映射有方法说明。后续任务关联时再按任务设计新增 project_id，不把执行结果放入基础档案。

## 资产诊断页面入口（2026-10-11）

- 页面范围：全部管理页的资产诊断侧栏统一为“诊断方案、诊断任务、诊断报告”。保留 diagnose.html 与 history-report.html 地址，新增 diagnosis-tasks.html，导航版本为 20261011-diagnosis1。
- 三页文案已按 GEO 诊断职责调整，移除内容健康、发布链路、登录态检查等旧规划。页面明确标记能力待接入，未新增诊断接口、任务表或真实报告数据。
- 验证：9 个管理页静态导航、链接顺序与唯一选中状态检查通过，git diff --check 通过。在 localhost:8010 真实浏览器点击验证方案、任务、报告入口，标题与内容正确，并查看报告页截图确认沿用现有样式；尚未接入的业务能力未进行联调。

## 基础配置与模型管理（2026-10-11）

- 最新单次请求简化：LLMQueryRequest 改为 prompt、channelCode、modelName，删除 LLMMessage 与 LLMMessageRole；保留非空问题校验和原文，不携带历史上下文。Chat Completions 直接构造一条 UserMessage，Responses 直接组装一条 user input；删除角色转换方法及静态 userMessage 工厂，LLMClient.query(String) 直接创建请求。搜索与引用规则不变。全量 258 项测试通过，包含无效 prompt、原文保留、Responses 单条输入验证；真实外部模型联调未验证，运行服务未重启。此前文档中的 messages 请求结构已失效。
- 输入类型命名统一：CreateProjectCommand → CreateProjectRequest、SaveLlmChannelCommand → SaveLlmChannelRequest，文件、Controller、Business、测试及参数名同步，接口 JSON 字段不变。Request/Response 与独立业务 Command 的命名边界已写入 AGENTS.md。离线 clean test 全量 257 项通过，src 无旧类名引用，差异检查通过；运行服务未重启。
- 字段映射清理：模型 Business 两处、项目 Business 一处、项目 Service 两处 BeanUtils.copyProperties 已全部改为显式赋值，删除相关 import；保持原字段与接口行为，模型响应不包含 apiKey，未新增转换框架。src/main/java 已无 BeanUtils/copyProperties 使用。全量 257 项测试及差异检查通过；运行服务未重启。
- 最新可读性自检：模型保存删除无意义的密钥校验嵌套，保存结果用明确变量代替取反三元表达式；分页拆开偏移量、查询转换和总数；Service、路由转换参数改为 channel/config，引用测试 JSON 改用文本块。移除 LLMClient 选择前重复日志，实际渠道日志仍由路由器记录。保留响应密钥隔离、协议连接快照、保存回读数据库时间、只更新启停字段这些实际边界；本轮无新增业务抽象。全量 257 项测试及差异检查通过，运行服务未重启。
- 最新请求约定：已删除 LLMQueryRequest.webSearchEnabled；请求仅含 messages、channelCode、modelName。路由仅按启用、渠道、模型及 score 选择；Responses 自动提供 web_search 工具，其他策略返回正文和空引用，不从正文链接猜测引用。协议支持不保证实际搜索或引用。页面说明及资源版本已同步为 20261011-config3。全量 257 项测试、JS 语法及差异检查通过；本轮未重启服务、未做真实外部模型联调。下述旧记录中的单次搜索开关已失效，以本条为准。
- 删除 Service 的 getChannel 查询包装，直接调用 MyBatis-Plus getById；编辑、启停和详情在业务位置判断记录缺失，保存后直接 getById 回读。模型 Service、Business、Controller 定向测试通过，补充缺失记录回归，未重启运行服务。
- 模型管理调用链精简：保存命令转实体后不再拆出 apiKey 参数，Service 直接校验并保存该实体，删除二次实体创建及属性拷贝；仍清理系统字段、空密钥转换为 null 保留旧值。修正保存命令“无密钥”的失真注释。响应转换、保存回读数据库时间、启停只更新状态、协议连接快照均有实际职责，保留。新增回归验证空密钥、新密钥、系统字段及查询次数；全量 255 项测试通过，差异检查通过；本轮未做真实平台调用。
- 响应模型简化验证：最新全量 254 项测试通过，新增应用层回归覆盖保存、详情、列表、启停响应均无 apiKey，且 keyConfigured、搜索能力正常；git diff --check 通过。本次未重新验证运行中服务，新类型需重启服务加载。
- 注入风格统一：用户要求 Spring 依赖始终使用 @Resource，已写入 AGENTS.md；本轮模型 Controller、Business、策略路由均改为字段注入。协议策略注册改为 @PostConstruct，保持启动时拒绝重复协议，测试同步按字段注入与初始化生命周期执行。
- 协议重构完成：LLMProviderType 使用“描述、搜索能力”构造参数，包含 MOCK、OPENAI_COMPATIBLE、OPENAI_RESPONSES；策略通过 llmProviderType() 注册，重复协议在启动时拒绝。搜索能力由枚举派生，单次请求仍保留 webSearchEnabled；Responses 普通请求不声明搜索工具。页面协议选项从 /llm-channels/protocols 获取，导航版本 20261011-config2。
- 本地数据库已执行 008_llm_protocol_capabilities.sql：原支持搜索的兼容渠道转换为 OPENAI_RESPONSES，移除 web_search_supported。008 仅适用于原来有该字段的库；新库用更新后的 001 或 007 建表，不执行 008。最新全量 253 项通过，覆盖重复协议注册、搜索开关请求体；JS 语法与差异检查通过。8012 真实页面核验三个协议选项、无搜索能力复选框、切换协议后能力说明更新通过；外部模型联网调用待验证。
- 当前完成：全部管理页增加“基础配置”，包含模型配置、模型列表和迁入的浏览器登录管理。模型支持新增、编辑、查询、启停及 score 优先级，使用现有页面风格；诊断方案业务本轮未实现。
- 分层：LlmChannelController → LlmChannelBusiness → GeoLlmChannelService → GeoLlmChannelDao / GeoLlmChannelEntity，Service、DAO、实体名与 geo_llm_channel 表对应。已移除仅作中转的领域模型 LlmChannel，Service 直接使用实体，Business 转换为 LlmChannelResponse；密钥只在内部使用，响应仅公开 keyConfigured 及协议派生搜索能力。保存命令仍限制输入字段，编辑空密钥保留原值。增量 SQL 为 007_geo_llm_channel.sql，空库初始化同步到 001_init.sql。
- 数据库为模型配置唯一来源：本地 MySQL 已迁入 application.yml 中 6 个渠道及已有密钥，原默认 custom 启用、score=100，其余停用、score=0。YAML 模型段、配置绑定类与兼容读取已删除，无启动自动导入逻辑。新库需通过页面维护渠道。数据库密钥不返回列表或详情；编辑留空保留，填写新值替换。
- 路由：未指定时筛选已启用渠道，score 降序、ID 升序；指定渠道或模型增加筛选约束，搜索请求要求对应能力。条件不匹配或调用失败不自动更换模型。现有 query(String) 继续工作，完整请求支持 channelCode、modelName 和搜索开关；策略使用 LLMConnectionConfig 快照。
- 验证：JDK 17 下离线 clean test 全量 252 项通过；真实 MySQL 验证默认选择、模型筛选、指定模拟调用、缺失渠道拒绝。真实接口及浏览器完成新建、编辑、查询、启停、密钥留空保留和查询不回传密钥验证，临时验收渠道已清理。11 个管理页的菜单、链接与唯一选中状态检查通过。
- 运行：新版独立服务在 8012 验证，原 IDE 管理的 8010 进程未停止；需在 IDE 重启 8010 才能加载新接口。真实外部模型调用本轮未验证。用户原有头条、小红书 staged 改动保留，未提交。

## WorkBuddy / GPT 接手指令

- 架构与代码长期要求已整理到 `.claude/rules/project-conventions.md`；AGENTS.md、CLAUDE.md、项目记忆索引及通用架构规则均已添加入口和优先级说明。后续代码修改先读该文件，不能只根据本交接中的旧任务快照恢复已经简化的设计。本次仅更新项目文档，不修改代码或运行配置。
### 内容发布 Controller 合并（2026-10-11）

- 平台列表业务进一步合并：删除 PublicationPlatformLoginService，listConfiguredPlatforms 并入 ContentPublishBusiness；Controller 统一依赖该 Business，接口地址与响应保持不变。Business 依赖统一 @Resource。新增去重、枚举顺序及仅返回已接入平台的回归，clean test 全量 259 项及差异检查通过，src 无旧 Service 引用；运行服务未重启。
- ContentPublishController 改为 ContentPublishMgmtController，删除 PublicationPlatformController，将平台选项接口并入 GET /content-publish/platforms；预发布、发布记录列表和删除接口地址保持不变。依赖使用 @Resource。
- contents.js 与架构文档同步新路径，contents.html 脚本版本更新为 20261011-publish-mgmt1；src 无旧 Controller 或旧平台路径引用。平台列表契约测试并入 ContentPublishMgmtControllerTest，clean test 全量 258 项、JS 语法、差异检查通过。运行服务需重启以加载新接口，本轮未进行真实平台发布。

### 今日头条保存判据修正（Codex，2026-10-09 晚间）

- 用户记录 `content_publish_record.id=39`（优化记录 7、TOUTIAO）出现正文回读不一致。真实复现确认 ProseMirror 的 `innerText` 会额外插入展示空行；原键盘 `insertText` 也会产生不稳定的空行结构。
- `ToutiaoBrowserClient` 改为原生纯文本粘贴事务；比较保留非空文本行边界，不忽略文字、顺序或行内空格。保存不再固定等待 2 秒：监听 `/mp/agw/article/publish` 响应，必须业务 `code=0` 且有效字符串 `data.pgc_id`，再重开 `graphic/publish?pgc_id=...` 核验。当前生产客户端已拒绝将 `7050` 或 `pgc_id=0` 报为成功。
- 真实数据库会话 + 项目 Java 浏览器组件复测：平台 HTTP 200，但业务返回 **7050（保存失败）**，因此结果仍待核对，**本平台未修复到端到端成功**。保存失败原因待继续定位（账号/会话/请求字段/平台风控均未确认），不要猜测或绕过。
- 草稿箱只读查询未发现与优化记录 7 本次标题一致的草稿；未修改记录 39 或任何用户草稿。临时草稿联调未公开发布，平台未返回有效草稿标识。
- 定向命令 `mvn -o -q test -Dtest=ToutiaoBrowserClientTest,ToutiaoPublicationStrategyTest` 通过。新增测试覆盖展示空行、文本边界、保存失败码及长字符串标识。
- 上文 WorkBuddy 记录的头条 `DRAFT_CREATED/remoteContentId=null` 仅能证明旧页内检查通过，不能证明平台落库；后续验收以保存成功响应和重开回读为准。原服务未重启，需要重新加载代码。
- 后续决定性对照：使用普通 Chrome 的实际会话，通过浏览器桥接写入测试稿，平台返回 `code=0 / 保存成功`，草稿标识 `7694677939891421706`，正文回读一致；测试稿未公开，暂保留。证明平台支持草稿且该账号具备保存能力。
- 隔离 Playwright 使用相同标题、正文 HTML 和相同输入方式仍返回 7050；有界面模式、从主页进入、延长初始化等待、清除本地缓存、临时复制普通 Chrome 的完整 Cookie/localStorage/sessionStorage 均未解决。复制只在内存诊断上下文进行，未更新数据库。不能据此宣称“Cookie 过期”或明确某一风控规则；已定位至浏览器运行/会话环境差异，平台内部拒绝原因未知。
- 下一项关键验证需要本人在系统内重新扫码登录头条：验证新建 Playwright 登录会话立即创建草稿是否成功，从而区分历史数据库会话问题与新浏览器环境限制。扫码/身份验证不可代替用户完成。不要直接导入普通 Chrome 会话到生产表或迁移为浏览器扩展通道；若证实必须保持浏览器会话连续性，先确认持久化浏览器方案与服务器部署影响。
- 23:06 用户重新登录后继续验证：数据库 `last_login_at=2026-10-09 23:06:22.323`、LOGGED_IN；真实 Java 默认浏览器仍返回 7050。不能继续把问题解释为 session 过期。
- 使用**同一份新数据库会话**，独立有界面 Chrome 普通进程启动、显式非零 CDP 端口、默认持久上下文，再由 Playwright 连接控制，保存成功两次：`7694685214634672681`、`7694686089839411766`。后者重新启动独立浏览器再打开同 ID，标题及完整测试正文核验均通过；未公开发布。
- 对照：普通 Chrome 上述启动加 `--headless=new` 后返回 7050；Playwright 直接启动（包括有界面、去除默认参数及持久上下文）仍返回 7050。已证明当前可工作的路径是“普通有界面 Chrome + CDP + 默认持久上下文”，尚不能声明某个单独启动参数或平台内部风控规则是根因。生产方案尚未替换：计划只为头条增加此浏览器模式，通过公共组件提供，仍使用数据库会话，其他平台不变。需要确认服务器有界面浏览器/虚拟显示依赖，不应偷偷全局关闭 headless 或引入硬编码本机 Chrome 路径。

> 先阅读 `AGENTS.md` 与 `.doc/HANDOFF.md`，随后阅读 `.claude/CLAUDE.md` 和适用规则；检查当前 Git 状态、差异和相关代码。不要立即大规模重构，也不要把过时的登录态快照当成当前事实。先用简短中文确认当前目标、已完成/未完成范围、风险和首个验证动作，再从剩余的平台迁移任务继续开发。每完成一个平台，分别记录代码、单测和真实联调结果；不要自动提交或删除仍有引用的 Wechatsync。
