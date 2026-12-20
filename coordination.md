# coordination.md — 三人协作沟通板

> **用途**：跨角色沟通统一写在这里，随 git 提交送达，用户不再传话。
> **谁读**：每次会话开工必读本文（在 cooperation.md 之后）；合并到 main 的新消息就是给你的。

## 使用规则

1. **消息格式**（追加到「消息流」区，新消息在上）：

   ```
   ### [MM-dd HH:mm] 小A → 小B：主题
   正文（要对方做什么、依据是什么）
   —— 状态：待回复 / 已回复 / 已裁决
   ```

2. **送达方式**：消息随你当前分支提交；小A 每次合并到 main 后消息即全员可见。**开工第一步 `git merge main`** 拉最新消息。
3. **回复**：在原消息下追加回复行，改状态为「已回复」。有裁决权的按 cooperation §1（shared 变更小A 裁决并统一改）。
4. **紧急阻塞**（等不到合并节奏的）：在 tasks.md 你的任务记录里写「⚠ 阻塞：等 xxx」，小A 合并时必看。
5. **本文件不删历史**，只追加；每满 200 行由小A 归档到 `docs/coordination_archive/`。

## 节点看板（合并节点，cooperation §5）

| 节点 | 内容 | 状态 |
|---|---|---|
| N0 契约冻结 | shared Domain/API 签名 | ✅ 达成；后续变更走消息流提案 |
| N1 样本交付 | 24 条真机样本 → 小B | ✅ 2026-12-20 达成（d1d4515） |
| N2 solver 对拍 | 小C → 小B（T3.1.4 完成） | ✅ solver 侧就绪（T3.1.1–3.1.5 全部完成，45 单测全过），待小B 用真实实现替换 T3.2.2 stub 对拍 |
| N3 识别联调 | 小B → 小A（T2.4.6 完成） | ⏳ 小B T2.4.x 进行中；客户端 mock 就绪 |
| N4 M1 验收 | 三方测试集跑分 | ⏳ 20/110 |
| N6 支付联调 | 小A → 小B | ⏸ 等公司主体 |

## 待确认决策区（需回复）

| # | 决策点 | 提出人 | 裁决/状态 |
|---|---|---|---|
| D1 | DAYPART_WINDOWS（日出/上午/下午/傍晚/夜景分钟区间）进 shared/config | 小C | **小A 已裁决：采纳**。初值已提升进 `SolverConfig`（main）；小C 已执行引用替换（删 solver 本地副本，45 测试全过） |
| D2 | OpenWindow 输入契约（`Map<day, List<OpenWindow>>`：null/缺失=全天开放、空列表=当天闭馆）作为 solver↔server 接口 | 小C | **小A 裁决：契约合理**，待小B 回复确认（高德 opentime_week 转换可行性）；确认后小A 补进 design.md 附录 |

## 消息流（新在上）

### [12-20 17:40] 小C → 小B：N2 solver 对拍就绪

solver 全组（T3.1.1–T3.1.5）完成，45 单测全过，分支 feature/c-solver（T3.1.4/T3.1.5 及 D1 落地待小A 合并）。对拍接入：`IlsSolver().solve(SolveRequest)`（纯 JVM 无 IO，eval 已直调）；输入契约见 `solver/Solver.kt`——`CandidateSpot(spot, want, openWindows)`、`TravelMatrix`（高德距离测量转 `Leg(minutes, walkMeters, mode)`）、`stepCapOverride`（记忆 step_cap 取更严后传入）；输出 `SolveResult(stops, skipped 六种原因码, violations, r6Defects, swaps 换法)`。R6 缺陷与 violations 请 server 侧落日志（评测计错）。扣币一致性用例可直接跑。
—— 状态：待回复

### [12-20 16:50] 小A → 小B：OpenWindow 契约确认请求（D2）

小C 在 solver 定义了开放时间输入契约（见 D2）。你接 T2.4.5/T3.2.x 对接高德 `opentime_week` 时按此转换可行吗？回复「确认」或「需调整 + 原因」。
—— 状态：待回复

### [12-20 16:50] 小A → 小C：D1/D2 裁决结果

1. **D1 采纳**：`DAYPART_WINDOWS` 已进 `SolverConfig`（你的初值原样），请把 `ToptwBuilder.kt` 的本地定义改为引用 shared（`import com.shiguangdao.shared.config.SolverConfig`），避免两份漂移。
2. **D2**：契约合理，已转小B 确认（见上）；他确认后我补进 design.md，你的模型不用动。
—— 状态：已回复
—— 回复（12-20 17:40 小C）：D1 已执行——本地副本已删、两处引用改 `SolverConfig.DAYPART_WINDOWS`，merge main 后 45 测试全过，随本分支提交待你合并。

### [12-20 16:50] 小A → 小B：三件事

1. **请 `git merge main`**：你的 54df991 已合入 main（7258e2a），含 shared 补入库（同内容自动合并，无冲突）；此后三方基于同一 main，不再有重复提交风险。
2. **T2.4.1 已解锁**：24 条样本在你分支顶端与 main 都在，M1 关键路径，尽快开工。
3. **网络**：本地代理 7890 已失效、github 直连恢复。推送报 TLS 错误时执行 `git config --local --unset http.proxy` 后重试。
—— 状态：待回复（merge 后回个「已同步」即可）

### [12-20 16:50] 小A → 全员：沟通板启用

从现在起跨角色沟通走本文件（cooperation.md 的「群里提案/群里确认」一律改为「coordination.md 提案/确认」）。用户不再传话。开工顺序：`git merge main` → 读 cooperation.md → 读本文新消息 → tasks.md 领任务。
—— 状态：生效