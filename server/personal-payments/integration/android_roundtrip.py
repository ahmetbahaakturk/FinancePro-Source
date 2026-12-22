"""Exercise the Android client against the Go binary and an isolated PostgreSQL 17 database."""

import base64
import hashlib
import hmac
import http.client
import json
import os
from pathlib import Path
import secrets
import socket
import ssl
import subprocess
import sys
import tempfile
import threading
import time
import uuid
from contextlib import ExitStack
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.request import urlopen


PROJECT = Path(__file__).resolve().parents[1]


def run(*args, env=None):
    return subprocess.run(args, env=env, cwd=PROJECT, capture_output=True, text=True, check=True).stdout.strip()


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def start_server(stack, handler, tls=None):
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    if tls:
        server.socket = tls.wrap_socket(server.socket, server_side=True)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    stack.callback(server.server_close)
    stack.callback(server.shutdown)
    return server.server_port


class SilentHandler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass


def local_auth(stack, recent_google=False):
    owner = str(uuid.uuid4())

    class Auth(SilentHandler):
        def do_GET(self):
            if self.path != "/user" or self.headers.get("Authorization") != "Bearer " + token:
                self.send_error(401)
                return
            body = json.dumps({
                "id": owner, "email": "owner@example.invalid",
                "app_metadata": {"provider": "google"}, "email_confirmed_at": "2026-01-01T00:00:00Z",
            }).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(body)

    issuer = f"http://127.0.0.1:{start_server(stack, Auth)}"

    def encode(raw):
        return base64.urlsafe_b64encode(raw).rstrip(b"=")

    claims = {"sub": owner, "iss": issuer, "aud": "authenticated", "role": "authenticated",
              "financepro_owner": True, "exp": int(time.time()) + 600}
    if recent_google:
        claims["amr"] = [{"method": "oauth", "timestamp": int(time.time())}]
    signed = b".".join(encode(json.dumps(part).encode()) for part in ({"alg": "HS256"}, claims))
    token = (signed + b"." + encode(hmac.digest(secrets.token_bytes(32), signed, hashlib.sha256))).decode()
    return issuer, token


def tls_gateway(stack, directory, api_port, exercise_backup=False):
    key, cert = directory / "key.pem", directory / "cert.pem"
    run("openssl", "req", "-x509", "-newkey", "rsa:2048", "-noenc", "-days", "1", "-subj", "/CN=localhost",
        "-addext", "subjectAltName=DNS:localhost", "-keyout", str(key), "-out", str(cert))
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.load_cert_chain(cert, key)
    delivery = {"lost_ack": False, "stale": False, "head_ack": False, "recover_ack": False}

    class Gateway(SilentHandler):
        def forward(self):
            if not self.path.startswith("/v1/"):
                self.send_error(404)
                return
            upstream = http.client.HTTPConnection("127.0.0.1", api_port, timeout=12)
            try:
                length = int(self.headers.get("Content-Length", "0"))
                if not 0 <= length <= (1 << 20 if exercise_backup else 4096):
                    self.send_error(413)
                    return
                headers = {k: self.headers[k] for k in
                           ("Authorization", "X-Installation-ID", "X-Installation-Secret", "Content-Type")
                           if k in self.headers}
                body = self.rfile.read(length)
                upstream.request(self.command, self.path[3:], body, headers)
                response = upstream.getresponse()
                payload = response.read()
                status = response.status
                if exercise_backup and self.command == "PUT" and 200 <= status < 300:
                    missed = {"/v1/backup/head": "head_ack", "/v1/backup/recover": "recover_ack"}.get(self.path)
                    if missed and not delivery[missed]:
                        delivery[missed] = True
                        status, payload = 503, b'{"error":"temporarily_unavailable"}'
                if "/receipts/" in self.path and 200 <= status < 300:
                    receipt = json.loads(body)["status"]
                    if receipt == "stale":
                        delivery["stale"] = True
                    if receipt == "applied" and not delivery["lost_ack"]:
                        # PostgreSQL accepted the receipt. Simulate a gateway failure
                        # before the device learns that the server committed it.
                        delivery["lost_ack"] = True
                        status, payload = 503, b'{"error":"temporarily_unavailable"}'
                self.send_response(status)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)
            finally:
                upstream.close()

        do_GET = forward
        do_HEAD = forward
        do_PUT = forward

    port = start_server(stack, Gateway, tls)
    ca = base64.b64encode(ssl.PEM_cert_to_DER_cert(cert.read_text())).decode()
    return port, ca, delivery


