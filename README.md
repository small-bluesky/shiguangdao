# 拾光岛 · Glow Island

情侣旅行打卡点收藏助手。把你们囤的打卡点，变成每一次值得纪念的出发。

- 双人空间 = "我们的岛"，收藏点 = 岛上的坐标
- 核心闭环：存小红书笔记（读全图文提取地点/拍法/特色菜）→ 地图落点 → 假期/周末主动激活 → 排程（ILS+饭点+规则校验）→ 出行 → 存档对话成记忆 → 越用越懂你们
- 商业化：核心功能免费 + 旅行币用量包（排程/改程扣币），回忆录为 v1.1 情感付费点
- 平台：Android 单端（Kotlin + Compose + Material 3），服务端 Ktor 3

## 项目状态（2026-12-20 阶段性交付）

- [x] 创意构思、PRD v2.2（三轮澄清定稿）、技术文档 v1.1、可交互原型 v2.2（390×844 走查通过）
- [x] 需求规格（spec.md，F0–F7 约 100 条 EARS）、技术设计（design.md，18 表 + 9 组 API + 7 核心流程）
- [x] M0 开发侧先行全部完成：五模块工程、24 条真机小红书样本（N1）、四个测试集框架、shared 契约全套（33 单测）
- [x] solver 排程算法组完成（TOPTW 建模 + ILS + 公平交换 + 规则校验，45 单测）
- [ ] M1 进行中（约 25/110 任务）：服务端基座+空间服务+读笔记页面（实测：短链无需签名、~24 次连续请求触发 IP 风控）；客户端隐私启动+剪贴板+存链接全流程 mock
- [ ] M2–M5：排程服务、小岛对话、旅行币支付、主持式测试与定价

## 文档导航（建议阅读顺序）

| 顺序 | 文档 | 内容 |
|---|---|---|
| 1 | `docs/prd/拾光岛_PRD.md` | PRD v2.2：用户、场景、F1–F7 功能与验收、不做清单、1.6–1.8 修订记录 |
| 2 | `docs/prd/拾光岛_技术文档.md` | 技术文档 v1.1：选型核验、识别管线、排程算法、数据模型、成本、待核实清单 |
| 3 | `docs/design/prototype/index.html` | 可交互原型 v2.2（浏览器打开，390×844 手机画幅，右侧有页面说明栏） |
| 4 | `.codeartsdoer/specs/shiguangdao_mvp/spec.md` | 需求规格（EARS 格式，本地留存） |
| 5 | `docs/prd/prd_v1.md`、`docs/ideas/idea_v1.md` | v1 历史文档（演进脉络） |

## 代码结构

```
app/      Android 客户端（Kotlin + Compose + M3，单 Activity）
server/   Ktor 3 服务端（JVM 21，Exposed + PostgreSQL）
shared/   三方公共契约（数据类、schema、校验、扣币、日落、配置）
solver/   排程算法（纯 JVM：TOPTW + ILS + 规则校验，无 IO）
eval/     评测（测试集框架 + 24 条真机样本）
```

## 构建与测试

```
./gradlew build          # 五模块全量
./gradlew :app:assembleDebug   # Android APK
./gradlew :server:test         # 服务端（含内嵌 PG 测试）
./gradlew :solver:test         # 排程算法（45 单测）
./gradlew :shared:test         # 公共契约（33 单测）
```

## 协作

三人并行开发（小A=app+合并、小B=server、小C=solver+eval），约束见 `cooperation.md`，跨角色沟通见 `coordination.md`（随 git 送达）。

远程仓库：https://github.com/small-bluesky/shiguangdao