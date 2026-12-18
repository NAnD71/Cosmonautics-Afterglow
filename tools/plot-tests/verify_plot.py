"""Test PlotTransfer independently using the NeoForge classpath from tools/offline.py check."""

import argparse
import os
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, default=os.getenv("JAVA_HOME"), help="JDK 21 home, defaults to JAVA_HOME or PATH")
    parser.add_argument("--classpath", type=Path, help="NeoForge classpath.txt, one jar per line")
    args = parser.parse_args()
    probes = (ROOT / "run-test").glob("probe-*/classpath.txt")
    paths = args.classpath or max(probes, key=lambda p: p.stat().st_mtime, default=None)
    if not paths:
        parser.error("Run tools/offline.py check first, or supply --classpath.")
    cp = paths.read_text(encoding="utf-8-sig").splitlines()
    vmfile = paths.with_name("java.args")
    if vmfile.is_file():
        vm = [a.strip('"') for a in vmfile.read_text(encoding="utf-8-sig").splitlines()]
        if "-p" in vm:
            cp.extend(vm[vm.index("-p") + 1].split(os.pathsep))

    java = str(args.jdk.resolve() / "bin/java") if args.jdk else "java"
    with tempfile.TemporaryDirectory(dir=HERE) as tmp:
        argfile = Path(tmp) / "test.args"
        classpath = os.pathsep.join([tmp, *cp]).replace("\\", "/")
        argfile.write_text(f'-cp "{classpath}"\n', encoding="utf-8")
        sources = [ROOT / "src/main/java/dev/afterglow/flight/PlotTransfer.java", HERE / "PlotCheck.java"]
        subprocess.run([java + "c", "@test.args", "-proc:none", "-processorpath", tmp, "--release", "21",
                        "-encoding", "UTF-8", "-d", tmp, *sources], cwd=tmp, check=True, timeout=60)
        (Path(tmp) / "log.xml").write_text('<Configuration><Loggers><Root level="OFF"/></Loggers></Configuration>')
        subprocess.run([java, "@test.args", "-Dlog4j2.configurationFile=log.xml", "-Dterminal.jline=false",
                        "dev.afterglow.checks.PlotCheck"], cwd=tmp, check=True, timeout=45)


if __name__ == "__main__":
    main()

