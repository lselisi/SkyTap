import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

from .common import ROOT, STAGE, WORKSPACE, bat, exe


def first_existing(*paths):
    for path in paths:
        if path and Path(path).exists():
            return Path(path)
    return None


def find_jdk_bin():
    for env in ("SKYTAP_JDK", "JAVA_HOME"):
        value = os.environ.get(env)
        if value:
            base = Path(value).expanduser()
            for candidate in (base / "bin", base):
                if (candidate / exe("javac")).exists():
                    return candidate
    home = Path.home() / ".jdks"
    for candidate in (home / "bin", home):
        if (candidate / exe("javac")).exists():
            return candidate
    javac = shutil.which("javac")
    if javac:
        return Path(javac).parent
    raise SystemExit("javac not found: set SKYTAP_JDK or JAVA_HOME to a JDK 17+")


def find_sdk():
    for env in ("SKYTAP_SDK", "ANDROID_HOME", "ANDROID_SDK_ROOT"):
        value = os.environ.get(env)
        if value and Path(value).exists():
            return Path(value)
    for candidate in (
        Path.home() / "AndroidSdk",
        WORKSPACE / "AndroidSdk",
        Path.home() / "AppData/Local/Android/Sdk",
    ):
        if candidate.exists():
            return candidate
    raise SystemExit("Android SDK not found: set SKYTAP_SDK or ANDROID_HOME")


def newest_dir(parent, prefix):
    if not parent.exists():
        return None
    items = sorted(p for p in parent.iterdir() if p.is_dir() and p.name.startswith(prefix))
    return items[-1] if items else None


def find_ndk():
    for env in ("SKYTAP_NDK", "ANDROID_NDK_HOME", "ANDROID_NDK_ROOT"):
        value = os.environ.get(env)
        if value and Path(value).exists():
            return Path(value)
    for candidate in (
        WORKSPACE / ".toolchain" / "android-ndk-r28c",
        ROOT / ".toolchain" / "android-ndk-r28c",
    ):
        if candidate.exists():
            return candidate
    raise SystemExit("NDK not found: set SKYTAP_NDK or ANDROID_NDK_HOME")


def redact_cmd(cmd):
    out = []
    hide_next = False
    for arg in cmd:
        text = str(arg)
        if hide_next:
            out.append("***")
            hide_next = False
            continue
        if text in ("--ks-pass", "--key-pass", "-storepass", "-keypass"):
            out.append(text)
            hide_next = True
            continue
        out.append(re.sub(r"(pass:)\S+", r"\1***", text))
    return " ".join(out)


class Toolchain:
    def __init__(self):
        self.jdk_bin = find_jdk_bin()
        self.sdk = find_sdk()
        build_tools = self.sdk / "build-tools"
        wanted = os.environ.get("SKYTAP_BUILD_TOOLS") or "36.0.0"
        self.bt = build_tools / wanted
        if not self.bt.exists():
            newest = newest_dir(build_tools, "")
            if newest is None:
                raise SystemExit(f"Android build-tools not found under {build_tools}")
            self.bt = newest
        platforms = self.sdk / "platforms"
        fallback_jar = sorted(platforms.glob("android-*/android.jar"))[-1:] if platforms.exists() else []
        self.android_jar = first_existing(
            os.environ.get("SKYTAP_ANDROID_JAR"),
            platforms / "android-36" / "android.jar",
            *fallback_jar,
        )
        if self.android_jar is None:
            raise SystemExit("android.jar not found under the Android SDK platforms directory")
        self.ndk = find_ndk()
        if os.name == "nt":
            host_tag = "windows-x86_64"
        elif sys.platform == "darwin":
            host_tag = "darwin-x86_64"
        else:
            host_tag = "linux-x86_64"
        self.llvm_bin = self.ndk / "toolchains" / "llvm" / "prebuilt" / host_tag / "bin"
        self.clang = self.llvm_bin / exe("clang")
        self.strip = self.llvm_bin / exe("llvm-strip")

    def tool_env(self):
        env = os.environ.copy()
        env["JAVA_HOME"] = str(self.jdk_bin.parent)
        env["PATH"] = str(self.jdk_bin) + os.pathsep + str(self.bt) + os.pathsep + env.get("PATH", "")
        return env

    def run(self, cmd, env=None, cwd=None):
        printable = redact_cmd(cmd)
        print(">>", printable)
        result = subprocess.run([str(c) for c in cmd], cwd=str(cwd or STAGE), env=env)
        if result.returncode != 0:
            raise SystemExit(f"command failed ({result.returncode}): {printable}")
