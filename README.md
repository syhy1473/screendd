# screendd

控制中心快捷开关，一键把安卓的「自动锁屏时长」切到系统最大值，关闭时恢复你上次的设置。

日常 1 分钟锁屏刚好，但干活时频繁锁屏很烦；手动去设置里改要好几步，改回来又是几。这个应用把这件事变成一个磁贴开关。

## 功能

- **快捷磁贴**：控制中心添加「最大锁屏时长」开关，点一下 → 最大锁屏时长（10 分钟），再点一下 → 恢复上次的值
- **副标题实时显示**：磁贴下方显示「当前自动锁屏时长：XX 分钟」，点击后立即刷新
- **应用内切换**：主页有手动切换按钮 + 当前状态显示
- **恢复默认兜底**：应用内一键恢复 1 分钟
- **无需后台常驻**：写入即持久化，磁贴由 SystemUI 按需拉起，平时进程可以是死的

## 权限

只需要一个特殊权限：**修改系统设置**（`WRITE_SETTINGS`）。首次打开应用按提示授权即可。

## 安装

1. 从 [Releases](https://github.com/syhy1473/screendd/releases) 下载最新 APK 安装
2. 打开应用，授予「修改系统设置」权限
3. 下拉控制中心 → 编辑 → 在「快捷开关」里添加「最大锁屏时长」

> 国内下载慢可用镜像：把 `https://github.com/...` 前面加上 `https://ghfast.top/`

## 实现要点

- 开启：保存当前值到 SharedPreferences，再写入 `Settings.System.SCREEN_OFF_TIMEOUT`
- 关闭：仅当当前值仍是最大值时才写回保存值，避免覆盖用户手动改的设置
- 状态一律以系统真实值为准，应用自己的标记只做辅助

### 磁贴状态为什么不会「误灭」

磁贴熄灭的根因通常是**显示**链路，而不是系统值被改了。这里做了三重保障：

1. 每次下拉控制中心（`onStartListening`）都重新读系统真值刷新；
2. 监听 `SCREEN_OFF_TIMEOUT` 变化，值一变立刻同步磁贴；
3. 设置项**暂时读不到**时（开机早期、长待机后、SystemUI 重启）用上次已知状态兜底，
   绝不用 `getInt` 的默认值冒充真实值 —— 否则会被误判成「1 分钟」而显示成熄灭。

## 构建

- Kotlin + AndroidX + Material3，AGP 9.5.1，Gradle 9.9.0
- `minSdk 26` / `targetSdk 35` / `compileSdk 37`
- 工具链：Temurin 17 + Android cmdline-tools + platform-37.0 + build-tools 36.0.0
  （纯命令行，不依赖 Android Studio；`local.properties` 的 `sdk.dir` 指向本地 SDK）
- 调试签名用仓库内 `keystore/debug.keystore`，避免写 `~/.android`

## 说明

自用小工具，debug 签名打包。OriginOS 6 下最大自动锁屏时长为 10 分钟。
