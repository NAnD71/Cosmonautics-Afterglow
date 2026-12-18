"""Run the CPU-only approach and real Cosmonautics/Sable codec tests after tools/offline.py check."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--classpath", type=Path, help="NeoForge classpath, one file per line")
    parser.add_argument("--sable", type=Path, required=True, help="Sable 2.0.6 jar")
    parser.add_argument("--cosmonautics", type=Path, default=ROOT / "deps/cosmonautics-26.12.310.jar")
    args = parser.parse_args()
    probes = list((ROOT / "run-test").glob("probe-*/classpath.txt"))
    paths = args.classpath or max(probes, key=lambda p: p.stat().st_mtime, default=None)
    if not paths:
        parser.error("Run tools/offline.py check first or supply --classpath.")
    jars = [args.cosmonautics.resolve(strict=True), args.sable.resolve(strict=True)]
    cp = [*map(str, jars), *paths.read_text(encoding="utf-8-sig").splitlines()]
    vmfile = paths.with_name("java.args")
    if vmfile.exists():
        vm = [arg.strip('"') for arg in vmfile.read_text(encoding="utf-8-sig").splitlines()]
        if "-p" in vm:
            cp.extend(vm[vm.index("-p") + 1].split(os.pathsep))
    java = str(args.jdk.resolve() / "bin/java") if args.jdk else "java"
    with tempfile.TemporaryDirectory(dir=HERE) as tmp:
        sources = [HERE / "FlightCheck.java", ROOT / "src/main/java/dev/afterglow/flight/BeaconCourse.java", *(ROOT / "src/main/java/dev/afterglow/flight").glob("Approach*.java")]
        cp.append(tmp)
        argsfile = Path(tmp) / "check.args"
        argsfile.write_text('-cp "' + os.pathsep.join(cp).replace("\\", "/") + '"\n', encoding="utf-8")
        subprocess.run([java + "c", "@check.args", "-processorpath", tmp, "-proc:none", "--release", "21", "-encoding",
                        "UTF-8", "-d", tmp, *sources], cwd=tmp, check=True)
        (Path(tmp) / "check.xml").write_text('<Configuration><Loggers><Root level="OFF"/></Loggers></Configuration>')
        subprocess.run([java, "@check.args", "-ea", "-Dlog4j2.configurationFile=check.xml", "-Dterminal.jline=false",
                        "dev.afterglow.flight.FlightCheck", jars[0], HERE.parent / "data/afterglow"],
                       cwd=tmp, check=True, timeout=45)


if __name__ == "__main__":
    main()
