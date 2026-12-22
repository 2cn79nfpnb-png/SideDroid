<div align="center">

# SideDroid

**An Android workstation for iPhone sideloading. A port of [FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller): the Rust on-device signing pipeline reused on Android, with a Material UI — no computer needed.**

**iPhone 侧载的安卓端工作站。** 从 [FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller) 移植：上游那套「不用电脑、在设备上签名安装」的 Rust 流水线原样复用到 Android，UI 换成 Material。

[English](#english) · [中文](#中文) · [日本語](#日本語) · [한국어](#한국어)

[![Rust](https://img.shields.io/badge/Rust-core-DEA584?logo=rust&logoColor=white)](rust-core/)
[![Platform](https://img.shields.io/badge/Android-arm64--v8a-47848F.svg)](#构建)

</div>

> `versionName = 0.0.0` (`versionCode = 1`). The all-zero version is deliberate: stage zero prototype. The first `0` means no real end-to-end install has run yet; it bumps to `0.0.1` once the RSD tunnel pushes the signed package to the iPhone and `Installed` shows in the logs; `1.0.0` waits until renewal, multi-device, and source updates all land. Right now this is a **signing workstation**, not a finished store.

---

## English

### What it is

An Android-side workstation for iPhone sideloading. The upstream "sign and install on-device, no computer" Rust pipeline is reused on Android; the UI is rebuilt with Material.

```
Android (host)                              iPhone
┌──────────────────────────┐               ┌──────────────┐
│ Account → dev certificate │               │              │
│ IPA → re-sign (rust-core) │  RSD / USB    │ installation │
│ Cert / App ID permissions │ ───────────▶  │  _proxy      │
└──────────────────────────┘               └──────────────┘
```

### Layout

```
SideDroid/
├── app/src/main/java/com/sidedroid/
│   ├── core/            Native(JNI), Core(worker+envelope), AppState, two-stage callback bridge, Prefs
│   └── ui/              MainActivity: install / tools (large-icon grid) / About; tools page drills into subpages
├── app/src/main/cpp/    jni_bridge.cpp (27 si_*) + stubs.cpp + CMakeLists
├── rust-core/           Upstream Rust core, target switched to android, two USB features off
├── scripts/build-rust-android.sh
├── PORTING.md           Layer mapping, transport redesign, milestones, license
└── LICENSE.md           Upstream non-commercial license (kept verbatim)
```

### Build

```bash
# 1. Rust side (needs NDK r23b, path hardcoded in rust-core/.cargo/config.toml)
./scripts/build-rust-android.sh arm64-v8a

# 2. APK
echo "sdk.dir=$HOME/android-sdk" > local.properties
echo "cmake.dir=$HOME/android-sdk/cmake/3.18.1" >> local.properties
gradle :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Without the Rust static library it still compiles: CMake falls back to `stubs.cpp`, the app installs and opens, but every call reports `rust-core not linked`.

### Current status

| Works | Not yet |
|---|---|
| Sign in with Apple ID (2FA, multi-team picker) | First pairing (still done on iOS / desktop side) |
| **Wi-Fi install**: RPPairing → RSD → AFC staging → `installd` | USB direct connect without daemon (NDK has no libusb, see §7) |
| **USB install**: connect to local usbmuxd (127.0.0.1:27015) | Auto-fetch live community server list (built-in snapshot for now) |
| **JIT**: debug proxy `vAttach`, keep-alive | JIT without PID (must be filled manually now) |
| **Anisette auto server pick**: 19+4 candidates, retry, stick to last success | Auto-fetch live community server list (built-in snapshot) |
| **Ticket reuse**: second sign-in needs no password/OTP; UI shows remaining time | Certificate page still needs password (upstream `si_cert_signin` has no remember param, but reads/writes the same ticket) |
| List / revoke / import / export dev certificates | USB OTG first pairing (milestone 4) |
| List App IDs, enable capabilities, check quota | Background auto-renewal (milestone 5) |
| Re-sign IPA (local, produces `.app`) | Auto-download IPA updates from sources (phase 2) |
| Scan iPhone's RPPairing port | |
| **Built-in store**: 61 open-source IPAs bundled in the APK, one tap download → sign → install | Manifest does not auto-update; an APK update is required |

### Two reworks in 0.0.0

1. **Multi-server + auto select**: the previous version had one hand-filled address (and a wrong default), forcing an identity change. Now ported after `AnisetteServers.swift`: candidate order = last-success pick → same ADI store → lillq pool → macOS store → Windows store; rotate only on server failure with a 12-hour cooldown; the successful pick sticks for next time.
2. **Ticket**: `si_apple_signin` always supported `remember_session`; the UI previously didn't surface it. Now sign-in defaults to `remember=1`; the ticket lands in `<files>/signing/<sha256(email)>/developer_session.json` and is reused on re-sign; the UI shows "ticket saved, OTP-free for ~N hours".
3. **UI**: seven equal-width tabs replaced by the original three-section layout: Install (large card) / Tools (2-column large-icon tiles) / About.

### Key differences from the iOS upstream

1. **No loopback tunnel.** Upstream uses `LocalDevVPN` so the iPhone dials itself; Android is a real host, so it must go over USB or RSD, see `PORTING.md` §3.
2. **Auditable C ABI kept.** Only a JNI shell is added; Rust logic is untouched. `git diff rust-core` against upstream should stay nearly empty.
3. **JSON envelope replaces out-params.** Swift uses `char **` out-params; the Java side uniformly receives `{"code","summary","error","handle"}`.

### Compliance

The upstream license is **non-commercial + derivatives may only be distributed as source + changes must be marked**. This project is a personal/study port only: do not publish to stores, do not add ads, do not sell install services. Build only from official repos; never sign in with an Apple ID on any third-party "Android edition".

---

## 中文

**iPhone 侧载的安卓端工作站。** 从 [FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller) 移植：上游那套「不用电脑、在设备上签名安装」的 Rust 流水线原样复用到 Android，UI 换成 Material。

```
安卓 (host)                                 iPhone
┌──────────────────────────┐               ┌──────────────┐
│ 账号 → 开发证书            │               │              │
│ IPA → 重签 (rust-core)    │  RSD / USB    │  installation │
│ 证书 / App ID 权限管理     │ ───────────▶  │  _proxy      │
└──────────────────────────┘               └──────────────┘
```

> `versionName = 0.0.0`（`versionCode = 1`，留给之后升级）。**这个版本号是刻意的**：三段全零 = 零号原型。第一段 `0` 表示还没有一条端到端的真实安装跑通；等 RSD 隧道把签名包推进 iPhone、日志里出现 `Installed`，才升到 `0.0.1`；三段齐全（`1.0.0`）留给"续签 + 多设备 + 来源更新"全部落地之后。现在它只是**签名工作站**，不是成品商店。

### 目录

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

### 构建

```bash
# 1. Rust 侧（需要 NDK r23b，路径写死在 rust-core/.cargo/config.toml）
./scripts/build-rust-android.sh arm64-v8a

# 2. APK
echo "sdk.dir=$HOME/android-sdk" > local.properties
echo "cmake.dir=$HOME/android-sdk/cmake/3.18.1" >> local.properties
gradle :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

没有 Rust 静态库时也能编：CMake 会退回 `stubs.cpp`，App 能装能开，但每次调用都会明说 `rust-core not linked`。

### 现在到什么程度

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

### 0.0.0 里的两处返工（对照你的反馈）

1. **多服务器 + 自动选择**：上一版只有一个手填地址（还是个错的默认值），等于强制换身份。现在照 `AnisetteServers.swift` 移植：候选顺序 = 上次成功的 pick → 同 ADI 库 → lillq 池 → macOS 库 → Windows 库；服务器自身故障才轮换并记 12 小时冷却；成功后把 pick 写死，下次先试它。
2. **票据**：`si_apple_signin` 一直支持 `remember_session`，之前 UI 没把结果说清楚。现在登录时默认 `remember=1`，票据落在 `<files>/signing/<sha256(email)>/developer_session.json`，重新签名会自动复用它，界面上直接写「票据已保存，约 N 小时内免验证码」。
3. **UI**：从 7 个等宽 Tab 改成原版的三段式：安装（大卡片）/ 工具（2 列大图标瓷砖）/ 关于。

### 和 iOS 上游的关键差异

1. **没有回环隧道。** 上游靠 `LocalDevVPN` 让 iPhone 拨通自己；安卓是真主机，必须走 USB 或 RSD，见 `PORTING.md` §3。
2. **保留可审计的 C ABI。** 只加 JNI 壳，不动 Rust 逻辑，上游更新时 `git diff rust-core` 应该几乎为空。
3. **JSON 信封替代 out-param。** Swift 用 `char **` 出参，Java 侧统一收 `{"code","summary","error","handle"}`。

### 合规

上游许可是**非商业 + 衍生作品只能以源码分发 + 必须标注改动**。本项目仅作个人/学习用途移植，不要上架、不要接广告、不要卖安装服务。只从官方仓库构建，任何第三方"安卓版"都别登 Apple ID。

---

## 日本語

### SideDroid について

iPhone サイドロードのための Android 側ワークステーション。[FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller) を移植し、PC 不要で端末上で署名インストールする Rust パイプラインを Android で再利用、UI は Material で再実装。

### ビルド

```bash
# 1. Rust 側（NDK r23b 必須、パスは rust-core/.cargo/config.toml に固定）
./scripts/build-rust-android.sh arm64-v8a

# 2. APK
echo "sdk.dir=$HOME/android-sdk" > local.properties
echo "cmake.dir=$HOME/android-sdk/cmake/3.18.1" >> local.properties
gradle :app:assembleDebug
```

Rust 静的ライブラリがなくてもコンパイル可：CMake が `stubs.cpp` にフォールバック。インストール・起動はできるが、呼び出しごとに `rust-core not linked` と表示。

### 現状

| できる | まだできない |
|---|---|
| Apple ID ログイン（2FA、チーム選択） | 初回ペアリング（iOS/PC 側で実施） |
| **Wi-Fi インストール**：RPPairing → RSD → AFC ステージング → `installd` | デーモンなし USB 直結（NDK に libusb なし） |
| **USB インストール**：ローカル usbmuxd 接続 | コミュニティサーバ一覧の自動取得（内蔵スナップショット） |
| **JIT**：debug proxy `vAttach`、保活 | PID 不要 JIT（現状手動入力） |
| **Anisette 自動サーバ選択**：19+4 候補、リトライ、直近成功を保持 | サーバ一覧の自動取得（内蔵スナップショット） |
| **チケット再利用**：2 回目以降パスワード/OTP 不要 | 証明書ページはパスワード必須 |
| 開発証明書の一覧/失効/インポート/エクスポート | USB OTG 初回ペアリング（マイルストーン 4） |
| App ID 一覧・機能有効化・クォータ確認 | バックグラウンド自動更新（マイルストーン 5） |
| IPA 再署名（ローカル、`.app` 生成） | ソース IPA 更新の自動取得（フェーズ 2） |
| **内蔵ストア**：61 個のオープンソース IPA 同梱、ワンタップで DL→署名→インストール | マニフェスト自動更新なし（APK 更新が必要） |

### iOS 上流との主な違い

1. **ループバックトンネルなし**：上流は `LocalDevVPN` で iPhone が自己発信。Android は実ホストなので USB または RSD 経由（`PORTING.md` §3）。
2. **監査可能な C ABI を維持**：JNI 壳のみ追加、Rust ロジックは不変。
3. **JSON エンベロープで out-param を置換**：Java 側は `{"code","summary","error","handle"}` を受け取る。

### コンプライアンス

上流ライセンスは**非商用 + 派生作品はソース配布のみ + 変更必須表示**。個人/学習移植のみ。ストア公開・広告・有料インストールサービス禁止。公式リポジトリからのビルドのみ、第三者の「Android 版」に Apple ID を入力しないでください。

> 詳細な手順と表は「中文」セクションを参照してください。

---

## 한국어

### SideDroid 소개

iPhone 사이드로드를 위한 Android 워크스테이션입니다. [FrizzleM/SideInstaller](https://github.com/FrizzleM/SideInstaller)를 포팅해 PC 없이 기기에서 서명 설치하는 Rust 파이프라인을 Android에서 재사용하고, UI는 Material로 다시 구현했습니다.

### 빌드

```bash
# 1. Rust 측(NDK r23b 필요, 경로는 rust-core/.cargo/config.toml에 고정)
./scripts/build-rust-android.sh arm64-v8a

# 2. APK
echo "sdk.dir=$HOME/android-sdk" > local.properties
echo "cmake.dir=$HOME/android-sdk/cmake/3.18.1" >> local.properties
gradle :app:assembleDebug
```

Rust 정적 라이브러리가 없어도 컴파일 가능: CMake가 `stubs.cpp`로 폴백. 설치·실행은 되지만 호출마다 `rust-core not linked` 표시.

### 현재 상태

| 가능 | 아직 불가 |
|---|---|
| Apple ID 로그인(2FA, 팀 선택) | 첫 페어링(iOS/PC 측에서 진행) |
| **Wi-Fi 설치**: RPPairing → RSD → AFC 스테이징 → `installd` | 데몬 없이 USB 직결(NDK에 libusb 없음) |
| **USB 설치**: 로컬 usbmuxd 연결 | 커뮤니티 서버 목록 자동 조회(내장 스냅샷) |
| **JIT**: debug proxy `vAttach`, 유지 | PID 불필요 JIT(현재 수동 입력) |
| **Anisette 자동 서버 선택**: 19+4 후보, 재시도, 마지막 성공 유지 | 서버 목록 자동 조회(내장 스냅샷) |
| **티켓 재사용**: 두 번째 로그인부터 비밀번호/OTP 불필요 | 인증서 페이지는 비밀번호 필요 |
| 개발 인증서 목록/취소/가져오기/내보내기 | USB OTG 첫 페어링(마일스톤 4) |
| App ID 목록·기능 활성화·할당량 확인 | 백그라운드 자동 갱신(마일스톤 5) |
| IPA 재서명(로컬, `.app` 생성) | 소스 IPA 업데이트 자동 다운로드(2단계) |
| **내장 스토어**: 오픈소스 IPA 61개 내장, 원탭 DL→서명→설치 | 매니페스트 자동 갱신 없음(APK 갱신 필요) |

### iOS 업스트림과의 주요 차이

1. **루프백 터널 없음**: 업스트림은 `LocalDevVPN`으로 iPhone이 자기 발신. Android는 실제 호스트라 USB 또는 RSD 경유(`PORTING.md` §3).
2. **감사 가능한 C ABI 유지**: JNI 껍데기만 추가, Rust 로직 불변.
3. **JSON 봉투로 out-param 대체**: Java 측이 `{"code","summary","error","handle"}` 수신.

### 규정

업스트림 라이선스는 **비영리 + 2차 저작물 소스 배포만 + 변경 표시 필수**. 개인/학습 포팅만 사용. 스토어 등록·광고·유료 설치 서비스 금지. 공식 리포지토리에서만 빌드, 제3자 "Android판"에 Apple ID를 입력하지 마세요.

> 전체 절차와 표는 「中文」섹션을 참고하세요.
