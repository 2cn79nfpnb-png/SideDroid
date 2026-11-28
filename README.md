# SideDroid

安卓端 iOS 侧载工作站：用一台 Android 手机给 iPhone 签名并安装 IPA。

上游是 [FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller)（Swift UI + 自包含的 Rust core）。
Rust 那一层**一字节没改**，27 个 `si_*` C ABI 保持原样；安卓侧只加了一层 JNI 薄壳和一套原生 Java UI。
这样上游更新时 `git diff rust-core` 应该几乎为空。

当前版本 `0.0.0`：零号原型。第一段 0 表示还没有拿到一次真实的端到端安装回执，日志里出现真正的
`Installed` 才升 `0.0.1`。

## 能做什么

| 能力 | 状态 |
| --- | --- |
| Apple ID 登录 + Anisette 多服务器自动选择（19+4 候选、失败冷却、成功后粘住） | 已实现 |
| 票据复用：第二次签名不再要密码/验证码 | 已实现 |
| 本地重签 IPA（产出 `.app`） | 已实现 |
| Wi-Fi 安装：RPPairing → RSD 隧道 → AFC 暂存 → `installation_proxy` | 已实现，未真机验证 |
| USB 安装：连本机 usbmuxd（`127.0.0.1:27015`） | 已实现，未真机验证 |
| JIT：debug proxy `vAttach` + 连接保活 | 已实现，需要 PID |
| 证书：列出 / 吊销 / 导入 / 导出 | 已实现 |
| App ID 能力开关、配额查询 | 已实现 |
| Wi-Fi 里搜 iPhone（`_remotepairing._tcp` / `_apple-mobdev2._tcp`） | 已实现 |
| 内置商店：61 个开源 IPA 打包在 APK 里，一键下载 → 签名 → 安装 | 已实现 |

## 和 iOS 上游的关键差异

1. **没有回环隧道。** 上游靠 `LocalDevVPN` 让 iPhone 拨通自己；Android 是真主机，只能走 USB 或 RSD。
2. **JSON 信封替代 out-param。** Swift 用 `char **` 出参，Java 侧统一收 `{"code","summary","error","handle"}`。
3. **USB 需要外部 usbmuxd。** NDK 没有 libusb，rust-core 的 usbmuxd feature 未开，所以走
   Termux/root 起的 usbmuxd。

细节见 `PORTING.md`（构建坑、传输层边界、内置商店的数据格式）。

## 构建

需要：JDK 11、Android SDK（compileSdk 29）、NDK `23.1.7779620`、CMake `3.18.1`、Rust stable `1.100.0`。

```bash
# 交叉编译 Rust core（aarch64 / x86_64 两个静态库）
./scripts/build-rust-android.sh

gradle :app:assembleRelease --no-daemon
```

`local.properties` 里要写 `sdk.dir` 和 `cmake.dir`（AGP 4.1 用不了新版 CMake）。改过 Rust 之后重链接
要先 `rm -rf app/.cxx` 再加 `--rerun-tasks`。

## 许可证

上游许可是**非商业 + 衍生作品只能以源码形式分发 + 必须标注改动**，见 `LICENSE.md`。
因此本仓库只放源码，不提供编译产物；不要上架、不要接广告、不要卖安装服务。

本项目仅作个人学习用途的移植实验。只从源码自行构建，任何第三方"安卓版"都不要登录 Apple ID。

## 内置商店数据

`app/src/main/assets/store/source.json` 是 AltStore 同构的来源文件，配套图标在 `store/icons/`。
同一份数据也发布在 [augus_sheng/ipa_shop](https://gitee.com/augus_sheng/ipa_shop)。