def postgres(stack):
    name = "financepro-roundtrip-" + uuid.uuid4().hex[:12]
    password = secrets.token_urlsafe(32)
    run("docker", "run", "-d", "--rm", "--name", name, "--tmpfs", "/var/lib/postgresql/data",
        "-p", "127.0.0.1::5432", "-e", "POSTGRES_PASSWORD", "postgres:17.11",
        env={**os.environ, "POSTGRES_PASSWORD": password})
    stack.callback(run, "docker", "stop", "-t", "1", name)
    for _ in range(90):
        check = subprocess.run(["docker", "exec", name, "pg_isready", "-h", "127.0.0.1"],
                               capture_output=True)
        if check.returncode == 0:
            break
        time.sleep(0.5)
    else:
        raise RuntimeError("Test PostgreSQL did not start")
    run("docker", "exec", name, "psql", "-U", "postgres", "-v", "ON_ERROR_STOP=1", "-c", "CREATE SCHEMA financepro")
    port = run("docker", "port", name, "5432/tcp").split(":")[-1]
    return f"postgres://postgres:{password}@127.0.0.1:{port}/postgres?sslmode=disable"


def exercise_reinstall(stack, serial, port, ca, token, delivery):
    # Use a new Android user so uninstalling the fixture cannot remove the emulator owner's data.
    def adb(*args):
        return run("adb", "-s", serial, *args)

    result = adb("shell", "pm", "create-user", "FinancePro-" + uuid.uuid4().hex[:8])
    user = result.split()[-1]
    if not result.startswith("Success:") or not user.isdigit() or int(user) <= 0:
        raise RuntimeError("Could not create a disposable Android user")
    stack.callback(adb, "shell", "pm", "remove-user", user)
    adb("shell", "am", "start-user", "-w", user)
    folder = PROJECT.parents[1] / "app/build/outputs/apk"
    apk = str(folder / "personal/debug/app-personal-debug.apk")
    test_apk = str(folder / "androidTest/personal/debug/app-personal-debug-androidTest.apk")
    package = "com.financepro.budget.personal"

    def install():
        for path in (apk, test_apk):
            if "Success" not in adb("install", "-r", "-t", "--user", user, path):
                raise RuntimeError("Could not install the fixture APK")

    def instrument(method):
        output = adb("shell", "am", "instrument", "--user", user, "-w", "-e", "class",
                     "com.finanstakip.app.backup.BackupReinstallTest#" + method, "-e", "backupEndpoint",
                     f"https://localhost:{port}/v1", "-e", "sampleToken", token, "-e", "sampleCa", ca,
                     package + ".test/androidx.test.runner.AndroidJUnitRunner")
        if "OK (1 test)" not in output:
            print(output.replace(token, "[local test token]"))
            raise RuntimeError(f"Android backup fixture failed at {method}")

    install()
    instrument("uploadBeforeUninstall")
    instrument("reconnectAfterProcessRestart")
    for target in (package + ".test", package):
        if "Success" not in adb("shell", "pm", "uninstall", "--user", user, target):
            raise RuntimeError("Could not remove the disposable user's fixture app")
    install()
    instrument("restoreAfterUninstall")
    instrument("divergentChangesRequireAChoice")
    if not delivery["head_ack"] or not delivery["recover_ack"]:
        raise RuntimeError("Expected interrupted backup and recovery responses")
    print("Automatic edit, reconnect, lost responses, uninstall/reinstall, file recovery and conflict checks passed.")


