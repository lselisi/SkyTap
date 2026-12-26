import re
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))

from buildkit import protocol
from buildkit.common import PROTOCOL_JAVA


class BuildProtocolTest(unittest.TestCase):
    def test_header_matches_java_constants(self):
        values = protocol.parse_constants()
        header = protocol.generate_header()
        self.assertEqual(values["PORT"], 45731)
        self.assertNotIn("CMD_C", values)
        self.assertNotIn("STX_CMD_C", header)
        self.assertNotIn("STX_C_PRESS_MS", header)
        for kind, name, macro in protocol.SHARED_CONSTANTS:
            value = values[name]
            expected = f'#define {macro} "{value}"' if kind == "string" else f"#define {macro} {value}"
            self.assertIn(expected, header)
        self.assertTrue(header.endswith("\n"))

    def test_daemon_has_no_duplicated_shared_literals(self):
        values = protocol.parse_constants()
        sources = "\n".join([
            (ROOT / "daemon" / "skytapd.c").read_text(encoding="utf-8"),
            (ROOT / "daemon" / "protocol.c").read_text(encoding="utf-8"),
        ])
        self.assertIn('#include "protocol.h"', sources)
        self.assertNotIn(str(values["PORT"]), sources)
        self.assertNotIn(values["AUTH_TOKEN"], sources)
        for kind, name, _ in protocol.SHARED_CONSTANTS:
            if kind == "string":
                self.assertNotIn(f'"{values[name]}"', sources)

    def test_invalid_protocol_sources_are_rejected(self):
        text = PROTOCOL_JAVA.read_text(encoding="utf-8")
        without_shift_down = re.sub(r"[^\n]*CMD_SHIFT_DOWN[^\n]*\n", "", text, count=1)
        self.assertNotEqual(without_shift_down, text)
        with self.assertRaises(protocol.ProtocolError):
            protocol.header_from_text(without_shift_down)
        bad_port = re.sub(
            r"static\s+final\s+int\s+PORT\s*=\s*\d+\s*;",
            "static final int PORT = 0;",
            text,
            count=1,
        )
        with self.assertRaises(protocol.ProtocolError):
            protocol.header_from_text(bad_port)
        empty_token = re.sub(
            r'static\s+final\s+String\s+AUTH_TOKEN\s*=\s*"[^"]*"\s*;',
            'static final String AUTH_TOKEN = "";',
            text,
            count=1,
        )
        with self.assertRaises(protocol.ProtocolError):
            protocol.header_from_text(empty_token)

    def test_zone_parser_matches_expected_ranges(self):
        self.assertEqual(protocol.protocol_zone("ZONE_H"), (0.010, 0.250, 0.080, 0.750))
        with self.assertRaises(protocol.ProtocolError):
            protocol.protocol_zone("ZONE_C")
        with self.assertRaises(protocol.ProtocolError):
            protocol.protocol_zone("ZONE_MISSING")

    def test_no_removed_c_feature_residue(self):
        forbidden = (
            "CHoldGate", "ZONE_C", "CMD_C", "C_SHORT_MS", "C_LONGPRESS_MS",
            "STX_C_PRESS_MS", "STX_CMD_C", "PRESS_C", "shortPressC",
            "isTrackingC", "cGate", "cLongPress",
        )
        suffixes = {".java", ".c", ".h", ".py", ".sh", ".prop", ".xml", ".md"}
        files = []
        for folder in ("module", "daemon", "ksu", "tools/buildkit"):
            files.extend(p for p in (ROOT / folder).rglob("*") if p.is_file() and p.suffix in suffixes)
        files.extend([
            ROOT / "tools" / "run_tests.py",
            ROOT / "build.py",
            ROOT / "README.md",
            ROOT / "DISCLAIMER.md",
        ])
        for path in files:
            text = path.read_text(encoding="utf-8", errors="ignore")
            for token in forbidden:
                self.assertNotIn(token, text, f"removed feature residue in {path.relative_to(ROOT)}: {token}")


if __name__ == "__main__":
    unittest.main()
