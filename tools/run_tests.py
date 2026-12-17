#!/usr/bin/env python3
"""Offline pure-JVM unit tests for SkyTap.

No network access, no Android device, no screenshot files are read or written.
Only Protocol, CHoldGate and WhiteAnchorDetector plus the synthetic test fixture
are compiled and executed. Optional screenshot regression lives separately in
tools/selftest and is never run by CI.
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "module" / "app" / "src" / "main" / "java" / "io" / "github" / "lselisi" / "skytap"
TEST = ROOT / "tools" / "tests" / "io" / "github" / "lselisi" / "skytap" / "CoreSelfTest.java"


def find_jdk_bin():
    for env in ("SKYTAP_JDK", "JAVA_HOME"):
        value = os.environ.get(env)
        if value:
            p = Path(value)
            for cand in (p / "bin", p):
                if (cand / ("javac.exe" if os.name == "nt" else "javac")).exists():
                    return cand
    javac = shutil.which("javac")
    if javac:
        return Path(javac).parent
    home = Path.home() / ".jdks"
    for cand in (home / "bin", home):
        if (cand / ("javac.exe" if os.name == "nt" else "javac")).exists():
            return cand
    raise SystemExit("javac not found; set SKYTAP_JDK or JAVA_HOME to a JDK (17+)")


def main():
    jdk = find_jdk_bin()
    exe = ".exe" if os.name == "nt" else ""
    work = Path(tempfile.gettempdir()) / "skytap_tests"
    if work.exists():
        shutil.rmtree(work)
    (work / "classes").mkdir(parents=True)
    sources = [
        SRC / "Protocol.java",
        SRC / "CHoldGate.java",
        SRC / "WhiteAnchorDetector.java",
        TEST,
    ]
    cmd = [str(jdk / ("javac" + exe)), "-encoding", "UTF-8", "-source", "8", "-target", "8",
           "-Xlint:-options", "-d", str(work / "classes")] + [str(s) for s in sources]
    print(">> compiling pure-Java tests")
    r = subprocess.run(cmd)
    if r.returncode != 0:
        return r.returncode
    cmd = [str(jdk / ("java" + exe)), "-cp", str(work / "classes"),
           "io.github.lselisi.skytap.CoreSelfTest"]
    print(">> running io.github.lselisi.skytap.CoreSelfTest")
    return subprocess.run(cmd).returncode


if __name__ == "__main__":
    sys.exit(main())
