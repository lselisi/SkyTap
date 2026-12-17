#!/usr/bin/env python3
"""Build SkyTap artifacts into dist/."""
import argparse
import hashlib
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
WORKSPACE = ROOT.parent
STAGE = Path(tempfile.gettempdir()) / "skytap_build"
BUILD = STAGE / "build"
DIST = STAGE / "dist"
KEYSTORE_MASTER = ROOT / "build" / "skytap.jks"
README = ROOT / "README.md"
AUTO_BEGIN = "<!-- BEGIN:AUTO-CONFIG -->"
AUTO_END = "<!-- END:AUTO-CONFIG -->"


def exe(name):
    return name + (".exe" if os.name == "nt" else "")


def bat(name):
    return name + (".bat" if os.name == "nt" else "")


def first_existing(*paths):
    for p in paths:
        if p and Path(p).exists():
            return Path(p)
    return None


def find_jdk_bin():
    for env in ("SKYTAP_JDK", "JAVA_HOME"):
        value = os.environ.get(env)
        if value:
            p = Path(value).expanduser()
            for cand in (p / "bin", p):
                if (cand / exe("javac")).exists():
                    return cand
    home = Path.home() / ".jdks"
    for cand in (home / "bin", home):
        if (cand / exe("javac")).exists():
            return cand
    javac = shutil.which("javac")
    if javac:
        return Path(javac).parent
    raise SystemExit("javac not found: set SKYTAP_JDK or JAVA_HOME to a JDK 17+")


def find_sdk():
    for env in ("SKYTAP_SDK", "ANDROID_HOME", "ANDROID_SDK_ROOT"):
        value = os.environ.get(env)
        if value and Path(value).exists():
            return Path(value)
    for cand in (Path.home() / "AndroidSdk", WORKSPACE / "AndroidSdk", Path.home() / "AppData/Local/Android/Sdk"):
        if cand.exists():
            return cand
    raise SystemExit("Android SDK not found: set SKYTAP_SDK or ANDROID_HOME")


def newest_dir(parent, prefix):
    if not parent.exists():
        return None
    items = sorted([p for p in parent.iterdir() if p.is_dir() and p.name.startswith(prefix)])
    return items[-1] if items else None


def find_ndk():
    for env in ("SKYTAP_NDK", "ANDROID_NDK_HOME", "ANDROID_NDK_ROOT"):
        value = os.environ.get(env)
        if value and Path(value).exists():
            return Path(value)
    for cand in (WORKSPACE / ".toolchain" / "android-ndk-r28c", ROOT / ".toolchain" / "android-ndk-r28c"):
        if cand.exists():
            return cand
    raise SystemExit("NDK not found: set SKYTAP_NDK or ANDROID_NDK_HOME")


JDK_BIN = find_jdk_bin()
SDK = find_sdk()
BT_NAME = os.environ.get("SKYTAP_BUILD_TOOLS") or "36.0.0"
BT = SDK / "build-tools" / BT_NAME
if not BT.exists():
    newest = newest_dir(SDK / "build-tools", "")
    if newest is None:
        raise SystemExit(f"Android build-tools not found under {SDK / 'build-tools'}")
    BT = newest
ANDROID_JAR = first_existing(
    os.environ.get("SKYTAP_ANDROID_JAR"),
    SDK / "platforms" / "android-36" / "android.jar",
    *(sorted((SDK / "platforms").glob("android-*/android.jar"))[-1:] if (SDK / "platforms").exists() else []),
)
if ANDROID_JAR is None:
    raise SystemExit("android.jar not found under the Android SDK platforms directory")
NDK = find_ndk()
if os.name == "nt":
    HOST_TAG = "windows-x86_64"
elif sys.platform == "darwin":
    HOST_TAG = "darwin-x86_64"
else:
    HOST_TAG = "linux-x86_64"
LLVM_BIN = NDK / "toolchains" / "llvm" / "prebuilt" / HOST_TAG / "bin"
CLANG = LLVM_BIN / exe("clang")
STRIP = LLVM_BIN / exe("llvm-strip")

