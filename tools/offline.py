"""Build against a warm local Gradle cache and exercise the Minecraft data loader offline."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
VERSION = "21.1.268"
MC = "1.21.1"
GRADLE = "9.2.1"
OUTPUT = ROOT / "build" / "libs" / "afterglow-1.21.1-0.1.2.jar"
COSMONAUTICS = ROOT / "deps" / "cosmonautics-26.12.310.jar"
UPSTREAM_SHA256 = "3f746985724f18159d55eec18ad226c69b32a0b9077e11cbf6f5245f0c54d950"
ART = ROOT / "build" / "moddev" / "artifacts"
FLIGHT_DEPS = {
    "create-1.21.1-6.0.10.jar": "ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a",
    "create-aeronautics-bundled-1.21.1-1.3.2.jar": "a3f330d4757640f8715d991a43eedb826e4d0e51558d859c843ae6693bd35f1e",
    "sable-neoforge-1.21.1-2.0.6.jar": "9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2",
}


def require(path):
    if not path.is_file():
        raise FileNotFoundError(str(path))
    return path


def choose_jdk(explicit):
    roots = [explicit] if explicit else [os.getenv("JAVA_HOME"), r"C:\Program Files\Java\jdk-21"]
    for root in filter(None, roots):
        home = Path(root)
        release = home / "release"
        if release.is_file() and 'JAVA_VERSION="21' in release.read_text(encoding="utf-8"):
            return home.resolve()
    raise RuntimeError("Select JDK 21 with --jdk.")


def stage_artifacts(source):
    defaults = [ART, ROOT.parent / "ports" / "neoforge-1.21.1" / "build" / "moddev" / "artifacts"]
    sources = [source.resolve()] if source else defaults
    ART.mkdir(parents=True, exist_ok=True)
    files = []
    for suffix in ("", "-client-extra-aka-minecraft-resources"):
        name = f"neoforge-{VERSION}{suffix}.jar"
        item = next((p / name for p in sources if (p / name).is_file()), None)
        if item is None:
            raise FileNotFoundError(f"Provide --artifacts pointing to a prior ModDevGradle build with {name}")
        if item.resolve() != (ART / name).resolve():
            shutil.copyfile(item, ART / name)
        files.append(ART / name)
    return files


def build(jdk, cache):
    if hashlib.sha256(require(COSMONAUTICS).read_bytes()).hexdigest() != UPSTREAM_SHA256:
        raise ValueError(f"Unexpected contents in {COSMONAUTICS.name}, expected SHA-256 {UPSTREAM_SHA256}")
    launcher = "gradle.bat" if os.name == "nt" else "gradle"
    binary = next((cache / "wrapper" / "dists" / f"gradle-{GRADLE}-bin").glob(
        f"*/gradle-{GRADLE}/bin/{launcher}"), None)
    if not binary:
        raise FileNotFoundError(f"Gradle {GRADLE} not found in {cache}/wrapper/dists")
    env = dict(os.environ, JAVA_HOME=str(jdk), GRADLE_RO_DEP_CACHE=str(cache / "caches"),
               GRADLE_USER_HOME=str(ROOT / ".gradle" / "offline-home"))
    subprocess.run([str(binary), "--no-daemon", "--offline", "-x", "createMinecraftArtifacts", "jar"],
                   cwd=ROOT, env=env, check=True)
    with zipfile.ZipFile(require(OUTPUT)) as z:
        for n in ("dev/afterglow/Afterglow.class", "META-INF/neoforge.mods.toml", "afterglow.mixins.json"):
            z.getinfo(n)
    print(f"Built {OUTPUT}", flush=True)


def launch(args, jdk, cache, artifacts):
    modules = cache / "caches" / "modules-2" / "files-2.1"
    def jar(name):
        group, artifact, version, *classifier = name.split(":")
        filename = "-".join([artifact, version, *classifier]) + ".jar"
        result = next((modules / group / artifact / version).glob("*/" + filename), None)
        if not result:
            raise FileNotFoundError(f"Missing {name} in {modules}")
        return result

    manifest = cache / "caches" / "neoformruntime" / "artifacts" / f"minecraft_{MC}_version_manifest.json"
    vanilla = json.loads(require(manifest).read_text(encoding="utf-8"))
    with zipfile.ZipFile(jar(f"net.neoforged:neoforge:{VERSION}:userdev")) as z:
        cfg = json.loads(z.read("config.json"))
    run = cfg["runs"]["data"]
    boot = [jar(x) for x in cfg["modules"]]
    libraries = {}
    for name in cfg["libraries"] + [lib["name"] for lib in vanilla["libraries"]]:
        parts = name.split(":")
        if len(parts) > 3 and parts[3] != "api":
            continue  # Server data loading never needs LWJGL or epoll natives.
        libraries.setdefault(tuple(parts[:2]), name)
    cp = [jar(n) for n in libraries.values() if n not in cfg["modules"]] + artifacts
    test = ROOT / "run-test"
    test.mkdir(exist_ok=True)
    work = Path(tempfile.mkdtemp(prefix="probe-", dir=test))
    print(f"Validation directory: {work}", flush=True)
    mods = work / "mods"
    mods.mkdir()
    classes = work / "probe"
    classes.mkdir()
    probe = ROOT / "tools" / "probe"
    javac = [str(jdk / "bin" / "javac"), "-encoding", "UTF-8", "-proc:none", "--release", "21",
             "-cp", os.pathsep.join(map(str, cp + boot)), "-d", str(classes),
             str(probe / "Probe.java"), str(probe / "ExampleChecks.java")]
    subprocess.run(javac, cwd=work, check=True)
    with zipfile.ZipFile(mods / "afterglow-probe.jar", "w") as z:
        z.write(probe / "neoforge.mods.toml", "META-INF/neoforge.mods.toml")
        for p in classes.rglob("*.class"):
            z.write(p, p.relative_to(classes).as_posix())
    packs = work / "datapacks"
    packs.mkdir()
    if args.action == "check":
        shutil.copyfile(OUTPUT, mods / OUTPUT.name)
        if args.flight_mods:
            for name, digest in FLIGHT_DEPS.items():
                source = next((p for p in args.flight_mods.glob("*" + name) if p.is_file()
                               and hashlib.sha256(p.read_bytes()).hexdigest() == digest), None)
                if not source:
                    raise FileNotFoundError(f"Need a matching {name} (SHA-256 {digest}) in --flight-mods")
                shutil.copyfile(source, mods / name)
            shutil.copyfile(COSMONAUTICS, mods / COSMONAUTICS.name)
        pack = args.example.resolve()
        require(pack / "pack.mcmeta")
        with zipfile.ZipFile(packs / "example.zip", "w") as z:
            z.write(pack / "pack.mcmeta", "pack.mcmeta")
            for p in sorted((pack / "data").rglob("*")):
                if p.is_file():
                    z.write(p, p.relative_to(pack).as_posix())
    pathfile = work / "classpath.txt"
    pathfile.write_text("\n".join(map(str, cp)) + "\n", encoding="utf-8")
    vm = [s.replace("{modules}", os.pathsep.join(map(str, boot))) for s in run["jvmArgs"]]
    for k, v in run["props"].items():
        vm.append(f"-D{k}=" + v.replace("{minecraft_classpath_file}", str(pathfile)))
    (work / "tmp").mkdir()
    (work / "home").mkdir()
    vm += ["-Xmx3G", "-XX:ActiveProcessorCount=4", "-Dfile.encoding=UTF-8",
           f"-Djava.io.tmpdir={work / 'tmp'}", f"-Duser.home={work / 'home'}",
           "-Dterminal.jline=false", "-Dterminal.ansi=false", "-Dorg.jline.terminal.exec=false",
           "-cp", os.pathsep.join(map(str,cp)), run["main"]]
    # Do not pass any asset options. We load server data only.
    cli = run["args"]
    for key in ("--assetIndex", "--assetsDir"):
        idx = cli.index(key)
        del cli[idx:idx+2]
    cli += ["--mod", "afterglow_probe", "--server"]
    argvfile = work / "java.args"
    argvfile.write_text("".join('"' + v.replace("\\", "/") + '"\n' for v in vm + cli), encoding="utf-8")
    env = os.environ.copy()
    env.pop("MOD_CLASSES", None)
    subprocess.run([str(jdk / "bin" / "java"), "@java.args"], cwd=work, env=env, check=True, timeout=240)
    result = require(work / "world-checks.txt").read_text(encoding="utf-8")
    print(result, flush=True)
    if args.action == "check":
        with zipfile.ZipFile(OUTPUT) as z:
            conf = json.loads(z.read("afterglow.mixins.json"))
        mixins = [conf["package"] + "." + name for key in ("mixins", "client", "server")
                  for name in conf.get(key, [])]
        asm = os.pathsep.join(str(j) for j in boot if j.name.startswith("asm-"))
        check_base = [str(jdk / "bin" / "java"), "-cp", asm, str(probe / "MixinChecks.java"), str(OUTPUT)]
        checks = [*check_base, str(COSMONAUTICS), *(m for m in mixins if not m.endswith(".IrisMixin"))]
        verified = subprocess.run(checks, cwd=work, text=True, stdout=subprocess.PIPE, check=True).stdout
        iris = next(args.flight_mods.glob("*iris-neoforge-1.8.14*.jar"), None) if args.flight_mods else None
        if iris:
            cmd = [*check_base, str(iris.resolve()), conf["package"]+".IrisMixin"]
            verified += subprocess.run(cmd, cwd=work, text=True, stdout=subprocess.PIPE, check=True).stdout
        print(verified, flush=True)
        result += verified
    log = require(work / "logs" / "latest.log").read_text(encoding="utf-8", errors="replace")
    errors = [line for line in log.splitlines() if "/ERROR]" in line or "/FATAL]" in line]
    if errors:
        raise RuntimeError("NeoForge logged errors:\n" + "\n".join(errors))
    (work / "verified.txt").write_text(result, encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["build", "check", "probe"])
    parser.add_argument("--jdk", type=Path)
    parser.add_argument("--cache", type=Path, default=Path(os.getenv("GRADLE_USER_HOME", Path.home()/".gradle")))
    parser.add_argument("--artifacts", type=Path)
    parser.add_argument("--example", type=Path, default=ROOT / "example")
    parser.add_argument("--flight-mods", type=Path, help="Also verify the pinned Create, Sable, Aeronautics and Cosmonautics stack")
    args = parser.parse_args()
    java_home = choose_jdk(args.jdk)
    gradle_home = args.cache.resolve()
    artifacts = stage_artifacts(args.artifacts)
    if args.action != "probe":
        build(java_home, gradle_home)
    if args.action != "build":
        launch(args, java_home, gradle_home, artifacts)
