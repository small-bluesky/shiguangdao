> 本文保留早期协作记录。原有路径和分工仅供追溯，当前规则见[协作说明](../../../AGENTS.md)。

# cooperation.md — 三人并行协作约束（人与 AI 共读）

> 本文件是并行开发的最高约束，与 `AGENT.md` 同级。每位协作者（含其 AI 助手）开工前必须完整读一遍。
> 任务唯一事实源：`.codeartsdoer/specs/shiguangdao_mvp/tasks.md`（下称 tasks.md）。本文件不复制任务状态，只定规则。

## 0. 你的角色（使用时替换为本段）

| 角色 | 负责模块 | 禁止触碰 |
|---|---|---|
| 小A | `app/`（客户端全部）+ 外部事项（真机采样、公司注册、律师、高德许可、测试集标注） | `server/`、`solver/` 的源码 |
| 小B | `server/`（服务端全部） | `app/`、`solver/` 的源码 |
| 小C | `solver/` + `eval/`；solver 完成后接 `app/` 行程页（仅 `plan/trip` 路由包） | `server/` 源码；`app/` 中小A 的路由包（`go/save/me`） |

**一个模块只有一个人写。** 需要别人模块的改动时：提需求到 coordination.md，不自己动手。

## 1. 硬规则（违反即回滚）

1. **`shared/` 冻结**：`Domain.kt`、`extract.schema.json`、`shared/rules/`、`shared/config/` 是三方公共契约。任何人不得直接修改；确需变更：`coordination.md` 提案 → 三方确认 → 由小A 统一改 → 通知各方拉取后再继续。
2. **依赖单向**：`app → shared`、`server → shared + solver`、`eval → 全部`。禁止反向依赖，禁止 app 直连 solver。
3. **接口只认 tasks.md 和 design.md**：路由签名、请求/响应结构、错误码以 `.codeartsdoer/specs/shiguangdao_mvp/design.md` §2.2 为准。不猜接口、不造接口；发现文档没写的，停下来问，不自行补。
4. **mock 先行**：客户端和评测在服务端就绪前用 mock 数据开发；mock 的结构必须与 design.md 的接口定义一致，联调时只换实现不换结构。
5. **验收出口即完成标准**：每个任务在 tasks.md 里写明"验收出口"。做完先自跑验收出口对应的测试，不通过不算完成，不勾选。
6. **状态如实标注**：代码和文档中的实现状态只用五档（已实现且已验证 / 已实现但未验证 / 已研究但未实现 / 经核查尚未实现 / 尚未核实），不夸大进度。

## 2. 必读上下文（AI 助手请注入以下文件）

按顺序读，冲突时优先级从高到低：

1. `AGENT.md`（项目背景与协作流程）
2. 本文件
3. `docs/prd/拾光岛_技术文档.md`（选型、接口行为、合规红线）
4. `.codeartsdoer/specs/shiguangdao_mvp/design.md`（API 契约、数据模型）
5. tasks.md（自己的任务组）

## 3. 工作流（单个任务的生命周期）

```
领任务（tasks.md 勾 in_progress）→ 读该任务的"依赖/需求/验收出口"三行
→ 实现（只动自己模块）→ 自测（跑下方命令）→ 提交（git 规范见 §4）
→ 勾选 tasks.md → 若触及合并节点（§5），通知对方
```

## 4. 提交与测试规范

- **分支与工作目录（2026-12-20 起用 git worktree，根治共享目录分支踩踏）**：
  | 角色 | 工作目录 | 分支 |
  |---|---|---|
  | 小A（兼合并） | `D:\DEMO2\demo`（主目录） | `main`：只做合并与推送，不在主目录开发；小A 的开发在 `D:\DEMO2\sgd-a`（`feature/a-app`） |
  | 小B | `D:\DEMO2\sgd-b` | `feature/b-server` |
  | 小C | `D:\DEMO2\demo\.worktrees\c-solver` | `feature/c-solver` |

  - 各角色**只在自己的 worktree 目录**工作与提交；需要别人模块的改动走 §1 提案流程
  - 构建环境共用主目录 `tools/`：JDK `D:/DEMO2/demo/tools/jdk-21.0.13.1+2`（设 `JAVA_HOME`）、Gradle `D:/DEMO2/demo/tools/gradle-8.10.2/bin/gradle`；Android SDK 路径见各 worktree 的 `local.properties`
  - 合并节奏：每完成一个任务组，小A 在主目录 `git merge feature/x --no-edit` 后推送 main；合并冲突由小A 找对应角色确认
- 提交信息：`<type>: <任务编号> <描述>`，如 `feat: T2.4.2 百炼抽取接入`。
- 提交前必跑（对应模块）：

| 模块 | 命令 |
|---|---|
| shared | `./gradlew :shared:test` |
| solver | `./gradlew :solver:test`（无测试时至少保证编译通过 + 自造用例） |
| server | `./gradlew :server:test` + 启动后 `GET /health` 返回 ok |
| app | `./gradlew :app:assembleDebug` 通过 |
| eval | `./gradlew :eval:test` |

- 测试不过不提交；提交了不过的，回滚重做。

## 5. 合并节点（唯一需要等别人的地方）

| 节点 | 交付 → 接收 | 触发条件 | 动作 |
|---|---|---|---|
| N0 契约冻结 | 小A → 全体 | 开工前 | Domain.kt + API 签名定稿，此后走 §1.1 变更流程 |
| N1 样本交付 | 小A → 小B | 第 1 周 | 20 条真机复制样本进 `eval/samples/`，小B 才能开 T2.4.1 |
| N2 solver 对拍 | 小C → 小B | T3.1.4 完成 | 小B 用真实实现替换 T3.2.2 里的 stub，跑扣币一致性用例 |
| N3 识别联调 | 小B → 小A | T2.4.6 完成 | 小A 把 mock 换真实 API，走通识别全流程 |
| N4/N5 里程碑验收 | 三方 | M1/M2 出口 | 按各自验收出口跑分，全绿才算过 |
| N6 支付联调 | 小A（主体）→ 小B | 公司主体就绪 | 小B 开 T5.1，此前不碰支付 |

**等待原则**：被卡住时先做本模块内不依赖该节点的其他任务，不停工等待。

## 6. 禁止事项

- 不擅自扩范围、不偏离 tasks.md 的需求行（AGENT.md 协作流程第 1 条）。
- 不引入新依赖库，除非 tasks.md 明确写了；要加先 coordination.md 提案。
- 不在日志里记用户输入正文和存档回答（技术文档 §11.2）。
- 不存小红书正文/原图/截图，坐标只认高德落点（技术文档 §1 技术原则）。
- 不改 `.codeartsdoer/specs/` 下文档的验收标准；发现标准有问题，coordination.md 提。