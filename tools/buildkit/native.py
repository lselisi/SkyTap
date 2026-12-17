from . import protocol
from .common import BUILD


def build(tc, stage):
    if not tc.clang.exists():
        raise SystemExit(f"NDK clang not found: {tc.clang} (set SKYTAP_NDK)")
    daemon_dir = stage / "daemon"
    protocol.write_header(daemon_dir / "skytap_protocol.h")
    out_dir = BUILD / "daemon"
    out_dir.mkdir(parents=True, exist_ok=True)
    exe_path = out_dir / "skytapd"
    tc.run([
        tc.clang, "--target=aarch64-linux-android30", "-O2", "-fPIE", "-pie",
        "-fstack-protector-strong", "-D_FORTIFY_SOURCE=2", "-Wall", "-Wextra",
        "-Wno-unused-parameter", "-Wno-format-truncation",
        "-o", exe_path, daemon_dir / "skytapd.c", daemon_dir / "protocol.c",
    ])
    if tc.strip.exists():
        tc.run([tc.strip, "--strip-unneeded", exe_path])
    print("daemon size:", exe_path.stat().st_size)
    return exe_path
