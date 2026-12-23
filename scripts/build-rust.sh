#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_DIR="${ROOT_DIR}/rust-core"
JNI_OUT_DIR="${ROOT_DIR}/app/src/main/jniLibs"

echo "==> [1/3] Kiểm tra & cài đặt Rust Android targets..."
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android

if ! command -v cargo-ndk >/dev/null 2>&1; then
  echo "==> Cài đặt cargo-ndk..."
  cargo install cargo-ndk
fi

echo "==> [2/3] Chạy kiểm thử đơn vị (Unit Tests) cho nhân Rust..."
(cd "${RUST_DIR}" && cargo test)

echo "==> [3/3] Biên dịch libfrostify_core.so (hỗ trợ trang nhớ 16KB cho Android 15+)..."
mkdir -p "${JNI_OUT_DIR}"
(
  cd "${RUST_DIR}"
  RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" \
    cargo ndk \
    -t arm64-v8a \
    -t armeabi-v7a \
    -t x86_64 \
    -o "${JNI_OUT_DIR}" \
    build --release
)

echo "==> Hoàn tất! Thư viện JNI đã sẵn sàng tại: ${JNI_OUT_DIR}"
