# 【数据采集】Reddit 浏览器采集（第一版）- 验收

对应 [方案](数据采集-Reddit浏览器采集-方案.md)。2026-12-06 开发完成，**未提交、未重启、未在真实 Reddit 上跑通**。

## 结果

| 项目 | 状态 |
|---|---|
| 子工程 `colorful-collect`、父 POM、boot 依赖、Dockerfile 加 `COPY colorful-collect` | 源码已改 |
| 两张表：`001_init.sql` 追加；已有库的 [改库脚本](数据采集-新建采集表-改库.sql) + [服务器执行](数据采集-新建采集表-服务器执行.md) | 脚本已写，未在任何库上执行 |
| `PublicationPlatformType` 加 `REDDIT`；浏览器登录管理页加“支持的业务”列 | 源码已改；登录页会多出一行 Reddit，状态“待接入” |
| 接口 `/collect`（7 个）、页面「数据采集 → 采集任务」 | 源码已改 |
| Reddit 取数选择器 | **未经真实页面验证**（本机自动化浏览器被 Reddit 拦截，不绕过） |

## 验证

| 检查 | 结果 |
|---|---|
| 全量 `mvn -o test -Dmaven.test.failure.ignore=true` | 684 项，只有既有的 `LLMStrategyRouterTest.shouldRejectDisabledExactTaskChannel` 失败（`colorful-llm` 本次没改） |
| 采集子工程 | 37 项全过：取数解析 6、任务服务 10（H2 按 `001_init.sql` 建表）、平台服务 4、执行 9、后台执行器 3、应用层 5 |
| boot | `MgmtCollectTaskControllerTest` 3、`PlatformLoginOverviewBusinessTest`、`PlatformBrowserLoginControllerTest` 9 全过 |
| 前端 `node --test` | 71 项全过 |
| 协作文件检查 | 0 错误 |
| 页面冒烟 | 本机无界面浏览器 + 本机假接口（临时目录，不连库、不出网）：列表、结果窗口、评论层级缩进、新建、再采一次回填均正确；1440 宽下 7 列完整显示；无脚本错误 |
| 真实服务、真实 Reddit | 未做 |

审计中发现并修正一处：服务停止时页面间隔的等待被中断，原来会把剩下的帖子逐个记成“读取失败”再结束；改为整个任务按“采集被中断：服务正在停止”失败，补了 `shouldStopWholeTaskWhenInterruptedByShutdown`。

## 专项检查

**输入到危险操作的链路**

- 关键词：去首尾空白、≤ 200 字；进 Reddit 搜索地址前做 URL 编码；进库和模糊查询都是参数绑定。
- 平台、排序、时间范围按枚举名解析，认不出返回 400；数量按 1～100、0～50 校验；关联项目必须存在。
- 浏览器只打开两类地址：拼出来的 `https://www.reddit.com/search/…`，以及从搜索页挑出、按正则重写成 `https://www.reddit.com/r/版块/comments/ID/` 的帖子地址；页面里的其他链接不会被打开。
- 取数脚本是代码里的常量，评论上限按参数传入，不拼进脚本。
- 页面显示：帖子、评论一律写 `textContent`；只有 `http/https` 地址做成链接，带 `noopener noreferrer`。冒烟用 `<b>` 标题和 `javascript:` 地址验证过。

**表结构**：两张新表，不改旧表；脚本 `CREATE TABLE IF NOT EXISTS`，可重复执行；回滚是删两张表（先 `collect_item`）。`collect_task.project_id` 外键 `ON DELETE SET NULL`：删项目不受阻，采集结果保留、不再关联项目。采集数据不在项目导入导出范围内。

**接口契约**：`GET /browser/login/platforms/login-statuses` 原字段不变，只加 `businessSceneNames`；调用方只有登录管理页和 `.test/shared-pages-check.js` 的替身数据，MCP 不用它。

## 逐方法注释审计

阶段数按业务目的数；“单阶段”指只有一个业务目的。

