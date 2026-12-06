# colorful-mgmt 聚合工程划分与放置约定

2026-12-05 与用户确认的目标工程结构和放置规则。新增或移动类、新建子工程、判断工具类／配置类／浏览器相关代码放哪里、新增跨模块依赖或跨模块功能、确定接口路径前缀时读取。分层、模型归属和命名仍按 [项目约定](project-conventions.md)，本文件只管“放在哪个子工程”。

工程已在 2026-12-05 按本文件拆成子工程，接口路径前缀在 2026-12-06 统一。逐类落位清单和剩余步骤见 [拆分方案](../../.doc/项目迭代/全局-聚合工程拆分-方案.md)，当前做到哪一步见 [交接](../../.doc/HANDOFF.md)；是否仍与代码一致以仓库为准。

## 总体决定

- 按业务拆成 Maven 聚合工程：1 个父工程加 9 个子工程。仍是一个服务、一个端口，由启动工程组装全部子工程，不做成各自独立部署的服务。原因：全站共用一个登录会话和一个浏览器实例，删除项目要在同一个数据库事务里跨项目表和诊断表。
- 包名是“模块名在前”（2026-12-05 用户决定）：每个子工程有自己唯一的包 `org.huangry.colorful.geo.<模块>`，下面再分 `presentation`、`application`、`domain`、`infrastructure` 四层，例如 `…geo.llm.domain.service.GeoLlmChannelService`。包里不再重复写模块名（不写 `application.llm`）。启动类 `GeoBoot` 留在根包 `org.huangry.colorful.geo`，它要扫描所有子工程。新建的类按所在子工程放进对应的包。
- 项目约定和通用规范里写的 `domain/model`、`infrastructure/repository` 这类路径，都是相对各子工程自己的包。
- 测试类和被测类放同一个包。有 3 个放在 boot 的测试因此用的是别的子工程的包名：`ResponsesStreamTest`、`LLMStrategyBeanTest` 在 `…geo.llm.infrastructure.client.strategy`，`McpSecurityConfigTest` 在 `…geo.mcp.presentation`。
- 第三方依赖的版本统一写在父工程。专用 SDK 由使用它的子工程声明（Playwright 归 browser，MCP SDK 归 mcp），不为了方便放进 common。

## 子工程与依赖方向

| 子工程 | 放什么 | 当前直接依赖（common 之外） |
|---|---|---|
| `colorful-common` | 通用工具、分页模型，以及全部枚举和异常 | 无 |
| `colorful-llm` | 大模型渠道与调用（它专用的 HTTP 客户端配置在 boot） | 无 |
| `colorful-prompt` | 提示词模板 | 无 |
| `colorful-browser` | 靠浏览器做的事：打开和关闭浏览器、人工接管框架、人工验证场景、用浏览器登录各内容平台及登录态（平台清单是枚举，在 common） | 无 |
| `colorful-project` | 项目档案、智能创建 | llm、prompt |
| `colorful-content` | 内容优化、内容发布、各平台的发文操作 | llm、prompt、browser |
| `colorful-diagnosis` | 诊断方案、任务、报告 | llm、prompt、project、content |
| `colorful-mcp` | MCP 入口与鉴权、令牌管理、各模块的 MCP 工具 | llm、browser、project、content、diagnosis |
| `colorful-boot` | 启动类、全部控制器和全局异常处理、全部配置类、跨模块功能的 Business；配置文件、全部静态页面 | 全部 |

层次从下到上：common → llm、prompt、browser → project → content → diagnosis → mcp → boot。子工程只能依赖自己下层的子工程，不允许互相依赖，也不允许下层依赖上层。新增一条依赖前先确认方向，并更新上表。

## 放置规则

- 控制器全部放 boot，包是 `…geo.boot.presentation.controller`，业务子工程里没有控制器。boot 能看到所有模块，接口入口和跨模块的协调都集中在这里。
- 通用工具、分页模型，以及所有枚举和异常都放 common，不管属于哪个业务（2026-12-05 用户决定，取代当天早些时候“枚举和异常跟着业务走”的分法）。common 的包是 `…geo.common`：`utils`、`model`、`enums`、`exceptions`；枚举和异常再按所属业务分子包，如 `…geo.common.enums.diagnosis`、`…geo.common.exceptions.llm`。其中 `platform` 子包表示“内容平台相关”（平台清单、平台登录的状态和异常），登录和发文都在用，它不是子工程名。新增枚举、异常照此放。
- 其余业务类跟着业务走：Business、领域 Service、领域模型、DAO、实体、后台任务，都放所属业务的子工程。被上层子工程引用是正常的单向依赖，不因此搬进 common。
- 工具类进 common 要三条都满足：不含业务含义、没有运行状态、不带重的第三方库。名字像工具但认识业务的类留在业务里，例如 `LLMJsonOutputParser` 归 llm、`PromptTemplateRenderer` 归 prompt。
- MCP 工具类集中放 mcp，不分散到各业务子工程。
- 静态页面、`application.yml` 和前端测试都放 boot。
- 建表脚本留在根目录 `src/main/resources/db/mysql/`，不属于任何子工程（2026-12-05 用户要求留在主目录）：部署的 compose 文件按这个路径挂载它；各子工程的数据库测试经父工程配置的测试资源，按类路径 `db/mysql/001_init.sql` 读取；运行时不读它，所以不打进可执行包。
- 可执行包沿用原来的名字，输出在 `colorful-boot/target/colorful-mgmt-版本.jar`。

