# SkyTap

面向《光·遇》Android 的轻量按键补充：KernelSU 守护进程 + LSPosed 模块。

## 功能

- 左侧边缘点按触发“Shift”任务按键
- 左下角长按 1 秒触发“C”聊天记录
- 仅主页面生效，不拦截触控，无悬浮窗
- 单文件一体化安装

## 环境要求

- KernelSU（或兼容 KernelSU 模块格式的 root 管理器）+ LSPosed
- Android 11+，arm64-v8a
- 仅在本机环境（OnePlus PJZ110 / Android 16 / KernelSU + LSPosed）开发测试，不保证其他环境稳定可用。

## 使用方法

1. 从 [Releases](https://github.com/lselisi/SkyTap/releases/latest) 下载最新的 `SkyTap-v*.zip`（当前为 `SkyTap-v1.1.5.zip`）
2. KernelSU 管理器 → 模块 → 从本地安装 → 重启手机并解锁一次
3. LSPosed 管理器 → 模块 → 启用 SkyTap → 作用域勾选「光·遇」
4. 强行停止光·遇后重新打开，进入主页面即可使用
5. 更新：刷入新版 zip 并重启；日志位于 `/data/adb/skytap/`

<!-- BEGIN:AUTO-CONFIG -->
## 版本与下载（由 build.py 自动生成）

- 版本：**v1.1.5**（versionCode `16`）
- 构建类型：**Release**
- Shift（H）：X `1%–8%`，Y `25%–75%`
- C（左下）：X `0.5%–8%`，Y `92%–99.5%`

| 文件 | 大小 | SHA-256 |
|---|---:|---|
| `SkyTap-v1.1.5.zip`（KernelSU 一体化模块，推荐下载，单文件即可） | 51,383 bytes | `8fb4c8369a3ff7c8e91e205f32966f547b4cf480ebbf9c36c1ea43281a38155a` |
| `SkyTap-LSPosed-v1.1.5.apk`（独立 APK，仅供手动安装/单独更新模块） | 53,975 bytes | `1af090cc7ebe13b91548334324364696fdd2a31707b4a993ef6daee79ea6bdad` |

普通用户只需下载 **`SkyTap-v1.1.5.zip`**（KernelSU 一体化模块）。

<!-- END:AUTO-CONFIG -->

## 热区范围

| 按键 | 范围（相对屏幕宽高） |
|---|---|
| Shift（H） | X 1%–8%，Y 25%–75% |
| C（左下） | X 0.5%–8%，Y 92%–99.5% |

## 常见问题

- 无反应：确认 LSPosed 已启用、作用域勾选「光·遇」，并重新启动游戏。
- 自动安装失败：查看 `/data/adb/skytap/install.log`、`daemon.log`。
- 更新模块：只需刷入新版一体化 zip，无需单独下载 APK。

## 免责声明

非官方项目，与 thatgamecompany、网易及其关联方无关。仅供学习、研究与个人使用；使用前请自行确认符合游戏服务条款及当地法律法规。详见 [DISCLAIMER.md](DISCLAIMER.md)。

## 致谢与许可

本项目思路及部分源码来源于 [KSACH114/Skytasker](https://github.com/KSACH114/Skytasker)（MIT License）：复用其 UHID 虚拟键盘实现思路、HID 报告描述符及设备启动流程并改写；LSPosed 模块、热区判定与 KernelSU 一体化打包为本项目新增。详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

本项目代码以 [Apache License 2.0](LICENSE) 开源。
