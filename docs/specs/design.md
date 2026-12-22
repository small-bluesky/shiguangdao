# 拾光岛 MVP 技术设计

> 本文的“现状”指立项时的工程状态。当前实现另见[运行指南](../engineering/running.md)和[演示接口](../../shared/src/main/kotlin/com/shiguangdao/shared/MvpContracts.kt)。

| 项 | 内容 |
|---|---|
| 版本 | v1.0，2026-12-20 |
| 依据 | `spec.md` v1.0（F0–F7 需求规格）；`docs/product/prd.md` v2.2；`docs/engineering/technical.md` v1.1（选型、算法、数据模型已定稿）；原型 `docs/design/prototype/index.html` v2.2（交互与视觉基准） |
| 范围 | M0 开发侧先行事项 + M1–M5 全部功能的技术实现方案：系统架构、模块划分、数据库表结构、核心流程详细设计、客户端-服务端接口、M1 实现顺序 |
| 现状 | 仓库为空项目（0 源文件），**全部功能为新建**，无存量代码可复用；技术文档 v1.1 已完成方案研究与选型核验，本设计直接采用其结论，不再重复方案比选 |
| 约束 | 需求编号 Fx-Rn / 验收 Fx-An 均引自 `spec.md`，本文各方案标注对应编号以保证可追溯 |

---

# 一、需求与存量功能关系分析

## 1.1 需求功能与存量功能对比

### 1.1.1 已实现功能

仓库当前无任何源代码（0 文件），**不存在代码级已实现功能**，F0–F7 全部需求匹配度为 0%，均需新建。

但项目存在三类**已定稿的文档资产**，它们不提供可运行实现，却已把「选型、算法、数据模型、交互基准」研究定稿，是本设计的直接输入，可避免二次方案比选：

| 文档资产 | 已定稿结论 | 位置 | 对设计的意义 |
|---|---|---|---|
| 技术文档 v1.1 | 技术选型锁定（§2.2）、识别管线（§4）、小岛模型调用（§5）、排程算法（§6）、提醒引擎（§7）、旅行币与支付（§8）、数据模型（§9）、评测体系（§12）、待核实清单（§14） | `docs/engineering/technical.md` | 选型与算法直接采用，含 12-18/12-19 两轮核验结论 |
| 可交互原型 v2.2 | 页面路由表、出发页/地图/存链接/排程/行程/存档/我的的交互与视觉基准，390×844 走查通过 | `docs/design/prototype/index.html` | 客户端页面结构与交互以此为准（spec.md F1-R15、F3-R7 等） |
| spec.md v1.0 | F0–F7 约 100 条 EARS 需求、数据约束（§6）、依赖关系与里程碑（§7） | `docs/specs/spec.md` | 本设计的验收基准与范围边界 |

### 1.1.2 需要扩展的功能

无。没有存量代码，不存在「部分匹配、需改造」的功能；所有需求要么直接新建，要么直接采用文档资产中的定稿结论。

### 1.1.3 需要新增的功能或接口

按目标仓库的五个模块分组（目录结构为技术文档 §2.2 定稿：`app/`、`server/`、`shared/`、`solver/`、`eval/`、`docs/`）。

**A. `shared/`（共用规则，Kotlin 多平台模块，服务端/客户端/测试共用）**

| 功能点 | 输入 | 输出 | 核心逻辑 | 依赖 | 对应需求 |
|---|---|---|---|---|---|
| 领域数据类 | — | user/space/spot/trip/memory/coin 等数据类 | 与 §2.3 数据模型一一对应；枚举（点位类型、节奏、记忆 kind、原因码）全部在此定义 | 无 | F0-R3、§6 数据约束 |
| 小红书短链识别规则 | 任意文本 | 短链或 null | 正则 `(?:https?://)?xhslink\.(?:com\.(?:cn))?/[a-z]/[A-Za-z0-9]+` + 「小红书」二次判定；按 M0 样本表回归 | 无 | F1-R2、F1-R5 |
| 抽取 schema | — | `extract.schema.json`（送模型与程序校验同一份） | JSON Schema 严格模式，见 2.1.3.2 | 无 | F0-R3、F1-R14、§6.3 |
| 校验规则 | 模型输出 | 通过/丢弃 | 证据必须是原文子串、摘要 30 字截断、地点数 ≤30、坐标 GCJ-02 | 数据类 | F1-R14、§6.1–6.3 |
| 日落计算 | 坐标 + 日期 | 日落时刻 | NOAA 太阳位置公式，只依赖坐标和日期，不调接口 | 无 | F0-R3、F4-R7 |
| 提醒规则 | 空间数据快照 | 提醒列表（类型/事实/去重键/过期时间） | 四类触发函数（天气/对方新存/存档/出发前核对），见 2.1.3.7 | 数据类 | F3-R12~R17 |
| 扣币规则 | 扣币请求 | 扣币明细 | 先赠送后充值、幂等键去重、失败不扣，见 2.1.3.4 | 数据类 | F7-R6~R7 |
| 文案模板 | 数据字段 | 提醒/推送/问小岛回答文案 | 模板 + 数据拼装，数字日期地名出自数据库；禁用词由 eval 扫描 | 数据类 | F3-R16、F3-R6 |
| 配置项 | — | 排程参数/候选排序权重/天气阈值 | 停留时长、步数系数、节奏预算、雾凇规则等初值，内测中调 | 数据类 | F4-R9、F3-R10 |

**B. `server/`（Ktor 3 服务端，JVM 21）**

| 功能点 | 输入 | 输出 | 核心逻辑 | 依赖 | 对应需求 |
|---|---|---|---|---|---|
| 认证服务 | 一键登录 token / 短信验证码 | 会话 token | 阿里云号码认证，失败降级短信；手机号仅存哈希 | 号码认证 SDK | §4.3-9 |
| 空间服务 | 邀请码、出发地、解绑请求 | 空间/成员关系 | 新建空间送币、邀请有效期、单人模式、解绑分账，见 2.1.3.5 | PostgreSQL | F6-R3~R6、F7-R2 |
| 识别管线 | 短链或截图（≤9 张） | 识别结果（地点列表+状态标签） | 读笔记页面→模型抽取→证据校验→POI 落点→匹配度→去重，见 2.1.3.1 | 百炼、高德 POI、shared | F1-R9~R14 |
| 识别频控 | 识别请求 | 放行/拒绝 | 每空间每日计数上限（Redis 或 PG 计数表） | PG | F1-R10、F1-R22 |
| 点位服务 | 保存/勾选/拖图钉/选候选 | 点位与归属 | 去重合并（POI ID 相同或 50 米内名称相似）、spot_want 归属、机位坐标独立修改 | PG、高德 | F1-R18~R21、F2-R11、§6.1 |
| 排程服务 | 排程参数 + 参与点 + 幂等键 | 行程（含没排进原因） | 距离矩阵→solver 求解→规则校验→扣币事务，见 2.1.3.3/2.1.3.4 | solver、高德距离、PG | F4-R1~R19 |
| 改程服务 | 口语指令 + 行程 ID + 幂等键 | 新版本行程 | 模型转 ops→程序校验→旧解重跑 ILS（限时 1s）→扣币事务 | 百炼、solver | F4-R16 |
| 问小岛服务 | 一句话 | 意图 + 模板回答 + 按钮去处 | 链接正则先行；意图模型判断 + 程序校验（城市不在空间列表置空），见 2.1.3.2 | 百炼、shared 模板 | F3-R1~R6 |
| 存档服务 | 勾选与回答 | 点位状态 + 记忆 + 送币 | 确认去过（唯一来源）→规则生成 4 问→点选换算/打字抽取→记忆覆盖，见 2.1.3.6 | 百炼、PG | F5-R1~R11 |
| 提醒引擎 | 每日 07:00 定时信号 | 提醒 + 推送 | 四类触发函数 + 去重键 + 推送约束（每日 1 条、7 天不重复） | shared、和风、推送 | F3-R12~R17 |
| 旅行币服务 | 排程/改程/充值/退款 | 账本变更 | 先算后扣、幂等、两种币分开记账，见 2.1.3.4 | PG 事务 | F7 全部 |
| 支付服务 | 充值订单、异步通知 | 到账 | 服务端下单→客户端拉起→异步通知验签、核对金额、按订单号幂等入账；主动对账兜底 | 微信支付、支付宝 | F7-R10、§7.2 |
| 同步服务 | 客户端 cursor | 增量变更集 | 变更日志表 + cursor 递增，双人空间增量同步，见 2.1.3.5 | PG | F4-R17、F2 流程 |
| 导出服务 | 空间 ID | CSV 流 | UTF-8 带 BOM，字段：地名/坐标/城市/谁想去/去过没有/原文链接 | PG | F6-R8 |
| 用量记录 | 每个花钱请求 | usage_log 一行 | token/高德次数/天气次数/耗时，供定价测算 | PG | §4.4-3 |

