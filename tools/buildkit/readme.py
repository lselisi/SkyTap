import re

from . import protocol
from .bundle import sha256
from .common import AUTO_BEGIN, AUTO_END, PROTOCOL_JAVA, README


def num(value, decimals=2):
    text = f"{value:.{decimals}f}"
    return text.rstrip("0").rstrip(".") if "." in text else text


def update_readme(artifacts, version, version_code, release, path=README, source=PROTOCOL_JAVA):
    if not path.exists():
        return
    text = path.read_text(encoding="utf-8")
    if AUTO_BEGIN not in text or AUTO_END not in text:
        print("README auto-config markers not found; skipped README update")
        return
    z_h = protocol.protocol_zone("ZONE_H", source)
    lines = [
        AUTO_BEGIN,
        "## 版本与下载（由 build.py 自动生成）",
        "",
        f"- 版本：**v{version}**（versionCode `{version_code}`）",
        f"- 构建类型：**{'Release' if release else 'Debug'}**",
        f"- Shift（H）：X `{num(z_h[0]*100)}%–{num(z_h[2]*100)}%`，Y `{num(z_h[1]*100)}%–{num(z_h[3]*100)}%`",
        "- H 区触发成功后冷却 10 秒，冷却期内不会再次触发",
        "",
        "| 文件 | 大小 | SHA-256 |",
        "|---|---:|---|",
    ]
    for path_item, desc in artifacts:
        lines.append(
            f"| `{path_item.name}`（{desc}） | {path_item.stat().st_size:,} bytes | `{sha256(path_item)}` |"
        )
    lines += [
        "",
        f"普通用户只需下载 **`{artifacts[0][0].name}`**（KernelSU 一体化模块）。",
        "",
        AUTO_END,
    ]
    replacement = "\n".join(lines)
    text = re.sub(re.escape(AUTO_BEGIN) + r".*?" + re.escape(AUTO_END), lambda _: replacement, text, flags=re.S)
    path.write_text(text, encoding="utf-8")
