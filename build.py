#!/usr/bin/env python3
"""Build SkyTap artifacts into dist/."""
import argparse
import os
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / "tools"))

from buildkit import apk as apk_builder
from buildkit import bundle, common, native, readme, toolchain


def main():
    parser = argparse.ArgumentParser(description="Build SkyTap APK + one-file KernelSU module zip")
    parser.add_argument("--release", action="store_true", help="compile out module debug logs")
    args = parser.parse_args()
    release = args.release

    props = common.load_module_props()
    version = props["version"].removeprefix("v")
    version_code = int(props["versionCode"])
    tc = toolchain.Toolchain()
    print(f"SkyTap v{version} (code {version_code}) mode={'release' if release else 'debug'}")
    print(f"  JDK: {tc.jdk_bin}")
    print(f"  SDK: {tc.sdk}  build-tools: {tc.bt.name}")
    print(f"  NDK clang: {tc.clang}")

    if common.STAGE.exists():
        shutil.rmtree(common.STAGE)
    common.STAGE.mkdir(parents=True)
    for name in ("module", "xposed-stubs", "daemon", "ksu"):
        shutil.copytree(common.ROOT / name, common.STAGE / name)
    common.BUILD.mkdir(exist_ok=True)
    if common.KEYSTORE_MASTER.exists() and not os.environ.get("SKYTAP_KEYSTORE"):
        shutil.copy2(common.KEYSTORE_MASTER, common.BUILD / "skytap.jks")

    daemon = native.build(tc, common.STAGE)
    apk = apk_builder.build_apk(
        tc, common.STAGE, common.BUILD, common.DIST, version, version_code, release
    )
    archive = bundle.build_zip(
        common.STAGE, common.BUILD, common.DIST, version, version_code, daemon, apk
    )

    out_dir = common.ROOT / "dist"
    out_dir.mkdir(exist_ok=True)
    final_apk = out_dir / apk.name
    final_bundle = out_dir / archive.name
    shutil.copy2(apk, final_apk)
    shutil.copy2(archive, final_bundle)
    for old in list(out_dir.glob("SkyTap-v*.zip")) + list(out_dir.glob("SkyTap-LSPosed-v*.apk")):
        if old not in (final_bundle, final_apk):
            old.unlink()

    if not os.environ.get("SKYTAP_KEYSTORE"):
        (common.ROOT / "build").mkdir(exist_ok=True)
        shutil.copy2(common.BUILD / "skytap.jks", common.KEYSTORE_MASTER)
    (common.ROOT / "build" / "daemon").mkdir(parents=True, exist_ok=True)
    shutil.copy2(daemon, common.ROOT / "build" / "daemon" / "skytapd")

    artifacts = [
        (final_bundle, "KernelSU 一体化模块，推荐下载，单文件即可"),
        (final_apk, "独立 APK，仅供手动安装/单独更新模块"),
    ]
    sums = out_dir / "SHA256SUMS"
    sums.write_text("".join(f"{bundle.sha256(p)}  {p.name}\n" for p, _ in artifacts), encoding="ascii")
    readme.update_readme(artifacts, version, version_code, release)

    print("\nDONE:")
    for path, _ in artifacts:
        print(f"  {path}  ({path.stat().st_size} bytes)")
        print(f"    sha256 {bundle.sha256(path)}")
    print(f"  {sums}")


if __name__ == "__main__":
    main()
