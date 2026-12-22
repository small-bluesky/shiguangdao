# 拾光岛 · Glow Island

拾光岛是一款给两个人用的 Android 旅行助手。把想去的地方存到同一张地图，问小岛假期去哪儿，再按两个人的偏好安排行程。旅途中能临时改计划，回来后还能告诉小岛“下次别走这么多路”。

[观看演示 · 3:10](demo/walkthrough.mp4) · [截图与字幕](demo/README.md) · [交互原型](docs/design/prototype/index.html) · [运行指南](docs/engineering/running.md) · [全部文档](docs/README.md)

<p>
  <img src="demo/screens/home.png" width="23%" alt="出发页和两人的旅行建议">
  <img src="demo/frames/02_map.png" width="23%" alt="共享收藏地图">
  <img src="demo/frames/04_plan.png" width="23%" alt="参考记忆生成的行程">
  <img src="demo/frames/08_memory.png" width="23%" alt="可查看和删除的记忆">
</p>

## 先看演示

当前版本是可运行的 MVP。演示服务预置“耿耿”和“余淮”两个身份、香港收藏和一段历史行程。无需第三方密钥即可检查登录、首页、收藏列表、行程和记忆接口。地图显示、在线识别、对话和路线计算需要相应服务配置。

只想体验界面时，下载项目后用浏览器打开 [HTML 原型](docs/design/prototype/index.html)。它自带示例数据，可以离线使用。真实客户端的操作过程见[演示目录](demo/README.md)。

## 本地运行

准备 JDK 21、Android SDK Platform 35 和 Build Tools 34.0.0。打开含有 `settings.gradle.kts` 的仓库根目录。首次使用可从 [local.properties.example](local.properties.example) 复制出 `local.properties`，填写 SDK 路径和所需密钥。已有配置请直接沿用。

在 PowerShell 的两个终端中分别执行以下命令。macOS 和 Linux 使用 `./gradlew`。

```powershell
# 终端一。在可信网络内启动演示服务，保持运行
.\gradlew.bat :server:runDemo
```

```powershell
# 终端二。检查服务，再安装到已连接的 Android 设备
Invoke-RestMethod http://127.0.0.1:8080/health
.\gradlew.bat :app:installDebug
```

模拟器默认访问 `10.0.2.2:8080`。演示登录可直接选择预设身份，每次启动会重建演示数据库。请勿将服务暴露到公网。常规服务 `:server:run` 使用外部 PostgreSQL，提供另一组接口。详见[配置、验证与运行限制](docs/engineering/running.md)。

## 项目结构

| 目录 | 职责 | 从这里读起 |
| --- | --- | --- |
| [app](app/) | Android 客户端，Compose 界面与网络请求 | [MainActivity](app/src/main/kotlin/com/shiguangdao/app/MainActivity.kt) · [IslandApi](app/src/main/kotlin/com/shiguangdao/app/api/IslandApi.kt) |
| [server](server/) | Ktor 服务、数据库、地点识别和行程编排 | [演示入口](server/src/demo/kotlin/com/shiguangdao/server/demo/RunDemo.kt) · [常规入口](server/src/main/kotlin/com/shiguangdao/server/Main.kt) |
| [shared](shared/) | 公共类型、接口契约、校验与规则 | [演示接口](shared/src/main/kotlin/com/shiguangdao/shared/MvpContracts.kt) · [识别接口](shared/src/main/kotlin/com/shiguangdao/shared/RecognitionContracts.kt) |
| [solver](solver/) | 纯 JVM 排程，处理开放时间、行程节奏和两人偏好 | [输入输出](solver/src/main/kotlin/com/shiguangdao/solver/Solver.kt) · [搜索算法](solver/src/main/kotlin/com/shiguangdao/solver/IlsSolver.kt) |
| [eval](eval/) | 评测入口、样本与待标注测试集 | [EvalRunner](eval/src/main/kotlin/com/shiguangdao/eval/EvalRunner.kt) · [数据集](eval/datasets/) |
| [demo](demo/) | 视频、字幕、截图、提交文档和录制说明 | [按场景查看](demo/README.md) |
| [docs](docs/) | 产品需求、交互设计、工程规格和历史档案 | [文档索引](docs/README.md) · [版本来源](docs/history/README.md) |

## 回归验证

```powershell
.\gradlew.bat :shared:test :solver:test :server:test :eval:test :app:testDebugUnitTest :server:demoSnapshot :app:assembleDebug
```

调试 APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。服务端测试使用内嵌 PostgreSQL，默认跳过需外网的小红书实测。评测模块目前提供样本和入口，尚无自动化测试用例。

产品规划见 [PRD v2.2](docs/product/prd.md)，历史任务记录见[任务表](docs/specs/tasks.md)。支付、正式登录和上线验收等仍需单独完成。项目使用的寒蝉圆黑体附有 [SIL Open Font License](docs/design/fonts/ChillRoundGothic_License.txt)。