RELEASE = False

_MODULE_PROPS = {}
for _line in (ROOT / "ksu" / "module.prop").read_text(encoding="utf-8").splitlines():
    if "=" in _line:
        _k, _v = _line.split("=", 1)
        _MODULE_PROPS[_k.strip()] = _v.strip()
VERSION = _MODULE_PROPS["version"].removeprefix("v")
VERSION_CODE = int(_MODULE_PROPS["versionCode"])

APP = STAGE / "module" / "app" / "src" / "main"
STUBS = STAGE / "xposed-stubs" / "src"


def redact_cmd(cmd):
    """Return a log-safe command line: never echo signing secrets."""
    out = []
    hide_next = False
    for c in cmd:
        s = str(c)
        if hide_next:
            out.append("***")
            hide_next = False
            continue
        if s in ("--ks-pass", "--key-pass", "-storepass", "-keypass"):
            out.append(s)
            hide_next = True
            continue
        out.append(re.sub(r"(pass:)\S+", r"\1***", s))
    return " ".join(out)


def run(cmd, env=None, cwd=None):
    printable = redact_cmd(cmd)
    print(">>", printable)
    r = subprocess.run([str(c) for c in cmd], cwd=str(cwd or STAGE), env=env)
    if r.returncode != 0:
        raise SystemExit(f"command failed ({r.returncode}): {printable}")


def tool_env():
    env = os.environ.copy()
    env["JAVA_HOME"] = str(JDK_BIN.parent)
    env["PATH"] = str(JDK_BIN) + os.pathsep + str(BT) + os.pathsep + env.get("PATH", "")
    return env


def build_daemon():
    if not CLANG.exists():
        raise SystemExit(f"NDK clang not found: {CLANG} (set SKYTAP_NDK)")
    out_dir = BUILD / "daemon"
    out_dir.mkdir(parents=True, exist_ok=True)
    exe_path = out_dir / "skytapd"
    run([CLANG, "--target=aarch64-linux-android30", "-O2", "-fPIE", "-pie",
         "-fstack-protector-strong", "-D_FORTIFY_SOURCE=2", "-Wall", "-Wextra",
         "-Wno-unused-parameter", "-Wno-format-truncation",
         "-o", exe_path, STAGE / "daemon" / "skytapd.c"])
    if STRIP.exists():
        run([STRIP, "--strip-unneeded", exe_path])
    print("daemon size:", exe_path.stat().st_size)
    return exe_path


def write_build_info(build):
    pkg = build / "gen" / "io" / "github" / "lselisi" / "skytap"
    pkg.mkdir(parents=True, exist_ok=True)
    version_literal = VERSION.replace("\\", "\\\\").replace('"', '\\"')
    (pkg / "BuildInfo.java").write_text(
        "package io.github.lselisi.skytap;\n\n"
        "/** Generated by build.py from ksu/module.prop; do not edit. */\n"
        "final class BuildInfo {\n"
        f'    static final String VERSION_NAME = "{version_literal}";\n'
        f"    static final int VERSION_CODE = {VERSION_CODE};\n"
        f'    static final boolean DEBUG_LOGS = {"false" if RELEASE else "true"};\n'
        "    private BuildInfo() {}\n"
        "}\n",
        encoding="utf-8",
    )


def signing_config(env):
    custom = os.environ.get("SKYTAP_KEYSTORE")
    if custom:
        ks = Path(custom).expanduser()
        if not ks.exists():
            raise SystemExit(f"SKYTAP_KEYSTORE does not exist: {ks}")
        store_pass = os.environ.get("SKYTAP_KS_PASS")
        key_alias = os.environ.get("SKYTAP_KEY_ALIAS")
        if not store_pass or not key_alias:
            raise SystemExit("SKYTAP_KEYSTORE requires SKYTAP_KS_PASS and SKYTAP_KEY_ALIAS")
        return {
            "ks": ks,
            "store_pass": store_pass,
            "alias": key_alias,
            "key_pass": os.environ.get("SKYTAP_KEY_PASS") or store_pass,
            "dev": False,
        }
    if RELEASE:
        print("WARNING: --release without SKYTAP_KEYSTORE; using the development keystore. "
              "Do not distribute this APK as an official build.", file=sys.stderr)
    keystore = BUILD / "skytap.jks"
    if not keystore.exists():
        run([JDK_BIN / exe("keytool"), "-genkeypair", "-keystore", keystore,
             "-storepass", "android", "-keypass", "android", "-alias", "skytap",
             "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
             "-dname", "CN=SkyTap,O=OpenSource,C=CN"], env=env)
    return {"ks": keystore, "store_pass": "android", "alias": "skytap", "key_pass": "android", "dev": True}


