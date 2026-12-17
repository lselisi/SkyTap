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
        self.assertIn(f"#define STX_PORT {values['PORT']}", header)
        self.assertIn(f'#define STX_AUTH_TOKEN "{values["AUTH_TOKEN"]}"', header)
        self.assertIn(f"#define STX_C_PRESS_MS {values['C_SHORT_MS']}L", header)
        self.assertEqual(values["C_SHORT_MS"], 50)
        self.assertEqual(values["PORT"], 45731)
        for _, name, macro in protocol.SHARED_CONSTANTS:
            if isinstance(values[name], str):
                self.assertIn(f'#define {macro} "{values[name]}"', header)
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
        self.assertNotIn(f"{values['C_SHORT_MS']}L", sources)
        for kind, name, _ in protocol.SHARED_CONSTANTS:
            if kind == "string":
                self.assertNotIn(f'"{values[name]}"', sources)

    def test_invalid_protocol_sources_are_rejected(self):
        text = PROTOCOL_JAVA.read_text(encoding="utf-8")
        with self.assertRaises(protocol.ProtocolError):
            protocol.header_from_text(text.replace('static final String CMD_C = "C";', ""))
        with self.assertRaises(protocol.ProtocolError):
            protocol.header_from_text(text.replace("C_SHORT_MS = 50L", "C_SHORT_MS = 0L"))
        with self.assertRaises(protocol.ProtocolError):
            protocol.header_from_text(text.replace('AUTH_TOKEN = "skytap-v1-9f4c2a71d8e64b03"', "AUTH_TOKEN = \"\""))

    def test_zone_parser_matches_expected_ranges(self):
        self.assertEqual(protocol.protocol_zone("ZONE_SHIFT"), (0.010, 0.250, 0.080, 0.750))
        self.assertEqual(protocol.protocol_zone("ZONE_C"), (0.005, 0.920, 0.080, 0.995))
        with self.assertRaises(protocol.ProtocolError):
            protocol.protocol_zone("ZONE_MISSING")


if __name__ == "__main__":
    unittest.main()
