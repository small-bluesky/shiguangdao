# 运行与验证

## 环境

在包含 [settings.gradle.kts](../../settings.gradle.kts) 的目录运行命令。以下示例使用 Windows PowerShell，其他平台可使用 `./gradlew`。已验证的环境为 Windows、JDK 21、Gradle Wrapper 8.10.2、Android SDK Platform 35 和 Build Tools 34.0.0。客户端最低为 Android 8.0（API 26），地图原生库随包提供 ARM 版本。

```powershell
# 仅在尚无本地配置时创建
if (-not (Test-Path local.properties)) {
    Copy-Item local.properties.example local.properties
}
.\gradlew.bat --version
```

确认 Gradle 使用 JDK 21。用 Android Studio 打开仓库根目录，或在当前终端设置 `JAVA_HOME`。在 `local.properties` 中填写 `sdk.dir` 或配置 `ANDROID_HOME`。Windows 路径可用正斜杠。

| 配置 | 使用位置 | 说明 |
| --- | --- | --- |
| `API_BASE_URL` | Android 编译时 | 默认 `http://10.0.2.2:8080`，指向 Android 模拟器宿主机。改动后重新编译 |
| `AMAP_ANDROID_KEY` | Android 编译时 | 高德地图 SDK。按包名 `com.shiguangdao.app` 和本机调试证书 SHA-1 配置，可用 `.\gradlew.bat :app:signingReport` 查看 |
| `AMAP_WEB_KEY` | 服务端 | 高德地点查询和路线相关服务 |
| `DASHSCOPE_API_KEY` | 服务端 | 百炼模型抽取、对话与记忆相关调用 |

服务端的两项第三方密钥优先从同名环境变量读取，其次从根目录的 `local.properties` 读取。不要把值写入模板、源码或提交记录。未提供项目调试证书时，Android 使用默认调试签名。

## 演示服务与 Android 客户端

在第一个终端运行演示入口，供当前 App 使用。

```powershell
.\gradlew.bat :server:runDemo
```

[RunDemo](../../server/src/demo/kotlin/com/shiguangdao/server/demo/RunDemo.kt) 启动内嵌 PostgreSQL（54329），然后载入[演示数据](../../server/src/main/resources/demo/seed.json)。内含 14 个地点、16 条想去记录、1 条记忆和 1 段行程。每次重启都会重建 `tools/pg-demo`，旧目录非空时会尝试移入回收站。请勿在这里保存需要长期保留的数据。

服务监听 `0.0.0.0:8080`，演示身份可以直接选择。仅在隔离或可信网络运行。另开终端验证预置数据，以下请求不需要高德或模型密钥。

```powershell
$base = 'http://127.0.0.1:8080'
Invoke-RestMethod "$base/health"
$session = Invoke-RestMethod "$base/v1/demo/login" -Method Post -ContentType 'application/json' -Body '{"who":"gengeng"}'
$headers = @{ Authorization = "Bearer $($session.token)" }
foreach ($path in 'home','spots','trips','memories') {
    Invoke-RestMethod "$base/v1/$path" -Headers $headers
}
```

连接设备后执行 `.\gradlew.bat :app:installDebug`。使用 USB 真机时可先执行 `adb reverse tcp:8080 tcp:8080`，将 `API_BASE_URL` 设为 `http://127.0.0.1:8080` 再编译安装。调试包提供录制辅助广播，使用方法见[录制说明](../../demo/recording.md)。

## 常规服务

`.\gradlew.bat :server:run` 运行 [Main.kt](../../server/src/main/kotlin/com/shiguangdao/server/Main.kt)。通过环境变量设置 `DB_URL`、`DB_USER`、`DB_PASSWORD`、`TOKEN_SECRET`，可用 `PORT` 更改默认的 8080 端口。使用专用的 PostgreSQL 开发库，启动时会执行 [schema.sql](../../server/src/main/resources/db/schema.sql)。

这个入口挂载健康检查和[空间、邀请接口](../../server/src/main/kotlin/com/shiguangdao/server/space/SpaceRoutes.kt)。数据库初始化失败时健康检查仍可响应。当前 App 使用的预置登录、收藏和行程接口由 [MvpRoutes](../../server/src/main/kotlin/com/shiguangdao/server/mvp/MvpRoutes.kt) 在演示模式下提供。两个服务默认使用同一 HTTP 端口，请分开启动。

## 构建与测试

```powershell
.\gradlew.bat :shared:test :solver:test :server:test :eval:test
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :server:demoSnapshot
```

- 调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。测试报告在各模块的 `build/reports/tests/`。
- `eval` 包含[样本](../../eval/samples/)和[数据集模板](../../eval/datasets/)，当前测试任务显示 `NO-SOURCE`。外网笔记读取测试默认跳过。
- 演示识别先读本地缓存，缓存缺失时退回分享文字并标记为部分识别。公开仓库不含笔记正文、图片和地图查询缓存。自带种子支持浏览预置数据。重新生成种子的任务会写回文件并可能调用收费接口，日常验证无需执行。
- 截图补充、外部图片分享、真机定位与第三方服务联调需另行验证。现有[截图编码](../../app/src/main/kotlin/com/shiguangdao/app/savelink/ScreenshotEncoder.kt)在仅读取图片尺寸时可能提前返回，真机验证时应核对提交的图片数量。

[返回项目首页](../../README.md) · [文档索引](../README.md)
