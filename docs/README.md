# 拾光岛文档

想了解产品，先看[三分钟演示](../demo/README.md)和 [PRD](product/prd.md)。准备开发，先读[运行指南](engineering/running.md)，再按模块查看规格与代码。

## 产品与设计

| 资料 | 用途 |
| --- | --- |
| [产品需求 v2.2](product/prd.md) | 用户场景、范围、功能、验证方法与待定项 |
| [HTML 交互原型 v2.2](design/prototype/index.html) | 下载后用浏览器打开，可在 390 × 844 视口查看离线示例 |
| [竞品调研](research/competitors.md) | 早期对打卡点、站位和导航的调研，结论对应原调研日期 |
| [品牌源文件](design/brand/) · [字体许可](design/fonts/ChillRoundGothic_License.txt) | 设计资料。客户端打包使用 [Android 资源](../app/src/main/res/) |

## 工程与验收

| 资料 | 用途 |
| --- | --- |
| [运行指南](engineering/running.md) | 环境、密钥、两个服务入口、回归测试与已知限制 |
| [技术方案 v1.1](engineering/technical.md) | 客户端、识别、排程、记忆、成本和里程碑 |
| [需求规格](specs/spec.md) | 按 F0–F7 查找需求编号和验收条件 |
| [技术设计](specs/design.md) | 模块边界、流程、规划接口与数据模型 |
| [任务记录](specs/tasks.md) | 对照任务编号、依赖、验收出口及历史完成记录 |

规格和方案描述立项时的目标。演示分支的区分方式见[两种启动方式](engineering/running.md)。要确认当前接口，请查 [MvpRoutes](../server/src/main/kotlin/com/shiguangdao/server/mvp/MvpRoutes.kt)、[SpaceRoutes](../server/src/main/kotlin/com/shiguangdao/server/space/SpaceRoutes.kt) 和 [SQL 建表脚本](../server/src/main/resources/db/schema.sql)。

## 历史与交付

[版本来源和路径变更](history/README.md) 记录了旧版方案、原开发工具的协作记录和交付包差异。视频、截图、字幕与提交文档统一收在[演示目录](../demo/README.md)。

[返回项目首页](../README.md)
