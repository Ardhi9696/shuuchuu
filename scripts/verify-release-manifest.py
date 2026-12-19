#!/usr/bin/env python3
"""TC-PV-05: periksa merged manifest release Shuuchuu.

Gagal (exit 1) bila izin terlarang v1.0 muncul sebagai uses-permission
nyata, atau bila ada izin di luar daftar yang didokumentasikan di
docs/QA-MATRIX.md. Pemakaian: verify-release-manifest.py <AndroidManifest.xml>
"""
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}name"

FORBIDDEN = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.QUERY_ALL_PACKAGES",
    "android.permission.BIND_ACCESSIBILITY_SERVICE",
    "android.permission.BIND_DEVICE_ADMIN",
    "android.permission.READ_SMS",
    "android.permission.RECEIVE_SMS",
    "android.permission.READ_CALL_LOG",
    "android.permission.READ_CONTACTS",
    "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
}

# Izin yang sengaja dideklarasikan aplikasi (manifest M3) + izin yang
# dibawa library AndroidX dan diterima sadar:
# - WAKE_LOCK: WorkManager menjalankan worker rollup harian.
# - *.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION: proteksi receiver
#   dinamis AndroidX (bukan izin sistem).
# - DUMP: profileinstaller AndroidX (signature-level, untuk instalasi
#   baseline profile via shell; tidak memberi akses data user).
ALLOWED = {
    "android.permission.VIBRATE",
    "android.permission.PACKAGE_USAGE_STATS",
    "android.permission.SYSTEM_ALERT_WINDOW",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.POST_PROMOTED_NOTIFICATIONS",
    "android.permission.SCHEDULE_EXACT_ALARM",
    "android.permission.RECEIVE_BOOT_COMPLETED",
    "android.permission.ACCESS_NOTIFICATION_POLICY",
    "android.permission.READ_PHONE_STATE",
    "android.permission.WAKE_LOCK",
    "android.permission.DUMP",
}


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: verify-release-manifest.py <merged AndroidManifest.xml>")
        return 2
    root = ET.parse(sys.argv[1]).getroot()
    permissions = []
    for element in root.iter():
        if element.tag.rsplit("}", 1)[-1] in ("uses-permission", "uses-permission-sdk-23"):
            name = element.get(ANDROID)
            if name:
                permissions.append(name)
    print("Izin di merged manifest release:")
    for name in sorted(set(permissions)):
        print(f"  {name}")
    problems = []
    for name in sorted(set(permissions)):
        if name in FORBIDDEN:
            problems.append(f"izin terlarang hadir: {name}")
        elif name not in ALLOWED and not name.endswith(
            ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        ):
            problems.append(f"izin tidak terdokumentasi: {name}")
    # Komponen terlarang tidak boleh ada sebagai service/receiver.
    text = ET.tostring(root, encoding="unicode")
    for token in (
        "android.accessibilityservice.AccessibilityService",
        "android.app.device_admin",
    ):
        if token in text:
            problems.append(f"komponen terlarang hadir: {token}")
    if problems:
        print("TC-PV-05 GAGAL:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print("TC-PV-05 lulus: merged manifest release bersih.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
