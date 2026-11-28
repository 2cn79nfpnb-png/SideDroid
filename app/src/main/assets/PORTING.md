# SideDroid — SideInstaller 的安卓移植

把 [FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller) 的「无电脑侧载」流水线搬到 Android 上：
**安卓当签名工作站 + 设备主机，iPhone 只是被装的那一端。**

上游是 SwiftUI(45.7k 行) + Rust core(5.8k 行)，这里没有逐行翻译 Swift 的 UI，而是把**真正值钱的那一层原样复用**：
`rust-core` 的 27 个 `si_*` C ABI 一个字节没改，Android 侧只做 JNI 薄封装，UI 用 Java + Material 重写。

## 1. 一眼看懂改了什么

| 层 | iOS 上游 | 安卓移植 | 说明 |
|---|---|---|---|
| UI | SwiftUI 45.7k 行 | Java + Material：安装 / 工具网格 / 关于三段式，二级页复用 | 对齐原版信息层级：主页一张大卡 + 工具用 2 列图标瓷砖 |
| 业务编排 | `Engine.swift` 4650 行 | `core/Core.java` 单线程 Worker + JSON 信封 | Swift 的 out-param 指针在 JNI 里换成 `{"code","summary","error","handle"}` |
| 签名/账号/证书/权限 | `rust-core` (Rust) | **同一份代码** | Cargo 目标从 `aarch64-apple-ios` 换成 `aarch64-linux-android` |
| 配对广播 | Swift `NetService` (Bonjour) | Android `NsdManager`（里程碑 3） | 上游靠 NetService 发 `service_id` + TXT，避免 multicast entitlement |
| 自连通道 | `LocalDevVPN` 回环 + `tunnel_create_rppairing` | **必须换掉**，见第 3 节 | iOS 能自己拨自己，安卓不能 |
| Anisette | `AnisetteServers.swift` 自动轮换 + 粘性 pick | `AnisetteServers.java` + `SignIn.java` 同规则 | 身份按服务器分组，换库=换身份=重新 2FA，所以只在服务器故障时轮换 |
| 票据 | `apple_session.rs`（sha256(email)/developer_session.json） | 同一份 Rust 逻辑，UI 用 `Tickets.java` 读它显示剩余时间 | 之前只是没把 `remember_session` 用明白 |
| 安装 | `installation_proxy_connect_rsd` | 同一个 idevice-ffi 符号，尚未接线 | C ABI 已经链进 staticlib，只差调用顺序 |
| 凭据存储 | Keychain | `files/signing` + SharedPreferences（里程碑 3 换 Keystore） | |
| 深链 | `sideinstaller://install?url=` | `sidedroid://install?url=` | Manifest 已注册 |

## 2. 已经能跑的（本次交付）

- **构建**：`gradle :app:assembleDebug` 出 APK，`arm64-v8a` + `x86_64`。
- **JNI 桥**：`app/src/main/cpp/jni_bridge.cpp`，覆盖 27 个 `si_*`：登录、2FA 回调、团队选择、签名 IPA、证书列表/吊销/导入/导出、App ID 列表/开启能力/配额、配对端口扫描、日志脊柱。
- **Rust 回调进 Java**：`SI_LOG_CB → LogStore.append`（任意 Rust 线程都会 attach JVM）、`SITwoFactorCb → TwoFactor.prompt`（阻塞到 UI 输入验证码）、`SITeamCb → TeamPicker.pick`（多团队时选签名团队）。
- **UI**：账号 / 配对 / 应用 / 证书 / 权限 / 日志 / 设置，实时日志控制台，IPA 与 p12 用 SAF 选择器导入。
- **降级友好**：`rust-core` 还没编译好时，CMake 自动编 `stubs.cpp`，APK 照样能装，每个调用会明说 "rust-core not linked"，不会假装成功。

## 3. 必须换掉的那一环：传输

这是整个移植里唯一不能照抄的地方，也是**方案能不能成立的分水岭**。

iOS 端的魔法是：App 自己跑 RPPairing **host**，再用 `LocalDevVPN` 建一条指回自己的隧道，于是"电脑到手机"变成了"手机到自己"——不需要任何外部主机。

Android 上没有这条回环：**安卓是另一台设备**，得真的当"那台电脑"。三条候选路线：

