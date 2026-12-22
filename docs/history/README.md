# 版本来源和路径变更

## 此次整理的基线

GitHub 原主线停在 [e9b1b4d](https://github.com/small-bluesky/shiguangdao/commit/e9b1b4d1f18f05250c1f85b120f90d21ae18cbdd)。交付包 `shiguangdao_20261220.zip` 内的 Git bundle 包含后续 30 个提交，演示分支顶端为 [c2a1d55](https://github.com/small-bluesky/shiguangdao/commit/c2a1d558034d049e5fea591a63007125ef836b23)。该提交已合并地图与服务端分支，164 个受控文件与随包源码一致，文本比较时忽略了导出产生的回车差异。主线通过快进保留了这些提交。

原开发工作树 `feature/a-app`、`feature/b-server`、`feature/c-solver` 都已合入原主线。旧工具保存了两份不同的任务表。[合并后的任务记录](../specs/tasks.md) 保留主目录的算法记录，并补回服务端的 T2.2.2、T2.2.3 和 T2.4.1。任务勾选反映当时的记录，详见各项验收备注。

## 文件去向

| 原位置或内容 | 现在的位置 |
| --- | --- |
| 原 `demo/` 里的 Gradle 项目 | [仓库根目录](../../README.md)，五个模块相对位置保持不变 |
| 根目录与源码中重复的 PRD、技术文档、HTML | [PRD v2.2](../product/prd.md) · [技术方案 v1.1](../engineering/technical.md) · [交互原型](../design/prototype/index.html) |
| 隐藏的 `.codeartsdoer/specs/shiguangdao_mvp/` | [需求、设计与任务](../specs/) |
| 开发期 `docs/demo/screens/` 与 `tools/demo/README.md` | [界面截图](../../demo/screens/) · [录制命令](../../demo/recording.md) |
| 根目录的 8 张图、视频和 Word 文档，以及随包字幕和分镜 | [演示材料](../../demo/README.md) |
| 随包竞品研究 | [竞品调研](../research/competitors.md) |

## 保留的历史版本

- 第一版的[创意](v1/idea_v1.md)、[产品需求](v1/prd_v1.md)、[原型说明](v1/prototype_v1.md)、[实验原型](v1/index.html)及[智能体架构](v1/agent_architecture.md)。
- 交付包的[原始说明](delivery_20261220/packing_list.md)、[PRD v2.0](delivery_20261220/prd_v2_0.md)、[技术文档 v1.0](delivery_20261220/technical_v1_0.md)和[交付版原型](delivery_20261220/index.html)。两个 HTML 都标注 v2.2，页面实现有差异，现行设计参考[源码中的版本](../design/prototype/index.html)。
- 原开发工具的[项目约定](collaboration/AGENT.md)、[分工规则](collaboration/cooperation.md)与[协作沟通板](collaboration/coordination.md)。其中的旧目录、角色、待办和命令只用于追溯决策。后续开发请参考[现行协作说明](../../AGENTS.md)。

## 本地留存

原始 ZIP、Git 备份、签名、APK、第三方缓存、旧工具状态、SDK 和构建产物留在归档机器上。公开仓库提供可构建源码和[空配置模板](../../local.properties.example)。原始交付说明中的私有文件和旧路径仅适用于当时的压缩包。

[返回文档索引](../README.md)
