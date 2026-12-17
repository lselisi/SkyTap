import hashlib
import shutil
import zipfile


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def build_zip(stage, build, dist, version, version_code, daemon, apk):
    staging = build / "ksu_staging"
    if staging.exists():
        shutil.rmtree(staging)
    shutil.copytree(stage / "ksu", staging)
    (staging / "bin").mkdir(exist_ok=True)
    shutil.copy2(daemon, staging / "bin" / "skytapd")
    shutil.copy2(apk, staging / "SkyTap.apk")
    (staging / "apk.versionCode").write_text(str(version_code) + "\n", encoding="ascii")
    for path in [
        staging / "customize.sh",
        staging / "service.sh",
        staging / "uninstall.sh",
        staging / "META-INF" / "com" / "google" / "android" / "update-binary",
    ]:
        path.write_bytes(path.read_bytes().replace(b"\r\n", b"\n"))
    dist.mkdir(exist_ok=True)
    out = dist / f"SkyTap-v{version}.zip"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zf:
        for path in sorted(staging.rglob("*")):
            if not path.is_file():
                continue
            arc = path.relative_to(staging).as_posix()
            info = zipfile.ZipInfo(arc, date_time=(2026, 12, 17, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            executable = arc.startswith("META-INF/") or arc.endswith(".sh") or arc.startswith("bin/")
            info.external_attr = ((0o100755 if executable else 0o100644) & 0xFFFF) << 16
            zf.writestr(info, path.read_bytes())
    print("all-in-one zip size:", out.stat().st_size)
    return out