**C. `app/`（Android 客户端，Kotlin + Compose + Material 3，单 Activity）**

| 功能点 | 输入 | 输出 | 核心逻辑 | 依赖 | 对应需求 |
|---|---|---|---|---|---|
| 隐私前置启动流 | 首次启动 | 同意/退出 | 同意前不初始化任何 SDK；同意后按序调高德隐私接口再进地图页 | 高德 SDK | §4.3-1、技术文档 §3.2 |
| 登录与建空间 | 一键登录/短信 | 会话 + 空间 | 登录→新建空间（设出发地）或接受邀请→进出发页 | server | F6-R4~R5 |
| 剪贴板识别 | ON_START 生命周期 | 提示条或无 | 开关开启才读；`getPrimaryClipDescription` 预判→`getPrimaryClip` 取文本→短链正则；本机只存哈希去重 | shared | F1-R2~R5 |
| 分享接收 | ACTION_SEND | 存链接页 | text/plain 与 image/*（≤9 张）注册 | 无 | F1-R8 |
| 存链接页 | 粘贴/截图/分享 | 识别结果页 | 粘贴控件（四厂商用 SecurityPasteView）、照片选择器、识别轮询、跨城分段展示、勾选状态保持 | server | F1-R1~R21 |
| 地图三层 | 城市聚合/点位 | 气泡层、图钉层、详情 | AndroidView 包 MapView；自绘五态图钉；200 点 1 秒（Room 先读后同步）；审图号左下角 | 高德 3D SDK、Room | F2-R1~R12 |
| 跳高德 | 点「导航」 | 深链跳转 | `amapuri://route/plan/` 传机位坐标（拖后优先），`dev=0`；`<queries>` 判安装 | 无 | F2-R10 |
| 排程弹层与行程页 | 排程参数 | 行程展示/改程 | 参与点勾选、记忆参考列表、扣币告知、按天画线、覆盖率、没排进原因与换法 | server | F4-R1~R18 |
| 出发页 | — | 头部/问小岛入口/剪贴板条/仪表盘/出行轮播/提醒列表 | 仪表盘实时计算（不缓存）、假期卡前 14 天出现、提醒排序 | server | F3 全部 |
| 问小岛对话页 | 一句话 | 回答 + 按钮去处 | 页头常驻「内容由 AI 生成」；八类去处映射 | server | F3-R1~R6 |
| 存档对话页 | 行程 ID | 勾选 + 4 问 + 记忆确认 | 本机定时通知（结束次日 10:00，最多再 1 次）；点选/打字；当场说出记下了什么 | server、本机通知 | F5 全部 |
| 我的 | — | 统计/行程列表/岛内入口/设置 | 单人模式隐藏双人元素；邀请链接分享；导出 CSV（创建文件）；注销入口 | server | F6 全部 |
| 旅行币页 | — | 余额/怎么扣/充值/记录 | 价格全部「待定」；扣币按钮写余额 | server | F7-R3~R5 |
| Room 缓存 | 同步数据 | 本地库 | 点位/行程/记忆镜像表 + cursor；离线可看 | Room | §4.2-3 |
| 行程长图 | 行程数据 | 分享图片 | Compose 离屏渲染 + 系统分享，带 AI 生成标识 | 无 | F4-R17、§4.3-5 |

**D. `solver/`（排程算法，纯 JVM 库，无外部依赖）**

| 功能点 | 输入 | 输出 | 核心逻辑 | 依赖 | 对应需求 |
|---|---|---|---|---|---|
| TOPTW 建模 | 候选点（≤40）、天数、节奏、约束 | 模型实例 | 得分（都想去 100/单人 10）、停留时长、时间窗、步数估算，见 2.1.3.3 | shared 数据类 | F4-R6~R13 |
| ILS 求解器 | 模型实例 | 初始解 | 插入（得分²÷时间贪心）→扰动→150 轮无改进或 2 秒停；改程用旧解暖启动限时 1 秒 | 无 | F4-R13、§4.1-3 |
| 公平交换 | 最好解 | 调整后解 | 单人想去的点互换，总分不降、两人点数差变小 | 无 | F4-R10 |
| 规则校验器 | 解 | 通过/移出+原因码 | R1–R6 逐站检查，移出后对空档重跑插入直到全过 | shared | F4-R13、F4-A1 |
| 换法生成 | 解 + 没排进点 | 换法或无 | 找「只有一人想去且位置未确认」的可换点，两人点数差不变大 | 无 | F4-R15 |

**E. `eval/`（评测脚本与测试集）**

| 功能点 | 输入 | 输出 | 核心逻辑 | 依赖 | 对应需求 |
|---|---|---|---|---|---|
| 识别测试集 | 50 链接 + 20 截图（人工标注） | 召回/准确/待确认指标 | 认出且坐标 200 米内 ≥80%；错坐标不标待确认次数 =0 | server 识别管线 | F0-R2、F1-A2 |
| 意图测试集 | 60 句真实说法 | 去处正确率 | ≥90% 带对，拿不准走 other | server 问小岛 | F0-R2、F3-A1 |
| 排程测试集 | 100 组输入（3 座城真实 POI） | R1–R4 违反次数/耗时/点数差 | 三类错误 0 次；耗时 P90 ≤2s | solver | F0-R2、F4-A1 |
| 记忆抽取测试集 | 40 句存档打字回答 | scope 抽错次数/漏记率 | 归属抽错 =0 | server 存档 | F0-R2、F5-A5 |
| 文案检查 | 全部文案模板 | 通过/失败 | 扫禁用词（为你精选/专属/宝藏/氛围感/快来看看/小岛为你）与示例价格 | shared 模板 | §4.4-4 |
| 回归触发 | 模型/提示词变更 | 重跑报告 | 变更即重跑识别测试集 | eval | F0-R4 |

## 1.2 存量功能详细分析（文档资产约束）

本节解读三份文档资产对设计的**硬约束**，替代对不存在代码的分析；违反任何一条都会导致设计无法落地或验收失败。

**1. 选型契约（技术文档 §2.2，全部「已研究但未实现」状态核验）**
- 客户端 Kotlin + Compose + Material 3、单 Activity + Navigation Compose、minSdk 26；高德 3D SDK 版本锁定 `11.3.100_loc11.3.101_sea9.8.1`，禁用 `latest.integration`。
- 服务端 Kotlin + Ktor 3、JVM 21；数据库 PostgreSQL（阿里云 RDS 华北 2）；本地缓存 Room。
- 大模型 `qwen3.7-plus` 写死快照、温度 0、JSON Schema 严格模式、超时 8 秒重试 1 次——模型或提示词每次变更必须重跑识别测试集（F0-R4）。
- 距离测量 2 公里内步行、其余驾车；POI 用 `v5/place/text` 且 `city_limit=true`；天气用和风 `/weather/v1/daily`（旧版 v7 不接）。

**2. 业务规则红线（spec.md §4.3 + 技术文档 §1）**
- 大模型只做抽取和改写，不做决定：排哪几个点、几点到全部由 solver 与规则算。
- 坐标一律 GCJ-02；大模型不给坐标，地名经高德 POI 落点，匹配不上标「待确认」，不猜。
- 「去过」只由存档确认产生（F2-R7、F5-R3），无手动入口——数据模型 `spot.visited_at` 只有一个写入方。
- 扣币与结果同事务、先算后扣、幂等键唯一（F7-R6）；识别/问小岛/存档不扣币。
- 不存小红书正文、原图、截图；图片在请求内存里过模型，请求结束即丢。

**3. 性能预算（spec.md §4.1）**
- 识别 P90 ≤10s（读页面预算 3s、模型 8s 超时、POI 并发）；排程限时 2s、改程 1s；200 点城市页已缓存 ≤1s——决定识别走异步轮询、排程在服务端 JVM 跑、地图先读 Room 再同步。

**4. 扩展点（技术文档 §6.1、§7.2）**
- 停留时长、步数系数（步行 ×1.4 步/米 + 每站固定步数）、节奏预算、余量比例（85%/75%）、候选城市排序权重、天气命中阈值（雾凇规则为初版）——全部放 `shared/` 配置，内测中调，不在代码里写死。

**5. 合规前置（spec.md §4.3）**
- 隐私同意前不初始化任何 SDK；高德隐私接口调用顺序错误会白屏；通知权限第一次排好行程才申请；剪贴板只认短链、非链接丢弃不上传；AI 生成标识四处常驻；导出 CSV 带隐式标识。

---

# 二、增量设计方案

## 2.1 实现模型

### 2.1.1 上下文视图

```plantuml
@startuml
rectangle "Android 手机" as Phone {
  rectangle "拾光岛 App\nKotlin · Compose · MD3" as App
  database "Room\n本地缓存" as RoomDB
  rectangle "高德 3D 地图 SDK\nMapView(AndroidView)" as MapSDK
  rectangle "本机定时通知\n(存档提醒)" as LocalNotif
}
cloud "服务端 Ktor 3 · JVM 21\n识别 · 排程 · 小岛 · 提醒 · 旅行币 · 同步" as API
database "PostgreSQL\n(阿里云 RDS 华北2)" as PG

cloud "阿里云百炼\nqwen3.7-plus(快照写死)" as LLM
cloud "高德 Web 服务\nPOI 2.0 · 距离测量" as AmapSrv
cloud "和风天气\n/weather/v1/daily" as QW
cloud "阿里云移动推送\n厂商通道" as Push
cloud "微信支付 · 支付宝\n(异步通知)" as Pay
cloud "小红书笔记页面\n(短链 302)" as XHS
cloud "阿里云号码认证" as Auth
rectangle "高德地图 App\namapuri 深链" as AmapApp
rectangle "微信\n(系统分享)" as WeChat

App --> RoomDB
App --> MapSDK
App --> LocalNotif
App --> API : HTTPS/JSON\n识别·排程·同步(高频)
API --> PG : 事务(扣币/行程)
API --> LLM : 抽取·意图·记忆·改程(8s超时)
API --> AmapSrv : POI落点·距离矩阵(排程时)
API --> QW : 每日07:00批量(10天预报)
API --> Push : 天气/对方新存(每日≤1条)
API --> Pay : 下单;异步通知回调
API --> XHS : 单篇读取(用户触发)
API --> Auth : 一键登录
App --> AmapApp : 导航深链(机位坐标)
App --> WeChat : 长图/邀请链接(系统分享)
@enduml
```

调用频率说明：客户端↔服务端为高频 HTTPS/JSON（识别轮询 2s 一次、同步进 App 后台拉增量）；服务端→外部系统均为低频按需（大模型随用户操作、天气每日定时一次批量、支付仅充值时）。每日 07:00 定时任务由服务端调度器触发提醒引擎（技术文档 §7.1）。

### 2.1.2 服务/组件总体架构

模块划分与职责（目录即模块，构建依赖单向：`app`/`server` → `shared`；`server` → `solver`；`eval` → 全部）：

```plantuml
@startuml
package "app (Android)" {
  [ui-compose] as UI
  [map-amap] as Map
  [clip-xhs] as Clip
  [room-cache] as RoomC
  [nav-deeplink] as Nav
  [push-local] as PL
}
package "server (Ktor)" {
  [api-routes] as Routes
  [recognize-pipeline] as Recog
  [trip-service] as TripSvc
  [island-service] as Island
  [reminder-engine] as Remind
  [coin-service] as Coin
  [pay-service] as PaySvc
  [sync-service] as Sync
}
package "solver (纯JVM库)" {
  [ils-solver] as ILS
  [rule-checker] as Check
}
package "shared (共用)" {
  [model] as SModel
  [schema] as SSchema
  [rules] as SRules
  [templates] as STpl
  [config] as SCfg
}
package "eval" {
  [testsets] as Eval
}

UI --> Routes
UI --> SModel
Map --> SModel
Clip --> SSchema
RoomC --> SModel
Routes --> Recog
Routes --> TripSvc
Routes --> Island
Routes --> Coin
TripSvc --> ILS
TripSvc --> Check
TripSvc --> Coin
TripSvc --> SRules
Recog --> SSchema
Recog --> SRules
Island --> SSchema
Remind --> SRules
Remind --> STpl
Coin --> SRules
Sync --> SModel
ILS --> SModel
Check --> SRules
STpl --> SModel
SRules --> SModel
SCfg ..> SRules
Eval --> Recog
Eval --> ILS
Eval --> Island
@enduml
```

核心组件职责与关键决策：

| 组件 | 职责 | 关键设计决策 |
|---|---|---|
| `app/ui-compose` | 8 个路由页面（技术文档 §3.1 路由表）+ 底栏三 Tab | 单 Activity + Navigation Compose；推送点开直达路由不落首页 |
| `app/map-amap` | 三层地图、五态图钉、拖图钉、审图号 | AndroidView 包 MapView 自管生命周期；图钉自绘位图；气泡用服务端聚合数字不在图上画 200 个点 |
| `app/clip-xhs` | 剪贴板识别与去重 | ON_START 读一次；两段式读取（Description 预判不弹提示）；本机只存哈希 |
| `app/room-cache` | 点位/行程/记忆镜像 + 同步 cursor | 先读缓存渲染（1 秒达标），后台拉增量刷新；离线可看 |
| `server/recognize-pipeline` | 识别全流程（2.1.3.1） | 异步任务 + 轮询（P90 10s 内）；截图不落盘内存过模型 |
| `server/trip-service` | 排程/改程编排 + 扣币事务 | 先算后扣：solver 出解→规则校验→事务（查余额→扣币→存版本） |
| `server/reminder-engine` | 每日 07:00 四类触发函数 | 规则代码在 shared，引擎只做调度与推送分发 |
| `server/coin-service` | 账本、扣序、幂等、退款 | `coin_ledger.idem_key` 唯一约束兜底重试 |
| `server/sync-service` | 变更日志 + cursor 增量下发 | 双人空间「对方打开 App 就能看到」的实现基础（F4-R17） |
| `solver/ils-solver` | TOPTW 求解 | 纯函数无 IO，方便 eval 直调跑 100 组测试集 |
| `shared` | 数据类、schema、校验、提醒规则、扣币规则、日落、模板、配置 | 规则只写一份；客户端服务端测试共用（§4.4-1） |

配置项清单（初值全部进 `shared/config`，内测中调，不在代码写死）：

| 配置 | 初值 | 来源 |
|---|---|---|
| 停留时长（分钟） | 机位 30、街区 60、景区 120、美食 60、玩 60 | 技术文档 §6.1 |
| 节奏预算 | 轻松 10:00–19:00、正常 9:00–20:00、暴走 8:00–22:00 | 技术文档 §6.1 |
| 步数上限默认 | 轻松 1.2 万、正常 1.8 万、暴走 2.5 万 | F4-R9 |
| 步数估算 | 步行距离 ×1.4 步/米 + 每站固定（街区 2000、景区 4000、其余 300） | 技术文档 §6.1 |
| 余量 | 排满 ≤ 预算 85%（轻松 75%） | F4-R11 |
| 得分 | 都想去 100、单人 10 | 技术文档 §6.1 |
| 饭点窗口 | 午饭 11:30–13:00、晚饭 17:30–19:00 | F4-R8 |
| 日落窗口 | 日落前 40 分钟 ~ 日落 | F4-R7 |
| 候选城市排序权重 | 没去点数/都想去/当季/路程加权 | F3-R10 |
| 识别每日上限、单价、送币数量 | 待定（M5 定价后回填） | F1-R10、F7-R3 |
| 天气命中规则 | 雪 400–410/499；雪后 D+1/D+2；雾凇 ≤−20℃ 且晴多云；晴 100–103；雾 500/501/509/510/514/515 | 技术文档 §7.2 |
| 法定假期 | 每年国务院发布后手工写入 | §4.4-6 |

### 2.1.3 实现设计文档

#### 2.1.3.1 识别管线（读笔记页面 → 抽取 → 落点 → 去重）

覆盖 F1-R9~R14、F1-A1~A3。服务端异步任务模型：客户端 POST 后立即拿 `recognition_id`，2 秒间隔轮询，服务端单任务限时 10 秒。

```plantuml
@startuml
start
:客户端提交(kind=link|screenshot\n短链或压缩后截图≤9张);
:频控检查(空间/日上限);
if (超限?) then (是)
  :返回 LIMIT_REACHED;
  stop
endif
:创建识别任务(状态=pending);
:轮询接口立即可查;
partition "异步执行(限时10s)" {
  if (kind=link?) then (链接)
    :展开短链(302→笔记页,带xsec_token);
    if (读页面成功?) then (是)
      :取标题/正文/图片列表/作者/发布时间;
      :正文+图片一起送模型;
    else (否·被删/风控/格式变化)
      :标记 partial=true\n(作者/发布时间置空);
      :返回降级提示,等待用户补截图;
      stop
    endif
  else (截图)
    :图片长边压至2000px内;
    :内存中送模型(不落盘,请求结束即丢);
  endif
  :模型按 extract.schema 返回\n(places[]含name/city/kind/dish/how/best_time/evidence);
  :程序校验:每个地点 evidence\n必须是正文或 ocr_text 子串,否则丢弃;
  :摘要 how>30字截断,地点数≤30;
  :跨城笔记按各点自带 city 分段;
  parallel
    :逐地点并发调高德 POI\n(keywords+region+city_limit,page_size=5);
  end parallel
  :匹配度判定(名称相似度+类型相符+同篇距离 三项加权);
  if (第一名够高且与第二名拉开?) then (是)
    :自动落点(status=confirmed);
  else (否)
    :status=pending + 最多3个候选(candidates jsonb);
  endif
  :空间内去重:POI ID相同\n或50米内名称相似 → 标「你存过/对方存过」;
  :任务状态=done,返回地点列表+状态标签;
}
stop
@enduml
```

关键规则：
- **视频笔记**（F1-R12）：只送标题和封面文字进模型，视频解析不做。
- **降级合并**（F1-R11）：用户补截图后，截图识别结果并入同一地点列表，客户端已勾选/已取消的保持原样（结果按 `recognition_id` 追加，勾选状态在客户端本地持有）。
- **匹配度两个阈值**（自动落点阈值、候选拉开阈值）在识别测试集上定，然后冻结（技术文档 §12.1）。
- **频控**：每空间每日计数，超限返回错误码，次日自动恢复。
- **耗时记录**：读页面/模型/POI 三段分别记入 `usage_log.ms`，M1 实测后回填预算。

#### 2.1.3.2 大模型调用契约（四处调用，只填 schema 不做决定）

统一调用参数（技术文档 §5.4）：JSON Schema 严格模式、关闭思考、温度 0、超时 8 秒重试 1 次、快照名写死；再失败统一返回「小岛这会儿没反应，稍后再试」，不扣币。

| 调用点 | 输入 | 输出 schema（关键字段） | 程序校验 |
|---|---|---|---|
| 识别抽取 | 正文 + 图片 | `extract.schema.json`：`places[]{name≤30, city≤20, kind∈[机位/街区/景区/美食/玩], dish≤40, how≤30, best_time{months[], daypart, weather}, evidence≤80}` | evidence 必须是原文/ocr_text 子串，否则丢弃该地点 |
| 问小岛意图 | 一句话 + 空间上下文摘要（城市列表/最近行程/待存档/下一假期） | `{intent∈[holiday_where|weekend_where|trip_status|archive|memory|modify_trip|other], city|null}` | city 不在空间城市列表→置空；modify_trip 一律带去行程页；链接正则命中则不调模型直进存链接页（F3-R3） |
| 存档打字整理 | 用户原话 | `{memories[]{scope∈[both|me|partner], kind∈[start_time|step_cap|queue_tolerance|sunset_wait|interest|food|lodging|other], value, text≤30字, evidence}}` | evidence 必须是原话子串，否则丢弃该条不落记忆（F5 异常 1） |
| 改行程指令 | 口语指令 + 行程上下文 | `{ops[]{op∈[remove|add|lock_day|set_start|set_step_cap|set_pace], spot_id|null, day|null, value|null}, remember|null}` | spot_id 必须在这份行程或该城收藏里；remember 非空先问用户「要记住吗」，确认才落记忆（F4-R16） |

schema 文件放 `shared/extract.schema.json` 等，送模型与程序校验用同一份（F0-R3）。

#### 2.1.3.3 排程（ILS + 饭点窗口 + 规则校验）

覆盖 F4-R6~R15、F4-A1~A3。问题建模为带时间窗的团队定向越野（TOPTW）：

| 建模量 | 取值 | 需求依据 |
|---|---|---|
| 天数 D | 1–3 | F4-R2 |
| 候选点 | 该城没去过且用户勾选参与的点，≤40 | F4-R3 |
| 得分 | 都想去 100；只有一人想去 10 | F4-R10 |
| 时间窗 | 开放时间 ∩ 最佳时段 ∩ 当天预算；「日落」点 = 日落前 40 分钟~日落（shared 日落公式算） | F4-R7 |
| 第 1 天开始 | 到达时间（出发地→该城距离估算，行程页可改） | F4-R6 |
| 路程 | 2 公里内步行、其余驾车（当打车）；高德距离测量，矩阵仅本次请求内存使用 | 技术文档 §6.6 |
| 步数 | 步行 ×1.4 步/米 + 每站固定步数；上限取记忆 step_cap，无记忆用节奏默认档 | F4-R9 |
| 余量 | 每天排满 ≤ 预算 85%（轻松 75%）；有存档按「累不累」回答收紧 | F4-R11 |
| 时间粒度 | 10 分钟 | F4-R12 |

**饭点窗口**（F4-R8）：美食店作为特殊约束点——只能插入午饭 11:30–13:00、晚饭 17:30–19:00 窗口，插入评分在「得分²÷时间」之外叠加与前后景点顺路度（距离矩阵已有，取前后两段路程之和最小）；两人收藏无美食店时按记忆 kind=food 找候选城 POI，找不到留白（行程该饭点显示「你们自己定」）。

**ILS 流程**（solver，纯 JVM 无 IO，限时 2 秒；改程用旧解暖启动限时 1 秒）：

```plantuml
@startuml
start
:构建 TOPTW 实例\n(候选点/时间窗/得分/步数上限/饭点窗口);
:距离矩阵(高德,步行驾车各≤40次批量调用);
repeat
  :插入:对每个未排点找所有可行插入位\n(时间窗 Wait/MaxShift 快速判断+步数+余量),\n取 得分²÷增加时间 最大者;
  if (无可插入?) then (是)
    :扰动:每条路线从第p位连续删k个点(p,k递增);
  endif
repeat backward
  is (连续150轮无改进 或 用时≥2s?)
repeat while
:no;
endrepeat
endrepeat
:取历史最好解;
:公平交换:单人想去的点互换,\n总分不降且两人点数差变小则换;
:规则校验器逐站检查(R1–R6,时间先取整到10分钟);
if (存在违反?) then (是)
  :移出违反点(记原因码),对剩余空档重跑插入;
  note right: 都想去的点被移出\n=算法缺陷,记日志,评测计错
else (否)
endif
:输出:按天停靠序列+没排进点(原因码+换法);
stop
@enduml
```

**规则校验表**（shared/rules，评测即跑这张表，F4-A1）：

| 编号 | 规则 | 违反时 |
|---|---|---|
| R1 | 「日落」点停留时段覆盖日落前 30 分钟 | 移出，原因 `SUNSET` |
| R2 | 到达和离开都在开放时间内 | 移出，原因 `CLOSED` |
| R3 | 当天估算步数 ≤ 上限 | 移出当天得分最低点，原因 `STEPS` |
| R4 | 当天结束时间 ≤ 预算 × 余量 | 移出，原因 `TIME` |
| R5 | 不在最佳月份的点不排 | 排前过滤，原因 `SEASON` |
| R6 | 都想去的点能排下时全部排进 | 失败视为算法缺陷，记日志，评测计错 |

**没排进原因与换法**（F4-R15）：六种原因码 `TIME/SUNSET/CLOSED/STEPS/FAR/SEASON`（FAR=插进任何一天都要多绕 30 分钟以上）；换法在已排点里找「只有一人想去且位置未确认」的点，换掉后该点能排进且两人点数差不变大；文案由模板拼（如 FAR 模板含谁想去/点/方位/多绕分钟数），找不到换法只写原因。

#### 2.1.3.4 扣币事务（先算后扣 + 幂等 + 两种币）

覆盖 F7-R1~R7、F4-R19、F7-A1~A3。

```plantuml
@startuml
participant "客户端" as App
participant "trip-service" as Trip
participant "solver" as Solver
participant "coin-service" as Coin
database "PostgreSQL" as PG

App -> Trip: 排程/改程请求(带幂等键 idem_key)
Trip -> PG: 查 idem_key 是否已处理
alt 已处理
  Trip --> App: 返回原结果(不重复扣、不重复生成)
else 未处理
  Trip -> Trip: 查余额,不够则拒绝(不发起求解)
  Trip -> Solver: 求解(限时2s/改程1s)
  Solver --> Trip: 解
  Trip -> Trip: 规则校验 R1–R6
  alt 算法失败或校验失败
    Trip --> App: 返回失败原因,不扣币、不存行程
  else 通过
    group 事务(BEGIN … COMMIT)
      Trip -> PG: SELECT 余额 FOR UPDATE
      Trip -> Coin: 写扣币明细(kind=gift先扣,不足按充值先后扣paid,\n逐笔记 balance_after)
      Trip -> PG: 存行程新版本(trip_stop/trip_skip)\n+ 变更日志(sync)
      Trip -> PG: usage_log 一行
    end
    Trip --> App: 行程结果
  end
end
@enduml
```

设计要点：
- **先算后扣**：算法与校验全部通过才开事务；任何失败路径都不触碰账本（F4-R19、F7-A1）。
- **幂等两层**：请求级 `idem_key` 先查结果表（重试直接返回原结果）；账本级 `coin_ledger.idem_key` 唯一约束兜底（并发重试只插一行，F7-A2）。
- **扣序**：先扣赠送币，再按充值先后扣充值币，逐笔写 `balance_after`，退款按笔折算有据可查（F7-R7、F7-A3）。
- **送币**：新空间送够排一次的币（F7-R2）、存档答完送币（F5-R9），均写 gift 流水。
- **解绑分账**（F6-R6）：充值币归付钱的人（按 `coin_ledger.user_id` 归属），赠送币两人平分向下取整；分账在解绑事务内完成。

#### 2.1.3.5 双人空间同步（单人模式 → 邀请 → 增量同步 → 解绑）

覆盖 F6-R3~R6、F4-R17、F2 交互流程。

**空间状态机**：

```plantuml
@startuml
[*] --> 单人模式 : 新建空间(设出发地,送首次币)
单人模式 : 完整可用:存/看/排/存档\n隐藏双人元素(图钉只有橙色,\n覆盖率只显示我,无对方新存提醒)
单人模式 --> 双人空间 : 对方接受邀请(邀请码有效期内)
双人空间 : 收藏合到一张地图\nspot_want 补全归属\n提醒/覆盖率自动补双人元素
双人空间 --> 双人空间 : 增量同步(变更日志+cursor)
双人空间 --> 解绑中 : 任一方发起解绑
解绑中 --> 两个单人空间 : 分账事务(见2.1.3.4)
@enduml
```

**增量同步协议**（`server/sync-service`）：
- 服务端所有写操作（存点、行程版本、记忆、去过状态、余额）同步写一张变更日志表（记录实体类型、实体 ID、空间 ID、单调递增 cursor）。
- 客户端进前台/进地图页时带本地 cursor 调 `GET /spaces/{id}/sync`，服务端返回该 cursor 之后的全部变更；客户端写 Room 并推进 cursor。
- 「对方打开 App 就能看到」（F4-R17）由此实现：对方存点/排程 → 变更日志 → 我打开 App 拉增量 → Room 更新 → 地图/行程刷新。
- 约束：一个用户同一时间只属于一个空间（member 表唯一性）；邀请码过期或对方已有空间时拒绝加入（F6 异常 1/2）。

**解绑分账事务**（单事务）：
1. 按 `spot_want` 把点分给各自新空间，两人都想去的点两边各复制一份；
2. 行程与 `scope=both` 记忆双方各留一份；`scope=me/partner` 记忆跟人走；
3. 充值币归付钱的人，赠送币平分向下取整；
4. 双方 member 写 `left_at`，各自新建单人空间。

#### 2.1.3.6 存档对话与记忆落地

覆盖 F5-R1~R11、F5-A1~A5。

- **触发**：行程排好时客户端本机排「结束第二天 10:00」定时通知（不经厂商通道）；服务端提醒引擎同日生成存档提醒（去重键 `archive:{trip}`），之后最多再提醒 1 次。
- **第一步确认去过**（F5-R2）：列出行程全部点位 → 两人各自勾选 → 确认后去了的点写 `spot.visited_at`（**全系统唯一写入方**），没去的保持空；仪表盘/我的去过数实时变化（F5-A1）。
- **4 问由规则生成不调模型**（F5-R4），固定顺序：①日落/傍晚点→照片满意吗；②步数最多那天→累不累；③匹配度最低/改过待确认的点→位置对吗；④还有要我记住的吗。答「没拍成」追问原因（人太多/天黑太快/没找到机位）；答「偏了/没找到」引导拖图钉（F5-R5/R7）。
- **点选换算规则**（shared/rules）：如「有点累」→ `step_cap = 当天估算步数 × 0.75` 取整到千；系数为初值内测中调。
- **打字回答**送模型整理（2.1.3.2 契约），evidence 校验不过丢弃不报错。
- **记忆覆盖**（F5-R11、§6.5）：同一 scope 同一 kind 新写入时旧条填 `superseded_by`（`other` 类不覆盖）；删除写 `deleted_at`；排程与「小岛会参考」只取两字段皆空的条目。
- **两人答案不一致**（F5-R8）：两条都保留、各标来源（scope 分别为 me），排程时都当约束（如两个 step_cap 取更严的一个）。

#### 2.1.3.7 提醒引擎与推送

覆盖 F3-R12~R17、F3-A2。

- **调度**：服务端每日 07:00 对每个空间跑 shared 四类触发函数，产出提醒（类型/事实字段/按钮去处/过期时间/去重键）；用户关掉的按去重键存 `dismissed_by`，同键不再出现。
- **四类去重键**：天气 `weather:{点}:{日期}`；对方新存 `partner:{点}`（对方 24h 内新存且与我存的点步行 15 分钟内，24h 内合并）；存档 `archive:{行程}`；出发前核对 `check:{行程}`（待确认点 + 来源笔记发布/存入超 12 个月的点，两类合成一条）。
- **排序**：有时效在前（天气、存档）→ 对方新存 → 出发前核对（F3-R13）。
- **行程联动**（F3-R14）：排好行程后天气条文案与按钮更新；对方新存点已排进时正文改「已经排在 D1 13:40」。
- **推送约束**（F3-R15）：每人每日 ≤1 条、同键 7 天不重推、只推天气/存档/对方新存（合并）、点开直达对应页面；存档走本机通知不受厂商通道限制。标题 ≤30 字符、正文 ≤40 字符。
- **天气核对**（F3-R17）：按天气排的行程，命中日期前一晚 20:00 再查一次预报，没下就提醒改期。
- **天气规则**在 shared/config（雪/雪后/雾凇/晴/雾命中条件表，坐标四舍五入两位小数合并请求；雾凇规则为初版，内测对照吉林雾凇校准）；天气接口失败跳过当日计算次日重试，不报错（F3 异常 3）。
## 2.2 接口设计

### 2.2.1 总体设计

- **协议**：HTTPS + JSON，REST 风格；客户端唯一调用方，不对外公开。
- **鉴权**：登录后签发会话 token（Bearer）；所有业务接口要求 token 且只能访问所属空间的数据（member 校验）。
- **幂等**：所有扣币类请求（排程、改程、充值）必须带客户端生成的 `idem_key`（UUID），服务端按 2.1.3.4 两层幂等处理。
- **错误模型**：统一 `{code, message}`；业务错误码枚举放 `shared`（客户端文案映射共用）：

| 错误码 | 场景 | 客户端表现 |
|---|---|---|
| `LIMIT_REACHED` | 识别超每空间每日上限（F1-R10） | 「今日已达上限，明天再来」 |
| `PARTIAL` | 笔记读不全（F1-R11） | 降级提示卡「截图补一下」，结果仍可用 |
| `LLM_TIMEOUT` | 模型 8s 超时且重试失败（§4.1-4） | 「小岛这会儿没反应，稍后再试」，不扣币 |
| `INSUFFICIENT_COINS` | 余额不够（F4-R5） | 按钮变「余额不够，去充值」 |
| `SOLVE_FAILED` | 排程/改程失败（F4-R19） | 失败原因，余额不变 |
| `INVITE_EXPIRED` / `INVITE_CONFLICT` | 邀请过期 / 对方已有空间（F6 异常） | 对应提示 |
| `NOT_FOUND` / `FORBIDDEN` | 资源不存在 / 越权 | 通用提示 |

- **接口分类与稳定性**：全部为 MVP 稳定接口；`/v1` 前缀预留版本演进（MVP 内仅 v1）。
- **变更策略**：请求/响应结构体由 `shared` 数据类序列化（kotlinx.serialization），两端共用同一份定义，避免手工对字段。

### 2.2.2 接口清单

**（1）认证与空间**（F6-R4~R6，§4.3-9）

| 接口 | 说明 |
|---|---|
| `POST /v1/auth/phone-token` | 一键登录；失败客户端降级调 `POST /v1/auth/sms-code` + `POST /v1/auth/sms-verify`；手机号仅存哈希 |
| `POST /v1/spaces` | 新建空间：出发地 adcode；事务内送首次赠送币（F7-R2）；返回空间与余额 |
| `GET /v1/spaces/current` | 当前空间：成员昵称、出发地、余额、单人/双人状态 |
| `PATCH /v1/spaces/current` | 修改出发地（双人共用） |
| `POST /v1/spaces/current/invites` | 生成邀请（返回邀请链接，有效期由服务端配置） |
| `POST /v1/invites/{code}/accept` | 接受邀请；校验有效期与「一人一空间」；成功即合并地图（2.1.3.5） |
| `POST /v1/spaces/current/unbind` | 解绑：单事务分账（2.1.3.5 第 4 步） |

**（2）识别**（F1，核心接口详述）

```
POST /v1/recognitions
  请求: { kind: "link" | "screenshot",
          short_url?: string,            // kind=link 时必填
          images?: [bytes],              // kind=screenshot 时必填, ≤9 张, 客户端已压至长边 2000px
          partial_of?: recognition_id }  // 降级补截图时关联原任务
  响应: 202 { recognition_id, status: "pending" }
  异常: LIMIT_REACHED（当日上限, 次日恢复）
```
- 前置条件：已登录且属于空间；kind=link 时 short_url 通过 shared 短链正则。
- 后置条件：创建异步任务；`usage_log` 记录读页面/模型/POI 三段耗时与次数。
- 客户端以 2 秒间隔轮询：

```
GET /v1/recognitions/{id}
  响应: { status: "pending" | "done" | "failed",
          partial?: true,                  // 读不全, 提示截图补一下, 作者/发布时间为空
          title, author, published_on,     // 认出来才返回
          places: [ { name, city, kind, dish, how, best_time,
                      status: "confirmed" | "pending",
                      candidates?: [≤3 个候选坐标],
                      tag: "new" | "mine" | "partner" | "both" } ],   // 状态标签 F1-R17/R18
          cities: [ "哈尔滨", "青岛" ] }   // 跨城分段 F1-R13
  异常: LLM_TIMEOUT
```
- 保存勾选结果（含留言成记忆 F1-R16）：

```
POST /v1/recognitions/{id}/save
  请求: { selected: [ { place_index, candidate_index?, } ],
          wish?: string }                  // 留言, 落一条记忆 source_type=link_note
  响应: { spots: [spot_id], memory_id? }
  后置: 去重合并(POI ID 相同或 50 米内名称相似→只加 spot_want 不建新点);
        变更日志推送对方; wish 非空时写记忆
```

**（3）点位与地图**（F2）

| 接口 | 说明 |
|---|---|
| `GET /v1/spaces/current/cities?filter=` | 城市气泡聚合：每城未去点数、心形标记（有都想去=粉/全去过=灰）；filter ∈ 全部/都想去/当季/没去过（F2-R1~R3） |
| `GET /v1/spaces/current/spots?city=&filter=` | 城市点位列表（含归属、状态、机位坐标、去过标记），供 Room 初始化与刷新 |
| `GET /v1/spots/{id}` | 点位详情：拍法摘要/特色菜、最佳时段、来源笔记（作者/发布月份/超 12 个月标记）、双坐标（F2-R9） |
| `PATCH /v1/spots/{id}/pin` | 拖图钉：只改机位坐标 `lng/lat`，POI 坐标保留（F2-R11）；写变更日志 |
| `POST /v1/spots/{id}/confirm` | 待确认选候选：`{ candidate_index }`；status→confirmed（F1-R19） |
| `GET /v1/spots/search?city=&q=` | 手动补点搜索：服务端代理高德 POI（F1-R20） |
| `POST /v1/spots` | 手动补点保存：`{ name, city, kind, poi_id, lng, lat }` |

**（4）排程与行程**（F4，核心接口详述）

```
POST /v1/trips
  请求: { city_adcode, start_date, days: 1|2|3, pace: "轻松"|"正常"|"暴走",
          spot_ids: [参与点], idem_key }
  前置: 余额检查; 参与点属于该城且未去过
  响应: 200 { trip_id, version, stops: [ {day, seq, spot_id, arrive, leave, mode, steps_est} ],
              coverage: { both: "2/2", me: "4/4", partner: "2/3" },
              skipped: [ { spot_id, reason, swap_spot_id? } ], arrive_at }
  异常: INSUFFICIENT_COINS（不发起求解）/ SOLVE_FAILED（不扣币不存行程）
  后置: 事务=扣币+行程版本+变更日志+usage_log（2.1.3.4）; 客户端排本机存档通知
```
- 改行程（F4-R16）：`POST /v1/trips/{id}/modify`，`{ text: "换掉太平角", idem_key }`；服务端模型转 ops→校验→旧解重跑（限时 1s）→同扣币事务；`remember` 非空时响应带 `remember_prompt`，客户端确认后 `POST /v1/memories`。
- 换法确认（F4-R15）：`POST /v1/trips/{id}/swap`，`{ skip_spot_id, accept: bool }`；接受则重排该点，不另扣币（属同一次排程的换法交互）。
- 查询：`GET /v1/trips/{id}`（行程详情，含按天停靠与没排进原因）；`GET /v1/spaces/current/trips`（多份行程列表，F4-R18）；`PATCH /v1/trips/{id}/arrive`（行程页改第 1 天到达时间，F4-R6）。

**（5）问小岛**（F3-R1~R6）

```
POST /v1/ask
  请求: { text }
  前置: 链接正则命中时客户端直接进存链接页, 不调本接口（F3-R3）
  响应: { intent, reply, action: { type: "map"|"plan"|"trip"|"archive"|"memory"|null,
                                   city?, trip_id? } }
  逻辑: 模型判意图→程序校验(city 不在空间列表置空; modify_trip 一律带去行程页)
        →shared 模板拼回答(数字/日期/地名出自数据库)
  异常: LLM_TIMEOUT（不扣币; 问答免费 F3-R5）
```

**（6）存档与记忆**（F5）

| 接口 | 说明 |
|---|---|
| `GET /v1/trips/{id}/archive` | 存档对话数据：行程点位清单 + 规则生成的 4 问（问题与选项由服务端 shared 规则算好下发） |
| `POST /v1/trips/{id}/archive/confirm` | 确认去了哪些：`{ spot_ids }`；事务内写 `spot.visited_at`（唯一写入方）+ 变更日志；返回仪表盘新数字 |
| `POST /v1/trips/{id}/archive/answers` | 逐问提交：点选项或打字原文；点选按规则换算、打字送模型整理（evidence 校验不过丢弃不报错）；每条返回「记下了什么」文案；答完触发送币（F5-R9） |
| `GET /v1/spaces/current/memories` | 「小岛记得的」：只取 `deleted_at` 与 `superseded_by` 皆空的条目，新条目标「新」（F5-R11） |
| `DELETE /v1/memories/{id}` | 删除：写 `deleted_at`，下次排程不再出现（F5-A4） |

**（7）提醒与推送**（F3-R12~R17）

| 接口 | 说明 |
|---|---|
| `GET /v1/spaces/current/reminders` | 提醒列表：类型/事实字段/按钮去处/时间贴纸，按 F3-R13 排序；每条含去重键（可追溯 F3-A2） |
| `POST /v1/reminders/{id}/dismiss` | 关闭提醒：记 `dismissed_by`，同去重键不再出现 |
| `POST /v1/devices` | 注册推送 token（厂商通道）；推送点开直达路由由通知 payload 携带 |

**（8）旅行币与支付**（F7）

| 接口 | 说明 |
|---|---|
| `GET /v1/spaces/current/coins` | 余额 + 「怎么扣」四行 + 逐笔记录（日期/事由/到账或扣币/操作人）；价格全部「待定」（F7-R3、F7-A4） |
| `POST /v1/coin-orders` | 创建充值订单：`{ channel: "wechat"|"alipay", tier }`；返回拉起支付参数；档位 M5 定价前不下发大额档（F7-R8） |
| `GET /v1/coin-orders/{id}` | 客户端轮询订单状态（回调丢失时以服务端对账为准，F7 异常 1） |
| 服务端回调 | 微信/支付宝异步通知：验签→核对金额→按订单号幂等入账；客户端回调只刷新界面（F7-R10） |

**（9）同步与导出**（F4-R17、F6-R8）

```
GET /v1/spaces/current/sync?cursor={n}
  响应: { cursor: n', changes: [ { entity: "spot"|"trip"|"memory"|"coin"|"reminder",
                                   op: "upsert"|"delete", data } ] }
  逻辑: 变更日志表按空间过滤, 返回 cursor 之后全部变更; 客户端写 Room 并推进 cursor
```
- `GET /v1/spaces/current/export.csv`：CSV 流，UTF-8 带 BOM；字段：地名/坐标/城市/谁想去/去过没有/原文链接；带 AI 生成标识（F6-R8、§4.3-5）。

## 2.3 数据模型

### 2.3.1 设计目标

1. 支撑「两人共用一个空间」的全部业务：收藏归属、行程版本、记忆覆盖、扣币事务、增量同步。
2. 与 spec.md §6 数据约束逐条对齐：双坐标分离、去过唯一来源、记忆覆盖不删除、幂等键唯一、坐标 GCJ-02、时间存 UTC 显示 Asia/Shanghai。
3. 与存量数据兼容：全新库无迁移负担；但行程按版本存储（`trip.version`），改程只增不改，为后续「行程对比」留扩展。
4. 性能目标：城市聚合（气泡数字）与 200 点列表靠空间 ID + 城市 adcode 索引直查；变更日志按 `(space_id, cursor)` 索引支撑增量同步。

### 2.3.2 模型实现

表结构采用技术文档 §9 定稿模型（含 PRD v2.1/v2.2 澄清后的新字段：`spot.dish` 推荐特色菜、`source.wish` 存链接留言、`memory.source_type=link_note` 留言记忆来源）：

```
user        (id, phone_hash, nickname, avatar, home_adcode, created_at, deleted_at)
space       (id, created_at)
member      (space_id, user_id, display_name, joined_at, left_at)      -- 一人一空间: left_at IS NULL 唯一
invite      (code, space_id, inviter_id, expires_at, accepted_by, accepted_at)

source      (id, space_id, kind[link|screenshot], short_url, title, wish,   -- wish=存链接留言, 落记忆(F1-R16)
             author, published_on, created_by, created_at)                 -- 不存正文、不存图
spot        (id, space_id, city_adcode, name, kind[机位|街区|景区|美食|玩], dish, how,  -- dish=推荐特色菜≤40字
             best_time jsonb,                                              -- {months[], daypart, weather}
             amap_poi_id, poi_lng, poi_lat,                                -- 高德落点坐标(保留)
             lng, lat,                                                     -- 机位坐标, 拖图钉只改这两个字段
             match_score, status[confirmed|pending], candidates jsonb,     -- 待确认带≤3候选
             visited_at, source_id, created_at)                            -- visited_at 只由存档确认写
spot_want   (spot_id, user_id, created_at)                                 -- 谁想去; 两行都在=都想去

trip        (id, space_id, city_adcode, start_date, days, pace, arrive_at,
             status[planned|done|archived], version, created_by, created_at)
trip_stop   (trip_id, version, day, seq, spot_id, arrive, leave, mode, steps_est)
trip_skip   (trip_id, version, spot_id, reason, swap_spot_id)              -- reason∈六种原因码

memory      (id, space_id, scope[both|user_id], kind, value, text,
             source_type[archive|stats|trip_edit|link_note], source_ref, recorded_at,
             superseded_by, deleted_at)                                    -- 覆盖不删除; link_note=存链接留言
archive_answer (trip_id, user_id, q_key, answer, created_at)              -- 两人分别回答, 冲突两条都留

coin_ledger (id, space_id, user_id, kind[paid|gift], delta, reason, ref_id,
             order_id, balance_after, idem_key unique, created_at)         -- 逐笔 balance_after 支撑按笔退款
coin_order  (id, space_id, user_id, channel, amount_fen, coins, status,
             provider_txn_id, created_at, paid_at)

reminder    (id, space_id, type, dedupe_key, facts jsonb, target,
             created_at, expires_at, dismissed_by, dismissed_at, pushed_at)
usage_log   (id, space_id, action, llm_in, llm_out, ocr_pages,
             amap_search, amap_distance, weather, ms, created_at)         -- 成本测算(§4.4-3)
setting     (user_id, clipboard_on, push_on)
change_log  (id, space_id, cursor, entity, entity_id, op, payload jsonb, created_at)  -- 增量同步(2.1.3.5)
```

领域对象关系与关键机制：

```plantuml
@startuml
class Space
class User
class Member
class Invite
class Source
class Spot
class SpotWant
class Trip
class TripStop
class TripSkip
class Memory
class ArchiveAnswer
class CoinLedger
class CoinOrder
class Reminder
class ChangeLog

Space "1" -- "2" Member
User "1" -- "0..1" Member
Space "1" -- "*" Invite
Space "1" -- "*" Source
Space "1" -- "*" Spot
Spot "*" -- "1" Source
Spot "1" -- "1..2" SpotWant : 谁想去
Space "1" -- "*" Trip
Trip "1" -- "*" TripStop : 按版本
Trip "1" -- "*" TripSkip : 原因码
Trip "1" -- "*" ArchiveAnswer : 两人各答
Space "1" -- "*" Memory
Memory "*" --> "1" Source : source_ref(link_note)
Space "1" -- "*" CoinLedger
CoinLedger "*" --> "0..1" CoinOrder
Space "1" -- "*" Reminder
Space "1" -- "*" ChangeLog : cursor 递增
@enduml
```

关键机制（对齐 spec.md §6 数据约束）：

| 机制 | 实现方式 | 需求 |
|---|---|---|
| 点位去重 | 同空间 `amap_poi_id` 相同，或相距 50 米内且名称相似 → 只加一行 `spot_want`，不建新点 | §6.1-10、F1-R18 |
| 双坐标 | `poi_lng/poi_lat` 永不改；拖图钉只写 `lng/lat`；导航传机位坐标 | §6.1-5、F2-R10/R11 |
| 去过唯一来源 | `visited_at` 仅 `POST /archive/confirm` 一个写入方；无手动入口 | F2-R7、F5-R3 |
| 记忆覆盖 | 同 scope 同 kind 新条写入时旧条填 `superseded_by`（不删）；`other` 类不覆盖；展示与排程过滤两字段皆空 | §6.5-4、F5-R11 |
| 记忆来源四类 | `source_type ∈ archive/stats/trip_edit/link_note`，`source_ref` 指向存档回答/行程/改程/留言来源 | §6.5-3、F5-A3 |
| 幂等 | `coin_ledger.idem_key` 唯一约束；排程结果按幂等键先查后算 | F7-R6、F7-A2 |
| 两种币扣序 | `kind=gift` 先扣，不足按 `created_at` 先后扣 `paid`；逐笔 `balance_after` | F7-R7、F7-A3 |
| 行程版本 | 每次排程/改程写新 `version` 的 `trip_stop/trip_skip`，旧版本保留 | §6.4-4 |
| 增量同步 | 所有写操作同事务写 `change_log`（空间内单调 cursor），客户端按 cursor 拉取 | F4-R17 |
| 解绑分账 | 按 `spot_want` 拆点、记忆按 scope 走、充值币按 `user_id` 归属、赠送币平分 | F6-R6、F6-A2 |
| 隐私 | `phone_hash` 仅哈希；正文/原图/截图不落库；`usage_log` 不记用户输入内容 | §4.3-4/9、§4.4-3 |

## 2.4 M1 里程碑实现顺序

依据 spec.md §7.3（M1 内部顺序）与 §7.2（依赖关系），每步以对应验收为出口条件：

| 步骤 | 内容 | 产出 | 验收出口 |
|---|---|---|---|
| 1 | **登录 + 双人空间 + 出发地**（F6 骨架） | 号码认证接入（降级短信）、`user/space/member/invite` 表、空间服务接口、客户端登录与建空间流 | 新建空间送币入账；邀请接受后地图合并 |
| 2 | **shared 骨架接入 + 存链接页** | 数据类、短链正则、`extract.schema.json`、校验规则、日落公式；存链接页（粘贴控件/照片选择器/分享接收） | F0-R3 日落公式对照气象局时刻偏差分钟级 |
| 3 | **识别管线**（F1 核心） | 读笔记页面（20 条样本实测签名/cookie）、模型抽取、证据校验、POI 落点、匹配度阈值、去重、频控、轮询接口 | 识别测试集：召回+200 米准确 ≥80%、错坐标不标待确认 =0（F1-A2）；P90 ≤10s（F1-A1） |
| 4 | **剪贴板识别 + 出发页头部** | ON_START 读取、哈希去重、提示条、首次说明、设置开关 | F1-R2~R5、F1-A4 关闭后不再读 |
| 5 | **地图三层 + 跳高德 + Room 缓存**（F2） | 气泡层/图钉层/点位详情、五态图钉、拖图钉、导航深链、审图号、Room 镜像与增量同步 | 200 点已缓存 ≤1s（F2-A1）；导航传机位坐标 |
| 6 | **仪表盘 + 出发页骨架**（F3.2） | 仪表盘两行实时计算、出行卡轮播（假期卡前 14 天）、提醒列表骨架 | F3-R7~R11；存新点回出发页数字立即更新 |

M1 之后的推进按 spec.md §7.1 里程碑：M2 排程（solver + 扣币事务账本，不含支付）→ M3 小岛（问小岛/存档/提醒/推送）→ M4 币和上架（支付充值/退款/合规材料）→ M5 测试和定价（主持式测试/成本实测/币价定稿）；每个里程碑以对应测试集与 Fx-A 验收作为出口条件。

---

## 附：设计决策与需求追溯索引

| 设计决策 | 理由 | 对应需求 |
|---|---|---|
| 识别走异步任务 + 轮询，不做同步长请求 | P90 ≤10s 但单次最坏可超 HTTP 舒适超时；轮询天然支持降级补截图与断线恢复 | F1-A1、F1-R11 |
| 排程在服务端 JVM 跑、solver 纯函数无 IO | 限时 2s 可控；eval 可直调跑 100 组测试集；大模型不参与决策 | F4-R13、§4.1-3 |
| 先算后扣 + 两层幂等 | 失败不扣、重试不重扣是硬验收；唯一约束是并发下的最后防线 | F7-A1、F7-A2 |
| 变更日志 + cursor 同步 | 「对方打开 App 就能看到」无站内消息的最简实现；离线缓存与增量刷新共用一套 | F4-R17、§4.2-3 |
| schema/规则/模板/配置全部进 shared | 规则只写一份；文案禁用词可被 eval 静态扫描；阈值内测中改不动代码 | §4.4-1/2/4 |
| 记忆覆盖不物理删除 | 每条记忆可追溯来源；解绑分账时历史可查 | §6.5、F5-A3 |