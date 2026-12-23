"""Launch this checkout's Windows demo. No system service or user database is modified."""

import argparse
import json
import msvcrt
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import sys
import time
import urllib.request
import webbrowser
from contextlib import contextmanager

try:
    import psutil
except ImportError:
    sys.exit("Missing psutil. Run: python -m pip install psutil")

ROOT = Path(__file__).resolve().parents[1]
CONFIG = ROOT / "local-launch.json"
settings = json.loads(CONFIG.read_text(encoding="utf-8-sig")) if CONFIG.exists() else {}
DATA = (ROOT / settings.get("data_dir", ".local-demo")).resolve()
HOST = "127.0.0.1"
APP = "picture"
DATABASE = "yx_picture"
BACKEND = ROOT / "backend"
API_PORT, WEB_PORT = 8123, 5173
MYSQL_PORT = int(settings.get("mysql_port", 13307))
PORTS = {"picture-web": WEB_PORT, "picture": API_PORT, "db": MYSQL_PORT}
SERVICES = ["picture-web", "picture"]
WEB_URL = f"http://{HOST}:{WEB_PORT}/"


@contextmanager
def startup_lock():
    # Serialize setup/shutdown when two shortcuts use the same data directory.
    DATA.mkdir(parents=True, exist_ok=True)
    with (DATA / "launcher.lock").open("a+b") as lock:
        deadline = time.monotonic() + 900
        waiting = False
        while True:
            lock.seek(0)
            try:
                msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
                break
            except OSError:
                if not waiting:
                    print("Waiting for the shared demo environment...")
                    waiting = True
                if time.monotonic() >= deadline:
                    raise RuntimeError("Another launch is still in progress.")
                time.sleep(0.4)
        try:
            yield
        finally:
            lock.seek(0)
            msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)


def owner(label):
    record = DATA / f"{label}.pid"
    if not record.exists():
        return None
    pid, created = record.read_text().split()
    try:
        proc = psutil.Process(int(pid))
        if proc.create_time() == float(created):
            return proc
    except psutil.NoSuchProcess:
        pass
    return None


def check_ports(labels):
    # Maven and MySQL can delegate the listening socket to a child process.
    listeners = psutil.net_connections("tcp")
    for label in labels:
        port = PORTS[label]
        pids = {
            c.pid
            for c in listeners
            if c.status == psutil.CONN_LISTEN
            and c.laddr.port == port
            and c.laddr.ip in (HOST, "0.0.0.0", "::")
        }
        if pids:
            proc = owner(label)
            if not proc or not pids.issubset(
                {proc.pid, *(child.pid for child in proc.children(recursive=True))}
            ):
                raise RuntimeError(
                    f"{label}: port {port} is in use by a different program."
                )


def start(label, folder, args, **env):
    if owner(label):
        print(f"Reusing {label} ({PORTS[label]})")
        return
    print(f"Starting {label} ({PORTS[label]})")
    with (DATA / f"{label}.log").open("wb") as log:
        process = subprocess.Popen(
            args,
            cwd=folder,
            env={**os.environ, **env},
            stdin=subprocess.DEVNULL,
            stdout=log,
            stderr=subprocess.STDOUT,
            creationflags=subprocess.CREATE_NO_WINDOW,
        )
    created = psutil.Process(process.pid).create_time()
    (DATA / f"{label}.pid").write_text(f"{process.pid} {created}")


def wait_ready(label, timeout=180):
    deadline = time.monotonic() + timeout
    while owner(label) and time.monotonic() < deadline:
        try:
            with socket.create_connection((HOST, PORTS[label]), 0.5):
                return
        except OSError:
            time.sleep(0.5)
    raise RuntimeError(f"{label} did not start. Check {DATA / (label + '.log')}")


def mysql_client(tool, *args, sql=None, password=None):
    env = dict(os.environ)
    env.pop("MYSQL_PWD", None)
    if password:
        env["MYSQL_PWD"] = password
    return subprocess.run(
        [tool, "--no-defaults", f"-h{HOST}", f"-P{MYSQL_PORT}", "-uroot", *args],
        input=sql.encode("utf-8") if sql else None,
        env=env,
        check=True,
    )


def database():
    directory = DATA / "mysql"
    key = DATA / "mysql.key"
    if not directory.exists():
        print("Initializing the demo database...")
        subprocess.run(
            [
                "mysqld",
                "--no-defaults",
                "--initialize-insecure",
                f"--datadir={directory}",
            ],
            check=True,
        )
    if not key.exists():
        if (DATA / "ready").exists():
            raise RuntimeError(f"Restore the original password file: {key}")
        key.write_text(secrets.token_hex(20))
    password = key.read_text().strip()
    start(
        "db",
        DATA,
        [
            "mysqld",
            "--no-defaults",
            f"--datadir={directory}",
            f"--bind-address={HOST}",
            f"--port={MYSQL_PORT}",
            "--mysqlx=OFF",
            "--console",
        ],
    )
    wait_ready("db", 60)
    check_ports(["db"])
    if not (DATA / "ready").exists():
        if len(password) != 40 or not all(c in "0123456789abcdef" for c in password):
            raise RuntimeError("Invalid demo password file.")
        mysql_client(
            "mysql", sql=f"ALTER USER 'root'@'localhost' IDENTIFIED BY '{password}';"
        )
        (DATA / "ready").touch()
    marker = DATA / DATABASE
    if not marker.exists():
        sql = (BACKEND / "sql/create_table.sql").read_text(encoding="utf-8-sig")
        mysql_client(
            "mysql",
            "--default-character-set=utf8mb4",
            password=password,
            sql=f"CREATE DATABASE IF NOT EXISTS {DATABASE} CHARACTER SET utf8mb4; USE {DATABASE};\n{sql}",
        )
        marker.touch()
    return password


