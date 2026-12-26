# SkyTap

面向《光·遇》Android 的轻量按键补充：KernelSU 守护进程 + LSPosed 模块。

## 功能

- 左侧边缘点按触发“Shift”任务按键
- 仅主页面生效，不拦截触控，无悬浮窗
- H 区触发成功后冷却 10 秒，冷却期内按下不会再次触发
- 单文件一体化安装

## 环境要求

- KernelSU（或兼容 KernelSU 模块格式的 root 管理器）+ LSPosed
- Android 11+，arm64-v8a
- 仅在本机环境（OnePlus PJZ110 / Android 16 / KernelSU + LSPosed）开发测试，不保证其他环境稳定可用。

## 使用方法

1. 从 [Releases](https://github.com/lselisi/SkyTap/releases/latest) 下载最新的 `SkyTap-v*.zip`
2. KernelSU 管理器 → 模块 → 从本地安装 → 重启手机并解锁一次
3. LSPosed 管理器 → 模块 → 启用 SkyTap → 作用域勾选「光·遇」
4. 强行停止光·遇后重新打开，进入主页面即可使用
5. 更新：刷入新版 zip 并重启；日志位于 `/data/adb/skytap/`

<!-- BEGIN:AUTO-CONFIG -->
## 版本与下载（由 build.py 自动生成）

- 版本：**v1.1.6**（versionCode `17`）
- 构建类型：**Release**
- Shift（H）：X `1%–8%`，Y `25%–75%`
- H 区触发成功后冷却 10 秒，冷却期内不会再次触发

| 文件 | 大小 | SHA-256 |
|---|---:|---|
| `SkyTap-v1.1.6.zip`（KernelSU 一体化模块，推荐下载，单文件即可） | 48,921 bytes | `44b98ca219cf075c384b770e07f364c10c2444b276c8347036c4f949998d870c` |
| `SkyTap-LSPosed-v1.1.6.apk`（独立 APK，仅供手动安装/单独更新模块） | 49,879 bytes | `9e5a84c44b758f33d8344aa303e730f5b57f16477320eeb093f92ca166634b95` |

普通用户只需下载 **`SkyTap-v1.1.6.zip`**（KernelSU 一体化模块）。

<!-- END:AUTO-CONFIG -->

## 常见问题

- 无反应：确认 LSPosed 已启用、作用域勾选「光·遇」，并重新启动游戏。
- 自动安装失败：查看 `/data/adb/skytap/install.log`、`daemon.log`。
- 更新模块：只需刷入新版一体化 zip，无需单独下载 APK。

## 免责声明

非官方项目，与 thatgamecompany、网易及其关联方无关。仅供学习、研究与个人使用；使用前请自行确认符合游戏服务条款及当地法律法规。详见 [DISCLAIMER.md](DISCLAIMER.md)。

## 致谢与许可

本项目思路及部分源码来源于 [KSACH114/Skytasker](https://github.com/KSACH114/Skytasker)（MIT License）：复用其 UHID 虚拟键盘实现思路、HID 报告描述符及设备启动流程并改写；LSPosed 模块、热区判定与 KernelSU 一体化打包为本项目新增。详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

本项目代码以 [Apache License 2.0](LICENSE) 开源。