| 方法 | 阶段数量与目的 | 方法说明 | 分段/编号 | 决策/兼容/生命周期说明 | 结果 |
|---|---|---|---|---|---|
| CollectTaskService#createTask | 2：校验关键词与数量 → 存成待执行 | 通过 | 通过，1./2. | 进度从 0 开始已写 | 通过 |
| CollectTaskService#listTasks | 单阶段：读一页转模型 | 通过 | 不适用：单阶段 | 无决策 | 通过 |
| CollectTaskService#countTasks | 单阶段：计数 | 通过（本次补首句） | 不适用 | 无决策 | 通过 |
| CollectTaskService#getTask | 单阶段：读并判不存在 | 通过（本次补首句） | 不适用 | 不存在抛 404 写在 @throws | 通过 |
| CollectTaskService#claimNextTask | 单阶段：领取 | 通过 | 不适用 | 只有条件更新成功才算领到，已写 | 通过 |
| CollectTaskService#recordFoundPosts | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| CollectTaskService#savePost | 3：存帖子 → 逐条存评论挂上级 → 重新统计 | 通过，写清事务与回滚 | 通过，1./2./3. | 上级没读到挂帖子；重新统计不依赖内存计数 | 通过 |
| CollectTaskService#finishTask | 单阶段 | 通过 | 不适用 | 只改执行中、截断原因已写 | 通过 |
| CollectTaskService#failInterruptedTasks | 单阶段 | 通过 | 不适用 | 不自动重跑的原因已写 | 通过 |
| CollectTaskService#listPosts | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| CollectTaskService#countPosts | 单阶段 | 通过（本次补首句） | 不适用 | 无决策 | 通过 |
| CollectTaskService#getPost | 单阶段 | 通过（本次补首句） | 不适用 | 评论 ID 不算帖子已写 | 通过 |
| CollectTaskService#listComments | 单阶段 | 通过（本次补首句） | 不适用 | 顺序即上级在前已写 | 通过 |
| CollectTaskService#deleteTask | 2：加锁确认非执行中 → 先删条目再删任务 | 通过，写清锁与表 | 通过，1./2. | 锁住期间领取等待；外键顺序 | 通过 |
| CollectTaskService#validateKeyword | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| CollectTaskService#validateRange | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| CollectTaskService#toPostEntity | 单阶段：字段映射 | 通过 | 不适用 | 截断规则见类注释与常量注释 | 通过 |
| CollectTaskService#toCommentEntity | 单阶段：字段映射 | 通过 | 不适用 | 同上 | 通过 |
| CollectTaskService#toTask | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| CollectTaskService#toItem | 单阶段 | 通过 | 不适用 | 不带原始数据已写 | 通过 |
| CollectTaskService#truncate / zeroIfNull | 单阶段工具 | 通过 | 不适用 | null 当 0 的原因已写 | 通过 |
| CollectPlatformService#indexStrategies | 单阶段 | 通过 | 不适用 | 重复实现拒绝启动已写 | 通过 |
| CollectPlatformService#listSupportedPlatforms | 单阶段 | 通过（本次补首句） | 不适用 | 只看代码不看登录态已写 | 通过 |
| CollectPlatformService#startRun | 单阶段：选实现并开会话（两个前置拒绝） | 通过 | 不适用 | 不支持的方式、无实现时的失败已写 | 通过 |
| KeywordSearchRun#searchPostUrls / readPost / close | 单阶段转调 | 通过 | 不适用 | close 不抛由会话保证已写 | 通过 |
| KeywordSearchRun#toCollectedPost / toCollectedComment | 单阶段映射 | 通过 | 不适用 | 无决策 | 通过 |
| KeywordSearchRun（内部类） | — | 本次改为模板 | — | — | 通过 |
| CollectRun#searchPostUrls / readPost / close | 接口 | 通过（本次补首句） | 不适用 | 拒绝访问时调用方停止已写 | 通过 |
| CollectTaskRunner#runTask | 3：搜索并记数 → 逐帖读取保存 → 收尾 | 通过 | 通过，1./2./3. | 三类异常各有说明；不向外抛 | 通过 |
| CollectTaskRunner#collectPosts | 单阶段循环 | 通过 | 不适用 | 拒绝访问上抛、停机中断上抛（本次新增）、单帖失败跳过各有说明 | 通过 |
| CollectTaskRunner#finishWithOutcome | 单阶段判定 | 通过 | 不适用 | 成功/部分失败/失败口径已写 | 通过 |
| CollectTaskRunner#finishQuietly | 单阶段 | 通过 | 不适用 | 写失败留执行中、重启改失败已写 | 通过 |
| CollectTaskBusiness#getOptions | 单阶段组装 | 通过（本次补首句） | 不适用 | 无决策 | 通过 |
| CollectTaskBusiness#createTask | 3：换枚举并校验平台 → 校验项目 → 交服务保存 | 通过 | 通过，1./2./3. | 排序、时间范围默认值已写 | 通过 |
| CollectTaskBusiness#listTasks | 2：分页参数 → 列表、名称、总数 | 通过 | 通过，分段注释 | 项目名批量查已写 | 通过 |
| CollectTaskBusiness#getTask | 单阶段 | 通过（本次补首句） | 不适用 | 无决策 | 通过 |
| CollectTaskBusiness#listTaskPosts | 3：分页参数 → 确认任务存在 → 读帖子和总数 | 通过 | 本次补成 1./2./3. | 不存在返回 404 而非空列表 | 通过 |
| CollectTaskBusiness#listPostComments | 2：确认是帖子 → 读评论 | 通过（本次补首句） | 本次补分段 | 传评论 ID 返回 404 | 通过 |
| CollectTaskBusiness#deleteTask | 单阶段转调 | 通过 | 不适用 | 409 场景写在 @throws | 通过 |
| CollectTaskBusiness#parseEnum | 单阶段 | 通过 | 不适用 | 必填与默认值规则已写 | 通过 |
| CollectTaskBusiness#projectNames | 单阶段 | 通过 | 不适用 | 一次批量查已写 | 通过 |
| CollectTaskBusiness#toResponse / toPostResponse / toCommentResponse | 单阶段映射 | 通过 | 不适用 | 无决策 | 通过 |
| CollectTaskWorker#start | 单阶段 | 通过 | 不适用 | 只提交一次已写 | 通过 |
| CollectTaskWorker#poll | 2：处理中断任务 → 循环轮询 | 通过 | 通过，1./2. | 中断即退出 | 通过 |
| CollectTaskWorker#tick | 2：判断能否领取 → 逐条领取执行 | 通过 | 通过，1./2. | 领取失败重试安全的原因已写 | 通过 |
| CollectTaskWorker#recoverInterruptedTasks | 单阶段 | 通过 | 不适用 | 失败只记日志已写 | 通过 |
| CollectTaskWorker#close | 单阶段 | 通过（本次按实际行为改写） | 不适用 | 不关 Spring 线程池；中断后的任务状态 | 通过 |
| CollectTaskRepository#createTask | 单阶段 | 通过 | 不适用 | 回读原因已写 | 通过 |
| CollectTaskRepository#findById | 单阶段 | 通过（本次补首句） | 不适用 | 无决策 | 通过 |
| CollectTaskRepository#lockById | 单阶段 | 通过 | 不适用 | 锁持有到事务结束已写 | 通过 |
| CollectTaskRepository#listTasks / countTasks / buildTaskQuery | 单阶段 | 通过（countTasks 本次补首句） | 不适用 | 参数绑定已写 | 通过 |
| CollectTaskRepository#findOldestPending | 单阶段 | 通过（本次补首句） | 不适用 | 只读不领取已写 | 通过 |
| CollectTaskRepository#startTask | 单阶段条件更新 | 通过 | 不适用 | 只在待执行时改已写 | 通过 |
| CollectTaskRepository#updateFoundPostCount / updateSavedCounts | 单阶段条件更新 | 通过 | 不适用 | 只改执行中、重复写结果不变已写 | 通过 |
| CollectTaskRepository#finishTask / failRunningTasks | 单阶段条件更新 | 通过 | 不适用 | 已结束不覆盖已写 | 通过 |
| CollectTaskRepository#deleteById | 单阶段 | 通过（本次补首句） | 不适用 | 外键前置已写 | 通过 |
| CollectItemRepository#insertItem | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| CollectItemRepository#countItems / countPosts / postCondition | 单阶段 | 通过（两个计数本次补首句） | 不适用 | 计数不带列清单的原因已写 | 通过 |
| CollectItemRepository#listPosts / listComments | 单阶段 | 通过 | 不适用 | 不带原始数据、不分页的理由已写 | 通过 |
| CollectItemRepository#findById / deleteByTask | 单阶段 | 通过（findById 本次补首句） | 不适用 | 无决策 | 通过 |
| RedditCollectStrategy#platformType | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| RedditCollectStrategy#openSession | 2：启动浏览器 → 建页面 | 通过 | 两个 try 分段，失败语义各自说明 | 页面没建成先关浏览器 | 通过 |
| RedditCollectSession#searchPostUrls | 3：打开并识别拦截 → 等链接 → 取链接并滚动 | 通过 | 通过，1./2./3. | 等不到时先排除拦截页；滚动停止条件 | 通过 |
| RedditCollectSession#readPost | 3：打开并识别拦截 → 等帖子元素 → 取数换算 | 通过 | 通过，1./2./3. | 等不到时先排除拦截页 | 通过 |
| RedditCollectSession#close | 单阶段 | 通过 | 不适用 | 关闭失败只记日志 | 通过 |
| RedditCollectSession#open | 单阶段 | 通过 | 不适用 | 首次不等间隔 | 通过 |
| RedditCollectSession#rejectIfBlocked | 单阶段 | 通过 | 不适用 | 读不到正文只凭状态码 | 通过 |
| RedditCollectSession#waitFor / readSearchLinks | 单阶段 | 通过 | 不适用 | 无决策 | 通过 |
| RedditCollectSession#pause | 单阶段 | 通过 | 不适用 | 中断时恢复标记并报错 | 通过 |
| RedditPageParser#searchUrl / parsePostUrls | 单阶段 | 通过 | 不适用 | 按帖子 ID 去重的原因已写 | 通过 |
| RedditPageParser#accessDeniedMessage | 单阶段判定 | 通过 | 不适用 | 先看正文再看状态码的原因已写 | 通过 |
| RedditPageParser#parsePost / parseComments | 单阶段换算 | 通过 | 不适用 | 无帖子 ID 整帖失败、无评论 ID 跳过的原因已写 | 通过 |
| RedditPageParser#parseTime / parseInteger | 单阶段 | 通过 | 不适用 | 认不出留空不猜已写 | 通过 |
| RedditPageParser#attributesOf / absoluteUrl / blankToNull / parseObject / parseArray | 单阶段工具 | 通过 | 不适用 | 无决策 | 通过 |
| MgmtCollectTaskController 7 个接口方法 | 单阶段转调（新建、删除另记日志） | 通过（getOptions、getTask、listPostComments 本次补首句） | 不适用 | 404/409 场景已写 | 通过 |
| MgmtCollectTaskController#taskRunning | 单阶段 | 通过 | 不适用 | 409 含义已写 | 通过 |
| PlatformLoginOverviewBusiness#listPlatforms | 2：两种业务各自列平台 → 按平台拼标签 | 通过 | 通过，1./2. | 标签从代码推导写在类注释 | 通过 |
| PlatformLoginOverviewBusiness#businessSceneNames | 单阶段 | 通过（本次补首句） | 不适用 | 顺序按业务枚举 | 通过 |
| MgmtPlatformLoginController#listPlatforms | 单阶段：禁缓存、查列表、记日志 | 通过 | 不适用 | 不访问平台网站已写 | 通过 |
| ContentPublishBusiness#listConfiguredPlatforms | 单阶段 | 通过 | 不适用 | 不检测登录态已写 | 通过 |
| ContentPublicationService#listSupportedPlatforms | 单阶段转调 | 通过 | 不适用 | 无决策 | 通过 |
| PublicationPlatformStrategyRouter#listSupportedPlatforms | 单阶段 | 通过 | 不适用 | 去重排序已写 | 通过 |
| ThreadPoolConfig#collectTaskExecutor | 单阶段 | 通过 | 不适用 | 单线程的原因、浏览器在此线程创建关闭 | 通过 |

