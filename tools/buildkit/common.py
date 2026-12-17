from pathlib import Path
import tempfile
import os

ROOT = Path(__file__).resolve().parents[2]
WORKSPACE = ROOT.parent
STAGE = Path(tempfile.gettempdir()) / "skytap_build"
BUILD = STAGE / "build"
DIST = STAGE / "dist"
KEYSTORE_MASTER = ROOT / "build" / "skytap.jks"
README = ROOT / "README.md"
PROTOCOL_JAVA = (
    ROOT / "module" / "app" / "src" / "main" / "java" / "io" / "github"
    / "lselisi" / "skytap" / "Protocol.java"
)
AUTO_BEGIN = "<!-- BEGIN:AUTO-CONFIG -->"
AUTO_END = "<!-- END:AUTO-CONFIG -->"


def exe(name):
    return name + (".exe" if os.name == "nt" else "")


def bat(name):
    return name + (".bat" if os.name == "nt" else "")


def load_module_props(root=ROOT):
    props = {}
    for line in (Path(root) / "ksu" / "module.prop").read_text(encoding="utf-8").splitlines():
        if "=" in line:
            key, value = line.split("=", 1)
            props[key.strip()] = value.strip()
    return props
