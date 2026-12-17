import re
from pathlib import Path

from .common import PROTOCOL_JAVA


class ProtocolError(ValueError):
    pass


SHARED_CONSTANTS = (
    ("int", "PORT", "STX_PORT"),
    ("string", "AUTH_TOKEN", "STX_AUTH_TOKEN"),
    ("long", "C_SHORT_MS", "STX_C_PRESS_MS"),
    ("string", "CMD_AUTH", "STX_CMD_AUTH"),
    ("string", "CMD_PING", "STX_CMD_PING"),
    ("string", "CMD_SHIFT_DOWN", "STX_CMD_SHIFT_DOWN"),
    ("string", "CMD_SHIFT_UP", "STX_CMD_SHIFT_UP"),
    ("string", "CMD_C", "STX_CMD_C"),
    ("string", "RESP_OK", "STX_RESP_OK"),
    ("string", "RESP_PONG", "STX_RESP_PONG"),
    ("string", "RESP_ERR", "STX_RESP_ERR"),
)


def _parse_values(text):
    values = {}
    for kind, name, _ in SHARED_CONSTANTS:
        if kind == "int":
            pattern = rf"static\s+final\s+int\s+{name}\s*=\s*([0-9_]+)\s*;"
        elif kind == "long":
            pattern = rf"static\s+final\s+long\s+{name}\s*=\s*([0-9_]+)[lL]?\s*;"
        else:
            pattern = rf'static\s+final\s+String\s+{name}\s*=\s*"([^"\\]*)"\s*;'
        match = re.search(pattern, text)
        if not match:
            raise ProtocolError(f"cannot find {name} in Protocol.java")
        raw = match.group(1)
        values[name] = raw if kind == "string" else int(raw.replace("_", ""))
    if values["C_SHORT_MS"] <= 0:
        raise ProtocolError("C_SHORT_MS must be positive")
    for kind, name, _ in SHARED_CONSTANTS:
        if kind == "string" and not values[name]:
            raise ProtocolError(f"{name} must not be empty")
    return values


def parse_constants(path=PROTOCOL_JAVA):
    return _parse_values(Path(path).read_text(encoding="utf-8"))


def _c_literal(value):
    text = str(value).replace("\\", "\\\\").replace('"', '\\"')
    return f'"{text}"'


def header_from_text(text):
    values = _parse_values(text)
    lines = [
        "/* Generated from Protocol.java by build.py. Do not edit. */",
        "#ifndef SKYTAP_PROTOCOL_H",
        "#define SKYTAP_PROTOCOL_H",
        "",
    ]
    for kind, name, macro in SHARED_CONSTANTS:
        value = values[name]
        if kind == "string":
            rendered = _c_literal(value)
        elif kind == "long":
            rendered = f"{value}L"
        else:
            rendered = str(value)
        lines.append(f"#define {macro} {rendered}")
    lines += ["", "#endif", ""]
    return "\n".join(lines)


def generate_header(path=PROTOCOL_JAVA):
    return header_from_text(Path(path).read_text(encoding="utf-8"))


def write_header(dest, source=PROTOCOL_JAVA):
    dest = Path(dest)
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(generate_header(source).encode("ascii"))


def protocol_zone(name, path=PROTOCOL_JAVA):
    text = Path(path).read_text(encoding="utf-8")
    match = re.search(
        r"static\s+final\s+float\[\]\s+" + re.escape(name) + r"\s*=\s*\{([^}]*)\}", text
    )
    if not match:
        raise ProtocolError(f"cannot find {name} in Protocol.java")
    values = []
    for part in match.group(1).split(","):
        part = part.strip().rstrip("fF")
        if part:
            values.append(float(part))
    if len(values) != 4:
        raise ProtocolError(f"{name} in Protocol.java must have 4 values")
    return tuple(values)