类注释：本次新增的 43 个类（采集子工程全部类、采集相关枚举与异常、`PlatformBusinessScene`、boot 的 `PlatformLoginOverviewBusiness`、`PlatformLoginOverviewResponse`、`MgmtCollectTaskController`）逐个核对首句和 `<pre>` 模板；本次改过类注释的 `PublicationPlatformType`、`ContentPublishBusiness`、`ContentPublicationService`、`PublicationPlatformStrategyRouter`、`MgmtPlatformLoginController` 同样核对，均通过。

## 架构复核

- 依赖方向：collect 只依赖 common、browser、project；跨 browser、content、collect 的登录页标签放 boot 的 Business。
- 模型归属：领域模型在 `domain/model`，客户端契约在 `infrastructure/client/model`，实体在 `infrastructure/repository/model`，接口输出在 `application/model`，转换都在调用边界显式写。
- 非阻塞缺口：`CollectTaskBusiness` 直接用 project 子工程返回的数据库实体 `GeoProjectInfoEntity` 取项目名，因为 `GeoProjectInfoService` 本身就返回实体（项目模块既有问题，见 [全局-项目规范-检查](全局-项目规范-检查.md)），这次不扩大改动范围。
- 事务：只有 `savePost`、`deleteTask` 两个短事务，都不包含打开页面。
- 资源：浏览器由会话独占、在执行线程里创建和关闭；线程池由 Spring 管理，执行器不关闭它。

## 未验证与接手注意

- 建表：同日加了启动自检，缺这两张表时启动会自动建；连库账号没有建表权限时服务启动失败并写明原因，需手动执行改库脚本。在自检之前启动过的旧进程（本机 2026-12-06 23:20 那次）因为缺表，后台执行器每轮领取都记错误日志，重启后消失。
- 真实采集未做；按 2026-12-06 实测，本机的自动化浏览器会被 Reddit 拦下，任务应以“Reddit 拒绝访问”失败。选择器要等能拿到真实页面（或改走官方接口）后验证。
- 镜像没有实际构建过（Dockerfile 只加了一行 `COPY`）。
