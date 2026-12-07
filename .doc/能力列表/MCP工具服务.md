# MCP 工具服务

本服务在 `/mcp` 挂出一组 MCP 工具：外部 AI 客户端（agent）在请求头带上 MCP 令牌连进来，就能查项目、跑诊断、生成报告、优化内容，共 23 个工具（读 16 个、写 7 个）。令牌在「基础配置 → MCP 令牌」页新建、吊销。

## 业务场景

谁在用（以代码为准，2026-12-07 核对）。实线是代码已做的，虚线是还没做的；线上的编号对应下面的 TODO。

```mermaid
flowchart LR
    agent["agent 连 /mcp<br/><small>请求头带 MCP 令牌</small>"] --> tools["MCP 工具<br/><small>23 个：读 16、写 7</small>"]
    tools -->|"查、推荐资料、新建"| s1["① 项目档案<br/><small>3 个</small>"]
    tools -->|"查、生成母题、按地域改写、保存"| s2["② 诊断方案<br/><small>5 个</small>"]
    tools -->|"查进度和结果、发起、重跑"| s3["③ 诊断任务<br/><small>5 个</small>"]
    tools -->|"查、按部分读、生成、继续"| s4["④ 诊断报告<br/><small>4 个</small>"]
    tools -->|"查记录和发布记录、查平台、优化"| s5["⑤ 内容优化与投放<br/><small>5 个</small>"]
    tools -.->|"TODO 5.1 预发布"| s5
    tools -->|"查登录状态"| s6["⑥ 平台浏览器登录<br/><small>1 个</small>"]
```

不开放：删除类和密钥类操作、平台登录操作、人工接管的点击输入、报告导出网页（2026-12-03 用户确认，见 [方案](../项目迭代/全局-MCP工具服务-方案.md)「不开放」）。数据采集还没有工具。

### TODO

完成后勾上并写日期；动手前先核对当前代码。

- [ ] **5.1 预发布工具**：`create_platform_drafts`，让 agent 能把内容优化记录预发布到各平台；方案里定为第二批（2026-12-03）。

## 分层

```mermaid
flowchart TB
    agent["agent<br/>命令行、桌面端、浏览器扩展"] -->|"POST /mcp，Bearer 令牌"| chain["McpSecurityConfig<br/>/mcp 专用过滤链"]
    chain --> filter["McpTokenAuthenticationFilter<br/>校验令牌，无效返回 401"]
    filter --> transport["McpServerConfig<br/>无会话传输 + McpOriginValidator 来源校验"]
    transport --> providers["McpToolProvider 的 6 个实现<br/>ProjectMcpTools、DiagnosisPlanMcpTools 等"]
    providers --> support["McpToolSupport<br/>参数、结果 JSON、异常转换、调用日志"]
    support --> biz["各模块 Business"]
    page["mcp-access-tokens.html<br/>MCP 令牌页"] -->|"/mcp/access-tokens，走后台登录"| ctrl["MgmtMcpAccessTokenController（boot）"]
    ctrl --> tokenBiz["McpAccessTokenBusiness"]
    filter --> tokenBiz
    tokenBiz --> tokenSvc["McpAccessTokenService<br/>生成、校验、吊销"]
    tokenSvc --> repo["GeoMcpAccessTokenRepository"] --> db[("geo_mcp_access_token")]
```

## 一次工具调用怎么走

```mermaid
sequenceDiagram
    participant Agent as agent
    participant Filter as 令牌过滤器
    participant Token as McpAccessTokenService
    participant Mcp as MCP 传输与服务
    participant Tool as 工具（McpToolSupport 包装）
    participant Biz as 模块 Business
    Agent->>Filter: POST /mcp，Authorization: Bearer 令牌
    Filter->>Token: 按 SHA-256 查令牌
    alt 不存在或已吊销
        Filter-->>Agent: 401，不说明原因
    else 有效
        Token->>Token: 记最后使用时间
        Filter->>Mcp: 放行
        Mcp->>Mcp: 校验 Origin，网页来源返回 403
        Mcp->>Tool: 按工具名调用，SDK 先按入参格式校验
        Tool->>Biz: 调一次 Business
        Biz-->>Tool: 结果或异常
        Tool-->>Agent: 结果写成 JSON；参数错误、不存在返回中文原因，其他异常只回固定提示
    end
```

发起类工具（发起任务、生成报告）立即返回编号，由后台执行，agent 再用查询工具看进度。

## 核心类

| 类 | 一句话 |
|---|---|
| `McpSecurityConfig` | `/mcp` 专用过滤链：只认 MCP 令牌，不认后台会话；排在后台过滤链前面，只匹配 `/mcp` 这一个地址 |
| `McpTokenAuthenticationFilter` | 读 Bearer 令牌交给令牌服务校验，有效时标记已登录，并把令牌名称带进调用日志 |
| `McpServerConfig` | 用官方 SDK 的无会话传输把 MCP 服务挂到 `/mcp`，收集所有工具 |
| `McpOriginValidator` | 网页来源和 `null` 来源返回 403；没带 Origin 的、浏览器扩展放行 |
| `McpToolSupport` | 所有工具共用的创建与调用包装：标注只读或会写数据，统一转换异常、记日志 |
| `ProjectMcpTools` 等 6 个 `McpToolProvider` | 每个业务模块一个，列出本模块开放的工具，每个工具只调一次 Business |
| `McpAccessTokenService` | 生成令牌（明文只返回一次，库里只存 SHA-256 和前几位）、校验、吊销 |

源码：[colorful-mcp](../../colorful-mcp/src/main/java/org/huangry/colorful/geo/mcp/)；设计、开放清单与实测见 [方案](../项目迭代/全局-MCP工具服务-方案.md) 和 [验收](../项目迭代/全局-MCP工具服务-验收.md)。

## 新业务接入改哪里

| 情况 | 要改的 | 不用改 |
|---|---|---|
| 新模块开放工具 | 在 colorful-mcp 的 `presentation/` 下新建一个 `McpToolProvider` 实现，用 `McpToolSupport.tool(...)`（只读）或 `writeTool(...)`（会写数据）创建，每个工具只调一次 Business | 过滤链、令牌、传输配置（启动时自动收集） |
| 已有模块加一个工具 | 在对应的 `*McpTools` 里加一项 | 同上 |
| 要接网页形式的客户端 | `McpOriginValidator` 给 http(s) 来源加允许名单 | 令牌校验 |

## 约束

- 只有一种令牌，不分权限，所有令牌都归唯一的管理员；令牌不过期，只能手动吊销；明文不落库、不进日志（2026-12-03 用户确认）。
- `/mcp` 不做跨站令牌校验（2026-12-03 用户同意）：令牌必须显式写在请求头里，跨站页面带不上。过滤链匹配范围不能放宽成 `/mcp/**`，否则拿着 MCP 令牌就能新建、吊销令牌。
- 删除类、密钥类操作不做成工具。
- 异常原文不交给 SDK：SDK 默认会把异常原文返回给 agent（2026-12-03 实测会带出数据库地址）；日志只记参数名，不记参数值。

## 已知待改

- `/mcp` 对公网开放还是只在内网访问，待确认；对公网开放时必须走 HTTPS，否则令牌会明文传输。
- 回归脚本 `.test/mcp-runtime-check.sh` 等在接口路径统一后改成了新路径，还没有运行过（见 [TODO](../TODO.md)）。
