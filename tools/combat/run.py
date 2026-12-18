"""Run only NeoForge's official gameTestServer profile in a fresh, temporary world."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from offline import ROOT, VERSION, MC, OUTPUT, ART, FLIGHT_DEPS, UPSTREAM_SHA256, COSMONAUTICS, choose_jdk, require


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path)
    parser.add_argument("--copycats", type=Path, help="Include a real Sable ship transfer with Copycats+ 3.0.9")
    parser.add_argument("--twilight", type=Path, help="Add the Twilight Forest 4.7.3196 dimension and orbit pack")
    parser.add_argument("--flight-mods", type=Path, help="Load the pinned Create, Aeronautics, Sable and Cosmonautics jars")
    parser.add_argument("--cache", type=Path, default=Path(os.getenv("GRADLE_USER_HOME", Path.home()/".gradle")))
    args = parser.parse_args()
    jdk = choose_jdk(args.jdk)
    caches = args.cache.resolve() / "caches"
    modules = caches / "modules-2/files-2.1"

    def jar(name):
        group, artifact, version, *classifier = name.split(":")
        filename = "-".join([artifact, version, *classifier]) + ".jar"
        found = next((modules / group / artifact / version).glob("*/" + filename), None)
        if found is None:
            raise FileNotFoundError(f"Missing {name} in {modules}")
        return found

    manifest = caches / "neoformruntime/artifacts" / f"minecraft_{MC}_version_manifest.json"
    vanilla = json.loads(require(manifest).read_text(encoding="utf-8"))
    with zipfile.ZipFile(jar(f"net.neoforged:neoforge:{VERSION}:userdev")) as z:
        cfg = json.loads(z.read("config.json"))
    run = cfg["runs"]["gameTestServer"]
    if not run["gameTest"] or run["props"].get("neoforge.gameTestServer") != "true":
        raise ValueError("Only a GameTest profile is supported")
    boot = [jar(x) for x in cfg["modules"]]
    libraries = {}
    for name in cfg["libraries"] + [lib["name"] for lib in vanilla["libraries"]]:
        parts = name.split(":")
        if len(parts) > 3 and parts[3] != "api":
            continue
        libraries.setdefault(tuple(parts[:2]), name)
    cp = [jar(n) for n in libraries.values() if n not in cfg["modules"]]
    for suffix in ("", "-client-extra-aka-minecraft-resources"):
        cp.append(require(ART/f"neoforge-{VERSION}{suffix}.jar"))
    base = ROOT / "run-test"
    base.mkdir(exist_ok=True)
    work = Path(tempfile.mkdtemp(prefix="combat-", dir=base))
    print(f"Combat test directory: {work}", flush=True)
    for folder in ("mods", "classes", "home", "tmp", "world/datapacks"):
        (work / folder).mkdir(parents=True)
    (work/"server.properties").write_text("level-name=world\n", encoding="utf-8")
    mods = work / "mods"
    classes = work / "classes"
    extras, tests = [], []
    if args.copycats:
        if not args.flight_mods:
            parser.error("--copycats requires --flight-mods")
        if hashlib.sha256(args.copycats.read_bytes()).hexdigest() != "d1efdd8688af6603dff9425299ac4547ef56a7d5cfee757716ead7853276694e":
            raise ValueError("Expected Copycats+ 3.0.9 NeoForge 1.21.1")
        cats = mods / "copycats.jar"
        shutil.copyfile(args.copycats, cats)
        sable = args.flight_mods.resolve() / "sable-neoforge-1.21.1-2.0.6.jar"
        comp = work / "companion.jar"
        with zipfile.ZipFile(sable) as bundle:
            comp.write_bytes(bundle.read(next(n for n in bundle.namelist() if "sable-companion-common" in n and n.endswith(".jar"))))
        extras = [cats, COSMONAUTICS, sable, comp, args.flight_mods.resolve()/"create-1.21.1-6.0.10.jar"]
        tests = [str(HERE/"Ship.java")]
    subprocess.run([str(jdk/"bin"/"javac"), "-encoding", "UTF-8", "-proc:none", "--release", "21",
                    "-processorpath", str(classes), "-cp", os.pathsep.join(map(str, cp+boot+extras)), "-d", str(classes),
                    str(HERE/"Combat.java"), str(HERE/"WorldClick.java"), *tests],
                   cwd=work, check=True)
    with zipfile.ZipFile(mods / "afterglow-combat.jar", "w") as z:
        z.write(HERE/"neoforge.mods.toml", "META-INF/neoforge.mods.toml")
        for p in classes.rglob("*.class"):
            z.write(p, p.relative_to(classes).as_posix())
    target = mods / OUTPUT.name
    shutil.copyfile(require(OUTPUT), target)
    if args.flight_mods:
        for name, digest in {**FLIGHT_DEPS, COSMONAUTICS.name: UPSTREAM_SHA256}.items():
            src = require(args.flight_mods/name)
            if hashlib.sha256(src.read_bytes()).hexdigest() != digest:
                raise ValueError(f"Unexpected checksum for {name}")
            shutil.copyfile(src, mods/name)
    source = ROOT/"example"
    with zipfile.ZipFile(work/"world/datapacks/afterglow-example.zip", "w") as z:
        z.write(require(source/"pack.mcmeta"), "pack.mcmeta")
        for p in sorted((source/"data").rglob("*")):
            if p.is_file():
                z.write(p, p.relative_to(source).as_posix())
    # GameTestServer intentionally uses its own flat world preset. Add the
    # real Verdigris generator as a side dimension, in this disposable world only.
    flat = "data/minecraft/worldgen/world_preset/flat.json"
    with zipfile.ZipFile(cp[-1]) as assets:
        preset = json.loads(assets.read(flat))
    for f in (source/"data/afterglow/dimension").glob("*.json"):
        preset["dimensions"]["afterglow:"+f.stem] = json.loads(f.read_text(encoding="utf-8"))
    if args.twilight:
        if not args.copycats or hashlib.sha256(args.twilight.read_bytes()).hexdigest() != "371b5eace851f487eeb9138d9547253e048bc8c0fad7e6ce5708d26ba8d0bcb5":
            parser.error("Use --copycats with Twilight Forest 1.21.1 4.7.3196")
        shutil.copyfile(args.twilight, mods/"twilightforest.jar")
        with zipfile.ZipFile(args.twilight) as z:
            preset["dimensions"]["twilightforest:twilight_forest"] = json.loads(
                z.read("data/twilightforest/dimension/twilight_forest.json"))
        pack = ROOT/"compat/twilightforest"
        with zipfile.ZipFile(work/"world/datapacks/gloam.zip","w") as z:
            for f in sorted(pack.rglob("*")):
                if f.is_file(): z.write(f,f.relative_to(pack).as_posix())
    if args.flight_mods:
        with zipfile.ZipFile(mods/COSMONAUTICS.name) as upstream:
            for name in ("deep_space", "moon"):
                preset["dimensions"]["rocketnautics:"+name] = json.loads(
                    upstream.read(f"data/rocketnautics/dimension/{name}.json"))
    with zipfile.ZipFile(work/"world/datapacks/fixture.zip", "w") as z:
        z.write(source/"pack.mcmeta", "pack.mcmeta")
        z.writestr(flat, json.dumps(preset))
    pathfile = work/"classpath.txt"
    pathfile.write_text("\n".join(map(str, cp)) + "\n", encoding="utf-8")
    vm = [s.replace("{modules}", os.pathsep.join(map(str, boot))) for s in run["jvmArgs"]]
    for k, v in run["props"].items():
        vm.append(f"-D{k}=" + v.replace("{minecraft_classpath_file}", str(pathfile)))
    vm += ["-Xmx2G", "-XX:ActiveProcessorCount=4", "-Dfile.encoding=UTF-8",
           f"-Djava.io.tmpdir={work/'tmp'}", f"-Duser.home={work/'home'}",
           "-Dterminal.jline=false", "-Dterminal.ansi=false", "-Dorg.jline.terminal.exec=false",
           "-Dneoforge.enabledGameTestNamespaces=afterglow",
           "-cp", os.pathsep.join(map(str, cp)), run["main"]]
    argv = vm + run["args"] + ["--world", "world"]
    (work/"java.args").write_text("".join('"' + v.replace("\\", "/") + '"\n' for v in argv), encoding="utf-8")
    env = os.environ.copy()
    env.pop("MOD_CLASSES", None)
    console = work/"test-output.log"
    with console.open("wb") as output:
        result = subprocess.run([str(jdk/"bin"/"java"), "@java.args"], cwd=work,
                                env=env, stdout=output, stderr=subprocess.STDOUT, timeout=210)
    log = console.read_text(encoding="utf-8", errors="replace")
    marker = next((s for s in log.splitlines() if "AFTERGLOW_COMBAT_OK" in s), "")
    world_marker = next((s for s in log.splitlines() if "AFTERGLOW_WORLD_CLICK_OK" in s), "")
    ship_marker = next((s for s in log.splitlines() if "AFTERGLOW_SHIP_OK" in s), "")
    auto_marker = next((s for s in log.splitlines() if "AFTERGLOW_AUTO_OK" in s), "")
    passed = f"All {3 if args.copycats else 2} required tests passed"
    if result.returncode or not marker or not world_marker or (args.copycats and not ship_marker) or passed not in log or (args.twilight and ("twilight_forest" not in ship_marker or not auto_marker)):
        print(log[-5500:])
        raise SystemExit(f"GameTest did not pass, inspect {console}")
    digest = hashlib.sha256(target.read_bytes()).hexdigest()
    summary = (f"{target.name} SHA-256 {digest}\nNeoForge {VERSION}, GameTest fixtures, fake players\n"
               f"Flight stack present: {bool(args.flight_mods)}\n{marker}\n{world_marker}\n{ship_marker}\n{auto_marker}\n{passed}\n")
    print(summary)
    (work/"verified.txt").write_text(summary, encoding="utf-8")


if __name__ == "__main__":
    main()
