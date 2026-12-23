#!/usr/bin/env bash
set -euo pipefail

PKG="${1:-vn.dormant.app.debug}"
SERVICE="${PKG}/vn.dormant.app.service.FrostifyAccessibilityService"

echo "==> [1/4] Kiểm tra kết nối USB ADB..."
adb start-server >/dev/null
DEVICES="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"

if [[ -z "${DEVICES}" ]]; then
  echo "❌ Chưa tìm thấy điện thoại ở trạng thái 'device'."
  echo "   - Hãy cắm cáp USB truyền dữ liệu, bật 'Gỡ lỗi qua USB' (USB Debugging) trên điện thoại."
  echo "   - Nếu dùng Linux trên ChromeOS (Crostini): Bật chuyển tiếp cổng USB điện thoại vào Linux."
  echo "   - Chấp nhận hộp thoại 'Cho phép gỡ lỗi USB?' trên màn hình điện thoại."
  exit 1
fi

SERIAL="$(echo "${DEVICES}" | head -n1)"
echo "✅ Đã kết nối thiết bị: ${SERIAL}"

echo "==> [2/4] Cấp quyền Thống kê sử dụng (Usage Access) cho ${PKG}..."
adb -s "${SERIAL}" shell appops set "${PKG}" GET_USAGE_STATS allow || true

echo "==> [3/4] Kích hoạt Trợ lý Trợ năng (giữ nguyên các dịch vụ trợ năng khác đang bật)..."
CURRENT_A11Y="$(adb -s "${SERIAL}" shell settings get secure enabled_accessibility_services | tr -d '\r')"
if [[ "${CURRENT_A11Y}" == "null" || -z "${CURRENT_A11Y}" ]]; then
  NEW_A11Y="${SERVICE}"
elif [[ ":${CURRENT_A11Y}:" == *":${SERVICE}:"* ]]; then
  NEW_A11Y="${CURRENT_A11Y}"
else
  NEW_A11Y="${CURRENT_A11Y}:${SERVICE}"
fi

adb -s "${SERIAL}" shell settings put secure enabled_accessibility_services "${NEW_A11Y}"
adb -s "${SERIAL}" shell settings put secure accessibility_enabled 1
echo "✅ Đã bật Trợ lý Trợ năng cho ${PKG} (bỏ qua luôn bước Mở khóa hạn chế Android 13-15+)."

echo "==> [4/4] Kiểm tra & khởi động nhanh Shizuku (nếu máy có cài Shizuku)..."
if adb -s "${SERIAL}" shell pm path moe.shizuku.privileged.api >/dev/null 2>&1; then
  adb -s "${SERIAL}" shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh || true
  echo "⚡ Đã kích hoạt dịch vụ Shizuku qua USB ADB!"
else
  echo "ℹ️ Máy chưa cài Shizuku — ứng dụng sẽ chạy mượt bằng Trợ lý Trợ năng mặc định."
fi

echo "🎉 Hoàn tất thiết lập qua USB ADB!"
