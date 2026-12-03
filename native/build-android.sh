#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 1 || "$1" != /* ]]; then echo "Usage: $0 ABSOLUTE_OUTPUT_ROOT" >&2; exit 2; fi
out="${1%/}"
[[ -n "$out" ]] || { echo 'Output root must not be /' >&2; exit 2; }
script_dir="$(cd "$(dirname "$0")" && pwd -P)"
source_repo="${MNGA_SOURCE:-$(cd "$script_dir/../.." && pwd -P)/MNGA}"
commit=f65afa9e478c3a71bbd49b8d49b26d9d6307d0cc
[[ "$(git -C "$source_repo" rev-parse "$commit^{commit}")" == "$(git -C "$source_repo" rev-parse HEAD)" ]] || { echo "MNGA_SOURCE HEAD must be $commit" >&2; exit 1; }
protoc="${PROTOC:-$(command -v protoc || true)}"
[[ -x "$protoc" ]] && [[ "$("$protoc" --version)" == 'libprotoc 29.3' ]] || { echo 'Set PROTOC to protoc 29.3 (libprotoc 29.3)' >&2; exit 1; }
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
ndk="${ANDROID_NDK_HOME:-$sdk/ndk/27.2.12479018}"
[[ -f "$ndk/source.properties" ]] && grep -q 'Pkg.Revision = 27.2.12479018' "$ndk/source.properties" || { echo 'Android NDK 27.2.12479018 required; set ANDROID_NDK_HOME' >&2; exit 1; }
case "$(uname -s)" in Darwin) host=darwin-x86_64;; Linux) host=linux-x86_64;; *) echo 'Unsupported host' >&2; exit 1;; esac
bin="$ndk/toolchains/llvm/prebuilt/$host/bin"
[[ -x "$bin/aarch64-linux-android26-clang" ]] || { echo 'NDK toolchain not found' >&2; exit 1; }
rustup toolchain list | grep -q '^1\.92' || { echo 'Install Rust 1.92: rustup toolchain install 1.92 --profile minimal --target aarch64-linux-android' >&2; exit 1; }
rustup target list --toolchain 1.92 --installed | grep -qx aarch64-linux-android || { echo 'Install Android target: rustup target add --toolchain 1.92 aarch64-linux-android' >&2; exit 1; }
mkdir -p "$out" "$out/.build"
tmp="$(mktemp -d "${TMPDIR:-/tmp}/mnga-android.XXXXXXXX")"
trap 'rm -rf "$tmp"' EXIT
git -C "$source_repo" archive "$commit" | tar -x -C "$tmp"
git -C "$tmp" apply "$script_dir/android.patch"
git -C "$tmp" apply "$script_dir/jni-safety.patch"
git -C "$tmp" apply "$script_dir/android-error-privacy.patch"
git -C "$tmp" apply "$script_dir/topic-preview.patch"
mkdir -p "$tmp/tools" "$tmp/java" "$tmp/jniLibs/arm64-v8a"
ln -s "$protoc" "$tmp/tools/protoc"
"$protoc" --java_out=lite:"$tmp/java" -I "$tmp/protos" "$tmp/protos/Service.proto" "$tmp/protos/DataModel.proto"
export PATH="$tmp/tools:$PATH"
export CARGO_TARGET_DIR="$out/.build/target"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$bin/aarch64-linux-android26-clang"
export CC_aarch64_linux_android="$bin/aarch64-linux-android26-clang"
export AR_aarch64_linux_android="$bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS='-C link-arg=-Wl,-z,max-page-size=16384'
touch "$tmp/logic/protos/build.rs"
(cd "$tmp" && cargo +1.92 build --release --locked --target aarch64-linux-android -p logic)
"$bin/llvm-strip" --strip-unneeded -o "$tmp/jniLibs/arm64-v8a/liblogic.so" "$CARGO_TARGET_DIR/aarch64-linux-android/release/liblogic.so"
rm -rf "$out/java" "$out/jniLibs"
mv "$tmp/java" "$out/java"
mv "$tmp/jniLibs" "$out/jniLibs"
echo "Built $out/java and $out/jniLibs/arm64-v8a/liblogic.so"
