# 诊断模块设计约定

诊断方案、诊断任务、诊断结果和诊断报告的模块级设计决策（与用户确认，原写在项目约定中，2026-11-19 原文移入）。
改动 `diagnosis/domain/service/`、`diagnosis/presentation/task/`、`diagnosis/application/`、诊断相关页面脚本（`static/admin/diagnos*`）或对应表时读取；跨模块的工程约定见 [项目约定](../project-conventions.md)。

## 诊断模块术语与命名线

| 业务概念 | 页面与注释用语 | 类名前缀 | 表 |
|---|---|---|---|
| 诊断方案 | 诊断方案 | `DiagnosisPlan` | `geo_diagnosis_plan` 及问题、渠道子表 |
| 一轮执行 | 诊断任务 | `DiagnosisTask` | `geo_diagnosis_task` |
| 一个问题在一个渠道上的一次调用记录 | 诊断结果（单次诊断） | `DiagnosisTaskResult` | `geo_diagnosis_task_result` |
| 一次任务的分析报告 | 诊断报告 | `DiagnosisReport` | `geo_diagnosis_report` |
| 报告中对单条诊断结果的分析 | 回答分析 | `DiagnosisReportResultAnalysis` | `geo_diagnosis_report_result_analysis` |

- 表名（2026-11-18 用户确认）：页面上独立管理的对象（方案、任务、报告）用短名，从属的表带所属对象前缀：方案的问题与渠道、任务的诊断结果、报告的回答分析。报告仍通过 `task_id` 关联所属任务，只是表名不再体现。
- 同一业务对象的表、实体、DAO、领域服务、Business、Response、Controller、后台任务、枚举及测试类沿同一前缀命名；改名时整组一起改，控制器测试保留 `Mgmt` 前缀（如 `MgmtDiagnosisReportControllerTest`）。
- “诊断结果”只指单条调用记录，“诊断报告”只指整份报告，两者不互相借用；不再使用“采样”，重复调用称“重复执行次数”。

## 诊断方案制题

- 地域必选（2026-11-16 用户确认）：生成候选时先按「母题语言」生成一套母题，再按每个地域行（地域 + 可空语言）改写；生成母题时把本次地域告诉模型，母题要在这些地域都成立。母题只用于改写和审核对照，不保存。手动添加的题和旧方案的题仍可不分地域。
- 问题面向哪些地域、用什么语言只看本次输入：项目档案的目标市场、目标语言只在页面上展示作参考，不发给制题模型，也不参与统计。

## 诊断报告分段执行