| 路线 | 可行性 | 代价 |
|---|---|---|
| **A. USB OTG + usbmux 协议** | 最稳，等价于 Linux 上的 libimobiledevice | Rust 的 `usbmuxd` feature 是连本机 `usbmuxd` 守护进程（27015），NDK 里没有；要为 Android 写一层 libusb 传输，或跑 Termux/proot 里的 usbmuxd |
| **B. Wi-Fi + RSD（iOS 17+ RemotePairing）** | 与上游同协议栈，`idevice` 的 `tunnel_create_rppairing_multihost` 可直接用 | 需要先有一份配对文件；首次配对仍需 USB 建立信任 |
| **C. 纯 lockdownd Wi-Fi sync（62078）** | 老办法，最容易被系统改动打断 | 只能在同 Wi-Fi、且设备允许 Wi-Fi 同步时工作 |

结论：**MVP 走 B 的协议栈 + A 的首配**。首次 USB 配对拿 pairing file，之后 Wi-Fi 上开 RSD 隧道装包。
本仓库的 `Cargo.toml` 已经把 `usbmuxd` 和 `core_device_proxy` 关掉了（NDK 无 libusb），保持 RPPairing/RSD/TCP 全开——这正是路线 B 需要的那一半。

## 4. 里程碑

1. ✅ **签名工作站**：登录 → 证书 → 重签 IPA（本仓库已完成，可独立使用，产出已签名 `.app`）
2. ⬜ **证书/权限管理 UI 完整化**：把 `si_cert_list` 返回的 JSON 渲染成列表卡片，能力开关做成侧滑列表而不是 CSV 输入
3. ⬜ **传输层**：JNI 里接 `tunnel_create_rppairing_multihost` → `rsd_*` → `installation_proxy_connect_rsd` → `installation_proxy_install`；Bonjour 用 `NsdManager` 替 `NetService`
4. ⬜ **首配**：USB OTG 路径（libusb + usbmux 或 Termux 侧 usbmuxd），落 pairing file，注册 UDID（免费团队不注册会报 8220）
5. ⬜ **续签**：抄 SideStore 的 refresh 模型，用 WorkManager 每 6 天重签，避开 7 天过期

## 5. 许可与合规

上游 `LICENSE.md` 不是 MIT/AGPL，是自定义条款：**允许非商业使用、修改、以源码形式分发衍生作品，但必须保留许可并明确标注改动；商业用途需要授权。**

所以这个仓库：

- 保留 `LICENSE.md` 原文，并在 README 里标注 "modified from FrizzleM/SideInstaller"。
- 只做**个人/学习用途**的非商业移植；不要上架收费、不要接广告、不要卖安装服务。
- 上游明确说过：任何人可以重编译一版偷 Apple ID 的副本，所以**只从官方仓库/官网装**——这条在安卓端同样成立，市面上任何第三方"安卓版 SideInstaller"都别登账号。

## 6. 踩过的坑（省你几小时）

- AGP 4.1 用的是 CMake **server 模式**，CMake 3.20+ 已移除 → 必须用 SDK 里的 `cmake;3.18.1`，并在 `local.properties` 写 `cmake.dir=`，否则 `generateJsonModelDebug` 抛裸 NPE。
- `ndk.dir` 已废弃且容易指到残缺的 `ndk/21.1.6352462`；改用 `ndkVersion "23.1.7779620"`。
- `si_pairing_cancel_free` 的 stub 必须是 `SIPairCancel *`（非 `const`），否则 C++ 直接 conflicting types。
- Rust 侧 `aws-lc` 在 Android 上要走 NDK toolchain 编译，机器内存 <4G 时建议 `CARGO_BUILD_JOBS=2`。
- **`aws-lc-sys` 会绕过 linker 配置直接用 host `gcc` 汇编 `.S`**，于是报 `no such instruction: aese v26.16b`。必须在 `.cargo/config.toml` 的 `[env]` 里强制 `CC_aarch64_linux_android` / `AR_aarch64_linux_android` 指向 NDK 的 clang，光配 `[target.*].linker` 不够。
- CMake 里 `RUST_LIB` 的相对路径是 `app/src/main/cpp/../../../../rust-core`（四层），写成三层会永远走 stubs，而且因为 APK 任务会被判 UP-TO-DATE，看起来像"链接成功"——用 `--rerun-tasks` 验证。
- 实测：arm64-v8a 的 `libsidedroid.so` 16.8 MB（含真实 rust-core，无 stub 字符串）；x86_64 未编 Rust 时 100 KB 走 stub。两边都能装，行为差别只在日志里那句 `rust-core not linked`。