def build_apk():
    build = BUILD / "apk"
    if build.exists():
        shutil.rmtree(build)
    (build / "gen").mkdir(parents=True)
    (build / "classes").mkdir()
    env = tool_env()
    write_build_info(build)

    res_zip = build / "res.zip"
    run([BT / exe("aapt2"), "compile", "--dir", APP / "res", "-o", res_zip], env=env)
    base_apk = build / "base-unsigned.apk"
    run([BT / exe("aapt2"), "link", "-o", base_apk, "-I", ANDROID_JAR,
         "--manifest", APP / "AndroidManifest.xml",
         "--min-sdk-version", "30", "--target-sdk-version", "36",
         "--version-code", str(VERSION_CODE), "--version-name", VERSION,
         "-A", APP / "assets", "--java", build / "gen", res_zip], env=env)

    sources = []
    sources += sorted(STUBS.rglob("*.java"))
    sources += sorted((APP / "java").rglob("*.java"))
    sources += sorted((build / "gen").rglob("*.java"))
    sources_file = build / "sources.txt"
    sources_file.write_text("\n".join(str(p) for p in sources), encoding="utf-8")

    run([JDK_BIN / exe("javac"), "-encoding", "UTF-8", "-source", "8", "-target", "8",
         "-Xlint:-options", "-nowarn", "-classpath", ANDROID_JAR,
         "-d", build / "classes", f"@{sources_file}"], env=env)
    stub_classes = build / "classes" / "de" / "robv"
    if stub_classes.exists():
        shutil.rmtree(stub_classes)
    classes_jar = build / "classes.jar"
    run([JDK_BIN / exe("jar"), "cf", classes_jar, "-C", build / "classes", "."], env=env)

    dex_dir = build / "dex"
    dex_dir.mkdir()
    run([BT / bat("d8"), "--min-api", "30", "--lib", ANDROID_JAR,
         "--output", dex_dir, classes_jar], env=env)
    if dex_defines_class(dex_dir / "classes.dex", "Lde/robv/android/xposed/"):
        raise SystemExit("refusing to package: Xposed API stub classes leaked into classes.dex")

    unaligned = build / "unaligned.apk"
    shutil.copyfile(base_apk, unaligned)
    with zipfile.ZipFile(unaligned, "a", zipfile.ZIP_DEFLATED) as zf:
        names = set(zf.namelist())
        if "classes.dex" in names:
            raise SystemExit("base apk unexpectedly contains classes.dex")
        zf.write(dex_dir / "classes.dex", "classes.dex")

    aligned = build / "aligned.apk"
    run([BT / exe("zipalign"), "-f", "-p", "4", unaligned, aligned], env=env)

    signing = signing_config(env)
    DIST.mkdir(exist_ok=True)
    signed = DIST / f"SkyTap-LSPosed-v{VERSION}.apk"
    sign_env = env.copy()
    sign_env["SKYTAP_APKSIGN_KS_PASS"] = signing["store_pass"]
    sign_env["SKYTAP_APKSIGN_KEY_PASS"] = signing["key_pass"]
    run([BT / bat("apksigner"), "sign", "--ks", signing["ks"],
         "--ks-pass", "env:SKYTAP_APKSIGN_KS_PASS",
         "--key-pass", "env:SKYTAP_APKSIGN_KEY_PASS",
         "--ks-key-alias", signing["alias"], "--out", signed, aligned], env=sign_env)
    run([BT / bat("apksigner"), "verify", "--verbose", signed], env=env)
    print("apk size:", signed.stat().st_size)
    return signed