- 两段（2026-11-19 用户确认）：报告分「判定每条回答」与「生成报告内容」两段，`geo_diagnosis_report.stage` 记录执行到或停在哪一段（`JUDGE` / `CONTENT`），与 `status` 一起表示进度。只在两段之间设断点：判定每条回答都要调用模型、结果逐条落库，重跑只判失败的；第 2 段（维度归一、统计、优化建议、地域策略）只有几次调用，中间结果不另存，失败或中断时整段重做，不在第 2 段内部另加断点。
- 失败就暂停，不自动重试：判定段全部判完、有失败才暂停，不因连续失败提前停；第 2 段四步都跑完再看结果，有失败先保存本次内容再暂停。暂停后由用户选「重试」（只重做失败的部分）或「忽略失败继续」（按降级口径往下走：失败的回答不计入判定指标，失败的建议、策略显示生成失败）；已完成的报告也可重判失败的回答或重新生成报告内容。
- 建议与策略的“有效条目”口径（2026-11-21 用户确认）：模型输出经校验后，优化建议的发现与建议都没有一条有效条目、或地域策略三类都没有有效条目，都记为 FAILED，不把空结果当成功；只有一类为空仍算成功，页面该栏显示“暂无”。只有冻结的判定渠道被删除时报告失败（重跑不换渠道），早期失败的报告不能重跑。
- 分工（2026-11-22 按用户确认的 [后台分层约定](../project-conventions.md#分层与数据流) 更新）：按段调用领域能力、汇总结果与决定后续业务步骤由 application 层 Business 或应用执行器组织；`DiagnosisReportWorker` 只负责领取、调度和执行生命周期。段与状态的每次变化、重跑与忽略的前置条件仍在 `GeoDiagnosisReportService`，通过基础设施持久化能力以当前状态为条件写库；Controller、Worker 和应用执行器不另写状态规则。重新排队锁所属任务行，与生成新报告串行，同一任务同时最多一份报告在生成（暂停的不算）。这是目标职责调整，现有代码未在本次迁移，旧 Worker 业务编排不构成例外。
- 第 2 段子步骤进度（2026-11-19 用户确认）：只拆显示、不拆重试。执行器每步开始、结束时把四个子步骤（合并同义维度、统计、写优化建议、写地域策略）的状态与说明写入 `content_progress`，写地域策略逐个地域报进度；各步结果的说明集中在 `DiagnosisReportContentProgress`。进度写库失败只记警告、不中断生成，重新排队时清空；不要据此做重试或状态判断。
- 「补全报告」已删除（2026-11-19 用户确认）：早期报告缺内容时用「重新生成报告内容」整段重做，不再维护缺失部分清单。
- 代码分包（2026-11-19 用户确认）：`diagnosis/domain/service/report/` 下按段分包，包名与 `DiagnosisReportStage` 对应：`judge/` 放第 1 段（`ResultAnalyzer`、`ResultRuleAnalyzer`、`ResultJudgePrompt`），`content/` 放第 2 段，其下一个子包对应一个子步骤、包名与页面子步骤和 `DiagnosisReportContentProgress.Step` 一致（2026-11-22 用户确认，取代“字母序即子步骤顺序”）：`dimension/` 合并同义维度（`DimensionNormalizer`）、`summary/` 统计（`ReportSummarizer`）、`advice/` 写优化建议（`AdviceGenerator`）、`strategy/` 写地域策略（`RegionStrategyGenerator`）。包名不表达顺序，顺序写在 `content/package-info.java` 并以执行器的调用为准；不再用 `tactic` 这类页面上没有的伞词。第 2 段可以引用第 1 段的判定口径（如 `ResultRuleAnalyzer` 的来源常量），第 1 段不引用第 2 段。

## 诊断报告页面与导出网页

- 文件分工（2026-11-04 用户确认）：`static/admin/diagnosis-report-view.js`（`DiagnosisReportView`）渲染各页签及证据、回答片段，页面与导出网页共用；`diagnosis-report-export.js`（`DiagnosisReportExport`）组装并下载导出网页；`diagnosis-reports.js` 是页面本身（列表、生成、详情、两段进度、重试与重跑、弹窗）。页签的标识、标题、渲染函数与缺失提示只在 `DiagnosisReportView.tabs` 中定义；渲染函数不读全局状态，模型筛选与查看入口经第一个参数 `context` 传入。样式在导出时从当前页面内联。改报告页面时按下面两条写，导出自动跟上，不另改导出代码：
  - 页签内容只用已读取的报告数据同步渲染。点开后才另调接口取得的内容不会进入导出网页，需要时在 `DiagnosisReportExport.downloadReport` 中单独读取（如回答原文）。
  - 「看回答」「看证据」这类查看入口一律经 `context.entries` 生成（或用已有的 `quoteLine`、`answerLine`、`adviceItem`）：页面上是按钮，导出时是打开随网页导出的弹窗的链接，对应回答与证据一并导出。不在渲染函数里直接创建按钮并绑定点击，导出时按钮会被去掉。
- 筛选、排序、展开收起等其他交互不随导出带过去；需要在导出网页中可用时，在导出模块的 `exportPageScript` 中另加。
- 报告抬头、图表配色和打印版式的约定见 [管理后台界面约定](admin-ui.md#诊断报告的版式)（2026-11-27）。
- 页签内的子页签（如 ⑦ 的地域，2026-11-15）用带 `data-subtab-group`、`data-subtab`、`data-subtab-panel` 的链接，渲染函数不绑定事件：页面由 `diagnosis-reports.js` 委托点击后调用 `DiagnosisReportView.selectSubtab`，导出网页由 `exportPageScript` 切换。
- 报告语言（2026-11-16 用户确认）：生成报告时选择，默认中文，存 `geo_diagnosis_report.report_language`。由模型写出的解析内容按报告语言书写：逐条判定的观点概括与维度名、维度归一、优化建议、⑦ 地域策略；新增需要模型书写的报告内容也把报告语言传进提示词。问题、回答、引用片段、来源和品牌名保持原文，不翻译。代码拼出的问题标题、指标名与页面固定文字保持中文，不做页面多语言。
