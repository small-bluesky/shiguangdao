> 这是原始压缩包的目录说明。公开仓库的结构、可用文件和启动步骤见[运行指南](../../engineering/running.md)。

# 拾光岛 · 交付包（2026-12-20）

| 目录 | 内容 |
|---|---|
| 01_演示视频 | `拾光岛_演示.mp4`（3:10，在模拟器上一次录完）、`拾光岛_演示.srt`（每段的痛点和旁白） |
| 02_提交文档 | `拾光岛_提交文档.docx` |
| 03_截图 | 提交文档里用的 8 张图，截自演示录屏 |
| 04_安装包 | `拾光岛_演示.apk`（debug 包，服务端地址是 `10.0.2.2:8080`，也就是运行模拟器的这台电脑） |
| 05_产品文档 | PRD、技术文档、竞品调研、演示分镜、HTML 原型 |
| 06_code | `shiguangdao/`：分支 `claude/srv-mvp-demo` 的代码，提交 c2a1d55。`shiguangdao_history.bundle`：所有本地分支的提交历史，这些提交没有推送到 GitHub |

## 跑起来

源码要放在全英文路径下。放在中文路径下，Gradle 启动器会找不到自己的 jar（`GradleWrapperMain` ClassNotFound）。

1. 打开 `shiguangdao/local.properties.example`，填上百炼 key、高德 Android key、高德 Web key 和 `sdk.dir`，然后把文件改名为 `local.properties`。高德 Android key 绑定的是 `tools/signing/debug.keystore` 的 SHA1，包名 `com.shiguangdao.app`。
2. 启动服务端（需要 JDK 21）：`gradlew :server:runDemo -Dsgd.keysFile=<local.properties 的完整路径>`。服务端口 8080，数据库用内嵌 PostgreSQL，端口 54329。每次启动都会把 `tools/pg-demo` 里的旧库移进回收站，再按种子新建一个库。
3. App 可以用 `gradlew :app:assembleDebug` 自己编译，也可以直接装 04 里的 APK。录屏用的模拟器是 Android 15（API 35，google_apis，x86_64）。要连真机，在 `local.properties` 里加一行 `API_BASE_URL=http://<电脑的局域网 IP>:8080`，然后重新编译；真机还没有实测过。
4. 小红书笔记的读取结果缓存在 `tools/xhs_cache/`，香港地点的高德查询结果缓存在 `tools/amap_cache.json` 和 `tools/amap_sdk_cache.json`。服务端会先查这些缓存。
5. 录屏用的时钟、定位、打字命令见 `tools/demo/README.md`。

恢复完整提交历史：`git clone shiguangdao_history.bundle shiguangdao-history`
