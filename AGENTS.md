# 拾光岛协作说明

项目在仓库根目录构建。先读 [README](README.md) 和[运行指南](docs/engineering/running.md)。产品与验收边界见 [PRD](docs/product/prd.md)、[规格](docs/specs/spec.md)、[设计](docs/specs/design.md)和[任务记录](docs/specs/tasks.md)。

- `app` 依赖 `shared`。排程留在服务端。`server` 和 `eval` 依赖 `solver`、`shared`。`solver` 依赖 `shared`，保持纯计算。
- 公共契约变更需协调调用方。同步检查客户端、两种服务入口和相关测试。变更数据库时同步检查 SQL、Exposed 表映射和种子数据。
- 按对应验收条件验证，区分已实现、已验证和仍在规划的功能。避免把演示模式能力写成正式上线能力。
- 密钥、签名、第三方笔记正文与配图、请求日志、数据库和个人开发环境仅在本地保存。日志避免记录用户输入正文和存档回答。
- 采用简体中文维护文档，重要决策与路径变更更新[文档索引](docs/README.md)。新增文档优先使用小写英文与下划线。历史材料在 [docs/history](docs/history/README.md)，保留成文时的上下文。
- 主干为 `main`，并行开发使用独立分支和工作树。提交信息沿用 `<type>: <描述>`。提交前运行受影响模块的测试，跨模块改动执行 README 的回归命令。