def main(serial, mode):
    manual = mode == "--manual"
    backup = mode == "--backup-reinstall"
    if not serial.startswith("emulator-") or run("adb", "-s", serial, "get-state") != "device":
        raise ValueError("Select a running test emulator")
    with tempfile.TemporaryDirectory(prefix="financepro-roundtrip-") as tmp, ExitStack() as stack:
        directory = Path(tmp)
        binary = directory / ("payments.exe" if os.name == "nt" else "payments")
        run("go", "build", "-o", str(binary), ".")
        db = postgres(stack)
        issuer, token = local_auth(stack, recent_google=backup)
        api_port = free_port()
        env = {**os.environ, "DATABASE_URL": db, "AUTH_ISSUER": issuer, "AUTH_USER_URL": issuer + "/user",
               "FINANCEPRO_PERSONAL_OWNER_EMAIL": "owner@example.invalid", "FINANCEPRO_OPENAI_OWNER_ID": "",
               "ALLOW_LOOPBACK_TEST_AUTH": "1", "LISTEN_ADDR": f"127.0.0.1:{api_port}", "OPENAI_API_KEY": "",
               "FINANCEPRO_BACKUP_KEY": base64.b64encode(secrets.token_bytes(32)).decode() if backup else ""}
        run(str(binary), "migrate", env=env)
        service = subprocess.Popen([str(binary)], env=env)
        stack.callback(service.wait)
        stack.callback(service.terminate)
        for _ in range(40):
            try:
                with urlopen(f"http://127.0.0.1:{api_port}/readyz", timeout=1) as response:
                    if response.status == 200:
                        break
            except OSError:
                time.sleep(0.2)
        else:
            raise RuntimeError("Go payment service did not become ready")

        port, ca, delivery = tls_gateway(stack, directory, api_port, exercise_backup=backup)
        socket_name = f"tcp:{port}"
        run("adb", "-s", serial, "reverse", "--no-rebind", socket_name, socket_name)
        stack.callback(run, "adb", "-s", serial, "reverse", "--remove", socket_name)
        if backup:
            exercise_reinstall(stack, serial, port, ca, token, delivery)
            return
        test_class = "com.finanstakip.app.rehearsal.SampleTransportTest#goRoundTrip"
        output = run("adb", "-s", serial, "shell", "am", "instrument", "-w", "-e", "class", test_class,
                     "-e", "sampleBaseUrl", f"https://localhost:{port}/v1", "-e", "sampleCa", ca,
                     "-e", "sampleToken", token, "-e", "sampleLoseAckOnce", "true",
                     "-e", "sampleManualRace", str(manual).lower(),
                     "com.financepro.budget.personal.test/androidx.test.runner.AndroidJUnitRunner")
        if "OK (1 test)" not in output:
            print(output.replace(token, "[local test token]"))
            raise RuntimeError("Android payment round trip failed")
        if not delivery["lost_ack"] or delivery["stale"] != manual:
            raise RuntimeError("Expected payment receipt transitions were not observed")
        print(f"Android HTTPS -> Go -> PostgreSQL -> SQLite passed (lost ACK, manual entry={manual}).")


if __name__ == "__main__":
    if len(sys.argv) not in (2, 3) or len(sys.argv) == 3 and sys.argv[2] not in ("--manual", "--backup-reinstall"):
        raise SystemExit("Usage: python integration/android_roundtrip.py emulator-PORT [--manual | --backup-reinstall]")
    try:
        main(sys.argv[1], sys.argv[2] if len(sys.argv) == 3 else "")
    except subprocess.CalledProcessError as error:
        # Some command arguments carry a temporary test token. Avoid printing the command.
        raise SystemExit(f"{Path(str(error.cmd[0])).name} failed (exit {error.returncode})") from None