def java_environment():
    candidates = [
        Path(os.environ.get("JAVA_HOME", "")),
        *Path("C:/Program Files/Java").glob("jdk-21*"),
    ]
    for home in candidates:
        if (home / "release").is_file() and 'JAVA_VERSION="21' in (
            home / "release"
        ).read_text():
            return {
                "JAVA_HOME": str(home),
                "PATH": str(home / "bin") + os.pathsep + os.environ["PATH"],
            }
    raise RuntimeError("Set JAVA_HOME to JDK 21.")


def maven():
    exe = shutil.which("mvn.cmd")
    if not exe:
        cached = Path.home() / ".m2/wrapper/dists"
        exe = next(cached.glob("apache-maven-3.9*/*/bin/mvn.cmd"), None)
    if not exe and (BACKEND / "mvnw.cmd").is_file():
        exe = BACKEND / "mvnw.cmd"
    if not exe:
        raise RuntimeError("Maven 3.9 is required. Add mvn.cmd to PATH.")
    return str(exe)


def ensure_frontend(web):
    # npm may unpack vite.js long before it finishes installing the other packages.
    modules = web / "node_modules"
    installed = modules / ".package-lock.json"
    required = ("vite/bin/vite.js", "vue/package.json", "ant-design-vue/package.json")
    if (
        installed.is_file()
        and installed.stat().st_mtime_ns >= (web / "package-lock.json").stat().st_mtime_ns
        and all((modules / path).is_file() for path in required)
    ):
        return
    if owner(APP + "-web"):
        raise RuntimeError("Frontend dependencies changed. Stop the project before restarting.")
    print("Installing frontend dependencies (npm ci). This can take several minutes...")
    subprocess.run(["npm.cmd", "ci"], cwd=web, check=True)


def start_services():
    check_ports(PORTS)
    web = ROOT / "frontend"
    java = java_environment()
    mvn = maven()
    ensure_frontend(web)
    password = database()
    url = (
        f"jdbc:mysql://{HOST}:{MYSQL_PORT}/{DATABASE}?useUnicode=true&characterEncoding=utf8"
        "&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"
    )
    props = {"DB_URL": url, "DB_USERNAME": "root", "DB_PASSWORD": password}
    frontend_env = {"VITE_API_ORIGIN": WEB_URL.rstrip("/")}
    start(
        APP,
        BACKEND,
        [mvn, "-B", "-Dspring-boot.run.jvmArguments=-Djava.net.useSystemProxies=true", "spring-boot:run"],
        **java,
        **props,
        SERVER_ADDRESS=HOST,
        SERVER_PORT=str(API_PORT),
    )
    start(
        APP + "-web",
        web,
        [
            "node",
            "node_modules/vite/bin/vite.js",
            "--host",
            HOST,
            "--port",
            str(WEB_PORT),
            "--strictPort",
        ],
        **frontend_env,
    )
    print("Checking services. The first start can take a few minutes...")
    for label in SERVICES:
        wait_ready(label)
    check_ports(PORTS)


def stop():
    targets = [name for name in SERVICES if owner(name)]
    # Respect the other client when the local configuration shares MySQL.
    if owner("db") and not any(
        owner(name) for name in settings.get("shared_backends", []) if name != APP
    ):
        targets.append("db")
    check_ports(targets)
    for label in targets:
        proc = owner(label)
        if proc is None:
            continue
        if label == "db":
            mysql_client(
                "mysqladmin",
                "shutdown",
                password=(DATA / "mysql.key").read_text().strip(),
            )
        else:
            for child in reversed(proc.children(recursive=True)):
                try:
                    child.terminate()
                except psutil.NoSuchProcess:
                    pass
            if proc.is_running():
                proc.terminate()
        proc.wait(30)
        print(f"Stopped {label}")
    if owner("db"):
        print("Shared MySQL remains available to the other project.")


def check_site():
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    for path in ("", "api/health"):
        with client.open(WEB_URL + path, timeout=20) as response:
            if response.status != 200 or (
                path and json.load(response).get("code") != 0
            ):
                raise RuntimeError(f"Failed to check {WEB_URL}{path}")
    print(f"Ready: {WEB_URL}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", nargs="?", choices=["start", "stop"], default="start")
    parser.add_argument(
        "--no-open", action="store_true", help="Start without opening the browser"
    )
    args = parser.parse_args()
    with startup_lock():
        if args.action == "stop":
            stop()
            return
        start_services()
        check_site()
    if not args.no_open:
        webbrowser.open_new_tab(WEB_URL)


if __name__ == "__main__":
    try:
        main()
    except (
        OSError,
        RuntimeError,
        ValueError,
        subprocess.CalledProcessError,
        psutil.Error,
    ) as error:
        sys.exit(f"{APP}: {error}\nLogs: {DATA}")