### 配置类

配置类全部放 boot，包是 `…geo.boot.infrastructure.config`（2026-12-05 用户决定，取代当天早些时候“按给谁用分到 common、业务模块和 boot”的分法）。线程池、大模型专用的 HTTP 客户端、登录鉴权、首页跳转、字体缓存都在这里，以后加 Redis 这类配置也放 boot。业务子工程和 common 里不放配置类，要找配置只看 boot。

- 放在 boot 不影响业务模块使用：所有 Bean 在同一个服务里，业务代码按名称注入线程池和 HTTP 客户端，注入的类型是 Spring 自带的，编译时不需要认识配置类。
- 线程池统一写在 `ThreadPoolConfig`，不按模块拆：线程数是整个进程共享的预算，要在一处看全。
- `RestTemplateConfig` 是大模型专用的 HTTP 客户端，超时、证书校验开关和不重试都按模型调用设定，别的模块不复用它。其他模块需要发 HTTP 请求时，在 boot 另加通用客户端。
- 要用到配置类本身的测试跟着放 boot，例如 `RestTemplateConfigTest`、`ResponsesStreamTest`、`LLMStrategyBeanTest`。
- 不在这个包里的两类不受影响：被业务代码按类型直接注入的属性类跟着业务，如 content 的 `PublicationBrowserProperties`；MCP 入口的两个配置类在 mcp 的 `…geo.mcp.presentation` 包。

### 浏览器自动化

| 内容 | 放哪里 |
|---|---|
| 打开和关闭浏览器、人工接管框架、人工验证的识别规则、平台登录与登录态 | browser |
| 只服务一个业务的平台操作，例如某平台怎么发文 | 该业务的子工程，目前是 content |

- 原来分成 browser（通用浏览器能力）和 platform（平台登录）两个子工程，2026-12-05 用户决定合并成一个，名字用 browser：两边都是浏览器自动化，目录结构相近；当初分开的理由（由编译器保证框架不引用平台枚举、它带着自己的接口）在枚举挪进 common、控制器挪进 boot 之后已经不成立。不叫 platform，是因为容易被理解成“基础平台”，而且和 content 里面向平台的发文分不清。
- 合并后仍按包区分通用与平台相关：`…geo.browser.infrastructure.client.playwright` 及其 `takeover` 子包是通用部分，只提供入口和参数，不写按平台区分的分支，平台差异由调用方传入，与 [人工接管约定](modules/browser-takeover.md) 一致；`takeover.verification`、`infrastructure.client.login` 等包才认识平台。这条现在靠约定遵守，编译器不再拦。
- 浏览器相关的代码不放 common：它带着接管弹窗、会话状态和 Playwright，放进 common 后看不出哪个模块在用浏览器。

## 跨模块功能

- 一个功能要同时用到多个模块、而这些模块之间又不能互相依赖时，它的 Business 放 boot，在里面按顺序直接调用各模块的领域 Service。需要一起成功或失败的步骤，由这个 Business 加事务。
- 控制器只接请求，判断和调度写在 Business 里；Business 之间不互相调用，boot 的 Business 调用的是领域 Service。这两条沿用项目约定。
- 不用“下层定义接口、上层实现、启动时注入”的写法绕开依赖方向。2026-12-05 用户确认：那种写法不好理解。
- 当前的跨模块功能有三个：删除模型渠道（`LlmChannelDeletionBusiness`，先问诊断方案有没有在用）、删除项目（`ProjectDeletionBusiness`，连带删除诊断数据）、项目数据导入导出（1 张项目表加 7 张诊断表）。
- 只涉及一个模块的功能，Business 留在该模块。boot 不放单个模块的业务。
- 方向向下的跨模块引用直接依赖。

## 接口路径前缀

- 接口路径第一段等于所属业务子工程的名字去掉 `colorful-`：`/llm`、`/prompt`、`/browser`、`/project`、`/content`、`/diagnosis`、`/mcp`；第二段是资源名，如 `/llm/channels`、`/diagnosis/tasks`、`/content/publish`。控制器虽然都在 boot，前缀仍按业务归属写；新增接口按此写。既有接口已在 2026-12-06 全部改完，新旧对照见拆分方案的「第 3 步的结果」。
- 项目自己的增删查直接挂在 `/project` 下（`GET /project`、`DELETE /project/{id}`），不写成 `/project/projects`；导入导出用 `/project/import-export`。
- 平台登录接口是 `/browser/login/platforms/...`。`/admin/` 下只有静态页面，不放接口。
- `/mcp` 协议入口是外部客户端已经配置的地址，不改。令牌管理接口是 `/mcp/access-tokens`：它在 `/mcp/` 下，但只认 MCP 令牌的过滤链只匹配 `/mcp` 这一个地址，令牌管理仍走后台登录和跨站令牌校验。MCP 过滤链的匹配范围不能放宽成 `/mcp/**`，否则拿着 MCP 令牌就能新建、吊销令牌；`McpSecurityConfigTest` 守着这条边界。
- 上面“项目直接用 `/project`”和“令牌管理用 `/mcp/access-tokens`”是 2026-12-06 实施时定的，用户还没有单独确认，可能调整。
- 调试接口 `TestController` 不属于业务模块，保持 `/test`。
- 改接口路径属于接口契约变更，要同步改：页面脚本和页面里引用它的版本号（不换版本号，浏览器会继续用缓存里的旧脚本）、测试、`.test` 回归脚本、能力文档。
