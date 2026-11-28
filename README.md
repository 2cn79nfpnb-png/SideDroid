# SideDroid

`versionName = 0.0.0`（`versionCode = 1`，留给之后升级）

**这个版本号是刻意的**：三段全零 = 零号原型。第一段 `0` 表示还没有一条端到端的真实安装跑通；
等 RSD 隧道把签名包推进 iPhone、日志里出现 `Installed`，才升到 `0.0.1`；三段齐全（`1.0.0`）留给
"续签 + 多设备 + 来源更新"全部落地之后。现在它只是**签名工作站**，不是成品商店。

**iPhone 侧载的安卓端工作站。** 从 [FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller) 移植：
上游那套「不用电脑、在设备上签名安装」的 Rust 流水线原样复用到 Android，UI 换成 Material。

```
安卓 (host)                                 iPhone
┌──────────────────────────┐               ┌──────────────┐
│ 账号 → 开发证书            │               │              │
│ IPA → 重签 (rust-core)    │  RSD / USB    │  installation │
│ 证书 / App ID 权限管理     │ ───────────▶  │  _proxy      │
└──────────────────────────┘               └──────────────┘
```

## 目录

```
SideDroid/
├── app/src/main/java/com/sidedroid/
│   ├── core/            Native(JNI)、Core(worker+信封)、AppState、两段回调桥、Prefs
│   └── ui/              MainActivity：安装 / 工具（大图标网格）/ 关于，工具页再进二级页
├── app/src/main/cpp/    jni_bridge.cpp（27 个 si_*）+ stubs.cpp + CMakeLists
├── rust-core/           上游 Rust core，目标改 android，feature 关掉 USB 两条
├── scripts/build-rust-android.sh
├── PORTING.md           逐层映射、传输层重设计、里程碑、许可
└── LICENSE.md           上游非商业许可（原文保留）
```

## 构建

```bash
# 1. Rust 侧（需要 NDK r23b，路径写死在 rust-core/.cargo/config.toml）
./scripts/build-rust-android.sh arm64-v8a

# 2. APK
echo "sdk.dir=$HOME/android-sdk" > local.properties
echo "cmake.dir=$HOME/android-sdk/cmake/3.18.1" >> local.properties
gradle :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

没有 Rust 静态库时也能编：CMake 会退回 `stubs.cpp`，App 能装能开，但每次调用都会明说
`rust-core not linked`。

## 现在到什么程度

| 能 | 不能 |
|---|---|
| 登录 Apple ID（含 2FA、多团队选择） | 首次配对（仍要在 iOS/电脑侧完成） |
| **Wi-Fi 安装**：RPPairing → RSD → AFC 暂存 → `installd` | USB 免守护进程直连（NDK 没 libusb，见 §7） |
| **USB 安装**：连本机 usbmuxd（127.0.0.1:27015） | 自动拉取社区实时服务器列表（现在是内置快照） |
| **JIT**：debug proxy `vAttach`，连接保活 | JIT 免 PID（现在要手动填） |
| **Anisette 自动选服务器**：19+4 个候选、失败重试、粘住上次成功的那一个 | 自动拉取社区实时服务器列表（现在是内置快照） |
| **票据复用**：第二次登录不需要密码/验证码，界面直接显示还剩多久 | 证书页仍要密码（上游 `si_cert_signin` 没有 remember 参数，但会读写同一份票据） |
| 列 / 吊销 / 导入 / 导出开发证书 | USB OTG 首配（里程碑 4） |
| 列 App ID、开能力、查配额 | 后台自动续签（里程碑 5） |
| 重签 IPA（本地完成，产出 `.app`） | 自动下载来源里的 IPA 更新（二期） |
| 扫 iPhone 的 RPPairing 端口 | |
| **内置商店**：61 个开源 IPA 打包在 APK 里，一键下载 → 签名 → 安装 | 清单不自动更新，更新要换 APK |

## 0.0.0 里的两处返工（对照你的反馈）

1. **多服务器 + 自动选择**：上一版只有一个手填地址（还是个错的默认值），等于强制换身份。现在照
   `AnisetteServers.swift` 移植：候选顺序 = 上次成功的 pick → 同 ADI 库 → lillq 池 → macOS 库 → Windows 库；
   服务器自身故障才轮换并记 12 小时冷却；成功后把 pick 写死，下次先试它。
2. **票据**：`si_apple_signin` 一直支持 `remember_session`，之前 UI 没把结果说清楚。现在登录时默认
   `remember=1`，票据落在 `<files>/signing/<sha256(email)>/developer_session.json`，重新签名会自动复用它，
   界面上直接写「票据已保存，约 N 小时内免验证码」。
3. **UI**：从 7 个等宽 Tab 改成原版的三段式：安装（大卡片）/ 工具（2 列大图标瓷砖）/ 关于。

## 和 iOS 上游的关键差异

1. **没有回环隧道。** 上游靠 `LocalDevVPN` 让 iPhone 拨通自己；安卓是真主机，必须走 USB 或 RSD，见 `PORTING.md` §3。
2. **保留可审计的 C ABI。** 只加 JNI 壳，不动 Rust 逻辑，上游更新时 `git diff rust-core` 应该几乎为空。
3. **JSON 信封替代 out-param。** Swift 用 `char **` 出参，Java 侧统一收 `{"code","summary","error","handle"}`。

## 合规

上游许可是**非商业 + 衍生作品只能以源码分发 + 必须标注改动**。本项目仅作个人/学习用途移植，
不要上架、不要接广告、不要卖安装服务。只从官方仓库构建，任何第三方"安卓版"都别登 Apple ID。
