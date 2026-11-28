#!/bin/bash
# Cross-compiles rust-core for Android and drops the staticlib where CMake looks for it.
#
# usage: ./scripts/build-rust-android.sh [abi...]      (default: arm64-v8a x86_64)
#
# Prereqs: rustup + the Android targets, NDK at $ANDROID_NDK_HOME (r23b is what was
# used here), cmake on PATH for aws-lc's build script.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-$HOME/android-ndk-r23b}"
TOOL="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
API="${API:-21}"

export PATH="$HOME/.cargo/bin:$PATH"
export CC_aarch64_linux_android="$TOOL/aarch64-linux-android${API}-clang"
export AR_aarch64_linux_android="$TOOL/llvm-ar"
export CC_x86_64_linux_android="$TOOL/x86_64-linux-android${API}-clang"
export AR_x86_64_linux_android="$TOOL/llvm-ar"
export CC_armv7_linux_androideabi="$TOOL/armv7a-linux-androideabi${API}-clang"
export AR_armv7_linux_androideabi="$TOOL/llvm-ar"

ABIS=("$@")
if [ ${#ABIS[@]} -eq 0 ]; then
  ABIS=(arm64-v8a x86_64)
fi

rustup target add aarch64-linux-android x86_64-linux-android >/dev/null

cd "$ROOT/rust-core"
for abi in "${ABIS[@]}"; do
  case "$abi" in
    arm64-v8a) target=aarch64-linux-android ;;
    x86_64) target=x86_64-linux-android ;;
    armeabi-v7a) target=armv7-linux-androideabi ;;
    *) echo "unknown abi: $abi" >&2; exit 1 ;;
  esac
  echo "==> $abi ($target)"
  cargo build --release --target "$target"
  ls -lh "target/$target/release/libsideinstaller_ffi.a"
done

echo "==> done; rebuild the APK with: gradle :app:assembleDebug"