def dex_defines_class(dex_path, prefix):
    data = dex_path.read_bytes()
    if data[:4] != b"dex\n":
        raise SystemExit("unexpected d8 output (not a dex file)")
    string_ids_size, string_ids_off, type_ids_size, type_ids_off = struct.unpack_from("<IIII", data, 0x38)
    class_defs_size, class_defs_off = struct.unpack_from("<II", data, 0x60)

    def type_descriptor(type_idx):
        (string_idx,) = struct.unpack_from("<I", data, type_ids_off + type_idx * 4)
        (string_data_off,) = struct.unpack_from("<I", data, string_ids_off + string_idx * 4)
        pos = string_data_off
        while data[pos] & 0x80:
            pos += 1
        pos += 1
        end = data.index(b"\x00", pos)
        return data[pos:end].decode("utf-8", "replace")

    for i in range(class_defs_size):
        (class_idx,) = struct.unpack_from("<I", data, class_defs_off + i * 32)
        if type_descriptor(class_idx).startswith(prefix):
            return True
    return False


def build_all_in_one_zip(daemon, apk):
    """KernelSU module zip carrying both the daemon and the LSPosed APK."""
    staging = BUILD / "ksu_staging"
    if staging.exists():
        shutil.rmtree(staging)
    shutil.copytree(STAGE / "ksu", staging)
    (staging / "bin").mkdir(exist_ok=True)
    shutil.copy2(daemon, staging / "bin" / "skytapd")
    shutil.copy2(apk, staging / "SkyTap.apk")
    (staging / "apk.versionCode").write_text(str(VERSION_CODE) + "\n", encoding="ascii")
    for p in [staging / "customize.sh", staging / "service.sh", staging / "uninstall.sh",
              staging / "META-INF" / "com" / "google" / "android" / "update-binary"]:
        p.write_bytes(p.read_bytes().replace(b"\r\n", b"\n"))
    DIST.mkdir(exist_ok=True)
    out = DIST / f"SkyTap-v{VERSION}.zip"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zf:
        for p in sorted(staging.rglob("*")):
            if not p.is_file():
                continue
            arc = p.relative_to(staging).as_posix()
            info = zipfile.ZipInfo(arc, date_time=(2026, 12, 17, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            mode = 0o100755 if (arc.startswith("META-INF/") or arc.endswith(".sh")
                                or arc.startswith("bin/")) else 0o100644
            info.external_attr = (mode & 0xFFFF) << 16
            zf.writestr(info, p.read_bytes())
    print("all-in-one zip size:", out.stat().st_size)
    return out


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def num(v, decimals=2):
    s = f"{v:.{decimals}f}"
    if "." in s:
        s = s.rstrip("0").rstrip(".")
    return s


def protocol_zone(name):
    """Read a ZONE_* constant from Protocol.java so docs never drift from code."""
    protocol = (ROOT / "module" / "app" / "src" / "main" / "java" / "io" / "github"
                / "lselisi" / "skytap" / "Protocol.java")
    text = protocol.read_text(encoding="utf-8")
    m = re.search(r"static\s+final\s+float\[\]\s+" + re.escape(name) + r"\s*=\s*\{([^}]*)\}", text)
    if not m:
        raise SystemExit(f"cannot find {name} in Protocol.java")
    vals = []
    for part in m.group(1).split(","):
        part = part.strip().rstrip("fF")
        if part:
            vals.append(float(part))
    if len(vals) != 4:
        raise SystemExit(f"{name} in Protocol.java must have 4 values")
    return tuple(vals)


def update_readme(artifacts):
    if not README.exists():
        return
    text = README.read_text(encoding="utf-8")
    if AUTO_BEGIN not in text or AUTO_END not in text:
        print("README auto-config markers not found; skipped README update")
        return
    z_shift = protocol_zone("ZONE_SHIFT")
    z_c = protocol_zone("ZONE_C")
    lines = [
        AUTO_BEGIN,
        "## 版本与下载（由 build.py 自动生成）",
        "",
        f"- 版本：**v{VERSION}**（versionCode `{VERSION_CODE}`）",
        f"- 构建类型：**{'Release' if RELEASE else 'Debug'}**",
        f"- Shift（H）：X `{num(z_shift[0]*100)}%–{num(z_shift[2]*100)}%`，Y `{num(z_shift[1]*100)}%–{num(z_shift[3]*100)}%`",
        f"- C（左下）：X `{num(z_c[0]*100)}%–{num(z_c[2]*100)}%`，Y `{num(z_c[1]*100)}%–{num(z_c[3]*100)}%`",
        "",
        "| 文件 | 大小 | SHA-256 |",
        "|---|---:|---|",
    ]
    for p, desc in artifacts:
        lines.append(f"| `{p.name}`（{desc}） | {p.stat().st_size:,} bytes | `{sha256(p)}` |")
    lines += [
        "",
        f"普通用户只需下载 **`{artifacts[0][0].name}`**（KernelSU 一体化模块）。",
        "",
        AUTO_END,
    ]
    text = re.sub(re.escape(AUTO_BEGIN) + r".*?" + re.escape(AUTO_END), "\n".join(lines), text, flags=re.S)
    README.write_text(text, encoding="utf-8")


def main():
    global RELEASE
    parser = argparse.ArgumentParser(description="Build SkyTap APK + one-file KernelSU module zip")
    parser.add_argument("--release", action="store_true", help="compile out module debug logs (BuildInfo.DEBUG_LOGS=false)")
    args = parser.parse_args()
    RELEASE = args.release

    print(f"SkyTap v{VERSION} (code {VERSION_CODE}) mode={'release' if RELEASE else 'debug'}")
    print(f"  JDK: {JDK_BIN}")
    print(f"  SDK: {SDK}  build-tools: {BT.name}")
    print(f"  NDK clang: {CLANG}")

    if STAGE.exists():
        shutil.rmtree(STAGE)
    STAGE.mkdir(parents=True)
    for d in ("module", "xposed-stubs", "daemon", "ksu"):
        shutil.copytree(ROOT / d, STAGE / d)
    BUILD.mkdir(exist_ok=True)
    if KEYSTORE_MASTER.exists() and not os.environ.get("SKYTAP_KEYSTORE"):
        shutil.copy2(KEYSTORE_MASTER, BUILD / "skytap.jks")

    daemon = build_daemon()
    apk = build_apk()
    bundle = build_all_in_one_zip(daemon, apk)

    out_dir = ROOT / "dist"
    out_dir.mkdir(exist_ok=True)
    final_apk = out_dir / apk.name
    final_bundle = out_dir / bundle.name
    shutil.copy2(apk, final_apk)
    shutil.copy2(bundle, final_bundle)
    for old in list(out_dir.glob("SkyTap-v*.zip")) + list(out_dir.glob("SkyTap-LSPosed-v*.apk")):
        if old not in (final_bundle, final_apk):
            old.unlink()

    if not os.environ.get("SKYTAP_KEYSTORE"):
        (ROOT / "build").mkdir(exist_ok=True)
        shutil.copy2(BUILD / "skytap.jks", KEYSTORE_MASTER)
    (ROOT / "build" / "daemon").mkdir(parents=True, exist_ok=True)
    shutil.copy2(daemon, ROOT / "build" / "daemon" / "skytapd")

    artifacts = [
        (final_bundle, "KernelSU 一体化模块，推荐下载，单文件即可"),
        (final_apk, "独立 APK，仅供手动安装/单独更新模块"),
    ]
    sums = out_dir / "SHA256SUMS"
    sums.write_text("".join(f"{sha256(p)}  {p.name}\n" for p, _ in artifacts), encoding="ascii")
    update_readme(artifacts)

    print("\nDONE:")
    for p, _ in artifacts:
        print(f"  {p}  ({p.stat().st_size} bytes)")
        print(f"    sha256 {sha256(p)}")
    print(f"  {sums}")


if __name__ == "__main__":
    main()
