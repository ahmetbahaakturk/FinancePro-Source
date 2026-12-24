"""Exercise Android's SMS receiver and selected-package notification listener on a test emulator."""

import argparse
import re
import shlex
import subprocess
import time
from pathlib import Path


PKG = "com.financepro.budget.personal.local"
LISTENER = f"{PKG}/com.finanstakip.app.notifications.BankNotificationListener"
RUNNER = f"{PKG}.test/androidx.test.runner.AndroidJUnitRunner"
TEST = "com.finanstakip.app.capture.PlatformCaptureTest"
MARKER = "cache/platform-capture-test-ready"
GRANT = "cache/platform-capture-test-grant"
SENDER = "555019825"
SMS = [
    "Kartinizla 150,00 TL harcama gerceklesti. Islem no DEMO-825.",
    "Kartinizla 175,00 TL odeme icin dogrulama kodunuz 643291. Islem no DEMO-OTP.",
    "Iadeniz hesabiniza yatirildi.",
    "Kartinizla 42,00 TL harcama gerceklesti. Islem no DEMO-826.",
]


def main(serial):
    adb = ["adb", "-s", serial]

    def call(*args, check=True):
        return subprocess.run(adb + list(args), check=check, capture_output=True, text=True, timeout=30)

    def shell(*args, check=True):
        return call("shell", shlex.join(args), check=check)

    if not re.fullmatch(r"emulator-[0-9]+", serial) or shell("getprop", "ro.kernel.qemu").stdout.strip() != "1":
        raise SystemExit("An Android test emulator is required")
    apk = Path(__file__).resolve().parents[3] / "app/build/outputs/apk"
    call("install", "-r", str(apk / "personal/debug/app-personal-debug.apk"))
    call("install", "-r", str(apk / "androidTest/personal/debug/app-personal-debug-androidTest.apk"))
    granted = "android.permission.RECEIVE_SMS: granted=true" in shell("dumpsys", "package", PKG).stdout
    listeners = shell("settings", "get", "secure", "enabled_notification_listeners").stdout.strip().split(":")
    if any(not shell("run-as", PKG, "test", "-e", name, check=False).returncode for name in [MARKER, GRANT]):
        raise SystemExit("A previous capture test marker is still present")
    try:
        if not granted:
            shell("pm", "grant", PKG, "android.permission.RECEIVE_SMS")
        if LISTENER in listeners:
            shell("cmd", "notification", "disallow_listener", LISTENER)
        args = ["am", "instrument", "-w", "-e", "class", TEST, "-e", "live_os_roundtrip", "true", RUNNER]
        with subprocess.Popen(adb + ["shell", shlex.join(args)], stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, text=True) as test:
            deadline = time.monotonic() + 35
            listener_granted = False
            while time.monotonic() < deadline and test.poll() is None:
                if not listener_granted and not shell("run-as", PKG, "test", "-e", GRANT, check=False).returncode:
                    # Starting instrumentation force-stops registered services. Grant after its process is active.
                    shell("cmd", "notification", "allow_listener", LISTENER)
                    listener_granted = True
                if shell("run-as", PKG, "test", "-e", MARKER, check=False).returncode == 0:
                    break
                time.sleep(0.3)
            else:
                print(test.communicate(timeout=50)[0])
                raise SystemExit("Capture fixture did not become ready")
            for body in SMS:
                result = call("emu", "sms", "send", SENDER, body)
                if "OK" not in result.stdout:
                    raise SystemExit("Emulator modem did not accept a fixture SMS")
                time.sleep(1)
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                if "app=ProcessRecord" in shell("dumpsys", "activity", "services", LISTENER).stdout:
                    break
                time.sleep(0.3)
            shell("cmd", "notification", "post", "-t", "Demo Bank", "financepro-capture-fixture",
                  "Kartinizla 99,00 TL harcama gerceklesti. Islem no DEMO-827.")
            result = test.communicate(timeout=55)[0]
            print(result)
            if test.returncode or "OK (1 test)" not in result:
                raise SystemExit("Capture instrumentation failed")
    finally:
        shell("cmd", "notification", "allow_listener" if LISTENER in listeners else "disallow_listener", LISTENER, check=False)
        if not granted:
            shell("pm", "revoke", PKG, "android.permission.RECEIVE_SMS", check=False)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("emulator", help="Serial of a dedicated, idle Android emulator")
    main(parser.parse_args().emulator)
