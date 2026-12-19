# TimeTrack · 时间管理

TimeTrack 是一款轻量的 Android 时间记录工具，包含计时、待办和回顾。常用操作和数据保存在本机，WebDAV 传输需手动发起。

## 使用方式

- **计时**。空闲时打开 App 会进入任务录入，输入名称后即可计时。计时中重新打开会回到当前任务。可在首页停止计时或调整结束时间，也可从右上角「更多 → 最近任务」开始常用任务。长按任务可以置顶或回溯开始时间。
- **最近任务**。今日列表随日期更新，可手动清理和撤销，历史计时保存在回顾里。常用任务优先展示固定项，再按近 14 天开始过计时的天数推荐，最多三项。
- **待办**。在「今天」和「本周」分别添加、勾选或计时，已完成事项可展开。左滑删除可撤销，长按右侧选项按钮可拖动排序。日和周都支持重复计划。
- **回顾**。中间日期按钮可打开选择器，按日、整周、月、年或自定义范围查看计时和历史待办。在「日」视图可为所选日期补记、编辑或删除计时。周、月、年提供趋势和汇总，可打开具体日期再修改。「时间分布」可展开查看按任务或分类统计的圆环图。
- **备份**。在「更多 → 设置与备份」保存完整备份或选择文件恢复。完整备份支持合并和替换，旧版 JSON 导出可合并。也可选择定时备份文件夹，或用 HTTPS WebDAV 手动上传或下载。普通 CSV 和 JSON 导出仍支持选择记录范围。
- **外观与快捷操作**。设置可切换主题和忘停提醒时长。桌面可添加计时小组件，也可长按应用图标启动常用任务。

## 构建

环境已经在这台机器上准备好了（`.toolchain` 目录里），直接运行：

```powershell
cd TimeTrack
.\build.ps1                      # release 正式版
.\build.ps1 -Variant debug       # debug 版
.\build.ps1 -Deliver             # 验证、推送并交付正式版
```

交付前先提交本次改动。使用 `-Deliver` 会运行单测和 Lint，验签后推送本地 `main`，再把 `TimeTrack-版本号.apk` 放到工程的上一级目录并清理旧的版本化交付包。依赖已缓存时可加 `-Offline`，Git 推送仍需联网。

> 如果报"无法加载文件 build.ps1，未对文件进行数字签名"，是 PowerShell 执行策略的问题，
> 与项目无关。绕过方式：
> `powershell -ExecutionPolicy Bypass -File .\build.ps1`
> 或者按下面「手动构建」直接调 Gradle。

产物：

```
TimeTrack\app\build\outputs\apk\release\app-release.apk
TimeTrack\app\build\outputs\apk\debug\app-debug.apk
```

> **两个版本的包名不同**（release 是 `com.timetrack.app`，debug 是 `com.timetrack.app.debug`），
> 所以可以同时装在一台手机上，数据互相独立。日常用 release，出问题用 debug 对照。

### 工程自带 wrapper

`gradlew.bat` 已经生成好，`distributionUrl` 指向华为云镜像（官方 `services.gradle.org`
在本机网络下曾超时）。换机器时先配置 JDK 和 Android SDK，即可通过 `.\gradlew.bat :app:assembleDebug` 构建。正式版还需要本机签名配置。

正式版沿用 `keystore/timetrack.jks`。把 `storePassword`、`keyAlias`、`keyPassword` 放到 Git 忽略的 `keystore/signing.properties`，或提供相应的 `TIMETRACK_STORE_PASSWORD`、`TIMETRACK_KEY_ALIAS`、`TIMETRACK_KEY_PASSWORD` 环境变量。可以用 `TIMETRACK_KEYSTORE` 指定其他签名文件。Debug 使用独立的调试签名。

### 手动构建（等价于脚本）

```powershell
$env:JAVA_HOME       = 'D:\Dev\JDK\jdk-21'
$env:ANDROID_HOME    = '..\.toolchain\android-sdk'
$env:GRADLE_USER_HOME= '..\.toolchain\gradle-home'

..\.toolchain\gradle-8.9\bin\gradle.bat assembleRelease
```

> `local.properties` 里的 `sdk.dir` 必须指向当前 SDK，例如：
> `sdk.dir=D:/Dev/Workspace/personal/AndroidTimeTracker/.toolchain/android-sdk`。
> 路径使用 `/`；若含中文，需要写成 **Unicode 转义**，因为 `java.util.Properties` 默认按 ISO-8859-1 解码。

---

## 测试

运行 `.\gradlew.bat :app:testDebugUnitTest :app:lintDebug` 可检查日期、统计、导出与时间编辑规则。测试报告位于 `app/build/reports/tests/testDebugUnitTest/`。

连接设备后运行 `.\gradlew.bat :app:connectedDebugAndroidTest`，可用独立测试数据库检查 2 → 3 迁移、备份往返、合并去重、计时与撤销。测试数据库与正式版数据隔离。

## 装到手机

**方式一：直接拷贝（最简单）**
1. 把 `app-debug.apk` 通过微信 / QQ / 数据线传到手机
2. 手机上点开安装，若提示"未知来源"就允许一次

**方式二：数据线直连（调试方便）**
1. 手机「设置 → 关于手机」连点**版本号** 7 次，开启开发者模式
2. 「设置 → 开发者选项」里打开 **USB 调试**
3. 数据线连电脑，手机上弹窗点"允许"
4. 然后：

```powershell
..\.toolchain\android-sdk\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
```

> 首次开始计时时会请求通知权限，同意后通知栏才会显示正在计时的任务。**拒绝也不影响计时功能**。

---

## 代码和数据

- `ui/` 包含常用任务、待办、回顾、设置和备份界面。
- `data/` 包含 Room 数据库、日期窗口、时间校验以及计时、待办和备份操作。
- `service/` 包含通知、系统定时备份和 WebDAV。
- `app/schemas/` 保存每个数据库版本的结构。

应用正式版使用私有数据库 `/data/data/com.timetrack.app/databases/timetrack.db`。数据库现为 v3，应用升级时自动迁移 v1 和 v2。保留正式版包名和签名即可覆盖安装并保留数据。卸载会删除本机记录，请先保存完整备份。