## 7. 传输层与 JIT（0.0.0 里真正接上的部分）

上一版 `installIpa` 只是一个返回 code 9 的占位。现在换成 `cpp/transport.cpp`，直接调
idevice-ffi 的 C ABI（静态库本来就链进来了，不需要改 Rust）：

| 能力 | 路径 | 用到的符号 |
|---|---|---|
| Wi-Fi 安装 | TCP → RPPairing → RSD → AFC → installd | `tunnel_create_rppairing_multihost`、`afc_client_connect_rsd`、`afc_make_directory`、`afc_file_open/write/close`、`installation_proxy_connect_rsd`、`installation_proxy_install_with_callback` |
| USB 安装 | 127.0.0.1:27015 usbmuxd → CoreDeviceProxy | `idevice_usbmuxd_new_tcp_connection`、`idevice_usbmuxd_get_devices`、`usbmuxd_provider_new`、`tunnel_create_usb`（之后同上） |
| JIT | 同一条 RSD 隧道 → debug proxy | `debug_proxy_connect_rsd`、`debugserver_command_new("vAttach")`、`debug_proxy_send_command`、`debug_proxy_send_raw("c")` |

安装流程和上游 `DeviceConnection.swift` 一致：签名产物是 `.app` 目录，按目录树逐个文件
写进 `/PublicStaging/<bundle>.app`，再让 `installd` 以 `PackageType=Developer` 安装。
不再走"打成 ipa 再传"的旧路。

### 明确的边界

- **USB 不是插上就能用。** Android 侧没有 libusb，`rust-core` 的 `usbmuxd` /
  `core_device_proxy` feature 仍是关的；这里的"USB"是**连本机 usbmuxd**（Termux/root
  里跑一个，监听 127.0.0.1:27015）。没有 usbmuxd 时按钮会直接报连接失败。这是链路
  事实，不是没写完。
- **Wi-Fi 需要一个 RPPairing 文件**（工具 → 配对 里导入；格式与 SideInstaller 的
  pairing host 产物一致）。首次配对仍然只能在 iOS 侧或电脑上完成。
- **JIT 要 PID**，附加后 debug proxy 连接必须保活（页面/进程被回收就掉）。
- 以上全部只做过**编译与链接验证**，这台机器没有 iPhone、没有 adb 设备，运行时行为
  没有被观察过；`0.0.0` 的语义仍然是"还没跑通一次真实安装"。

## 8. 内置商店（0.0.0 r5）

清单本身就是数据，不是代码：`assets/store/source.json`（AltStore 同构：name / bundleIdentifier /
developerName / versions[].downloadURL / size / minOSVersion），图标在同目录 `icons/NN.png`。
两端都不联网也能列出 61 个应用，只有点「安装」时才去 GitHub 拉。

- `core/IpaSource` 只读 assets，解析失败写日志不抛异常；`core/Downloader` 是 `HttpURLConnection`
  直下到 `cache/store/NN-<文件名>`，带 `.part` 落盘；`core/Installer` 把「复用会话 → signIpa →
  installIpa(RSD) / installUsb(usbmuxd)」收成一条流水线，和安装页手动跑的三步是同一套 JNI。
- 图标：App Store 的 PNG 是 Apple 私有的 CgBI（BGRA + 预乘 alpha + 裸 deflate），PIL 直接开报
  "broken data stream"。构建时用 `ipa-work/cgbi.py` 解一遍再缩到 144px，5 个包里没有可解码图标的
  走字母占位。
- 明文 HTTP 不需要，全部 https；`minSdk 24` 才有 `getContentLengthLong()`，进度条依赖它。

已知边界：清单是静态快照（不自动查更新）；`#39` 是 AltStore PAL 的仓库包不是真 IPA，已剔除；
`#35` 是 tvOS 包，iPhone 装不上。
