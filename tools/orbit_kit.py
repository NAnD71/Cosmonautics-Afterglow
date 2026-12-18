"""Assemble the client test kit from the local 1.21.1 build. No third-party mods."""
from hashlib import sha256
import zipfile
from package import ROOT, BUILD, OUT, DOCS, PICS, JAR, RELEASE, archive, pack, files

BLISS_VERSION = "0.2.16"

def kit():
    OUT.mkdir(exist_ok=True)
    entries = {name: ROOT / name for name in (*DOCS, *PICS)}
    ui = {name: ROOT/"example/aui"/name for name in ("pack.mcmeta", "README.md")}
    for page in ("flight", "atlas"):
        template = f"assets/apricityui/apricity/afterglow/{page}.html"
        ui[template] = ROOT/"tools/live/bliss"/template
    resource = OUT/"Afterglow-AUI-Example.zip"
    archive(resource, ui)
    entries["optional/resourcepacks/"+resource.name] = resource
    entries["example/aui/README.md"] = ui["README.md"]
    for folder, name, target in [
        ("example", "Afterglow-Planets.zip", "datapacks"),
        ("compat/twilightforest", "Afterglow-Twilight.zip", "optional"),
    ]:
        pack(folder, name)
        entries[f"{target}/{name}"] = OUT / name
    for folder, file, marker in [
        ("mods", JAR, "dev/afterglow/client/OrbitStyle.class"),
        ("optional/client", BUILD/f"libs/afterglow-bliss-experiment-{BLISS_VERSION}.jar", "dev/afterglowbliss/Vault.class"),
        ("optional/client", BUILD/"libs/sable-ship-lights-1.21.1-1.0.2.jar", "shiplight.mixins.json")
    ]:
        with zipfile.ZipFile(file) as z:
            if z.testzip() or marker not in z.namelist() or any(n.endswith(".jar") for n in z.namelist()):
                raise ValueError(f"Unexpected contents in {file}")
            if file == JAR:
                for src in files(ROOT/"src/main/resources"):
                    if z.read(src.relative_to(ROOT/"src/main/resources").as_posix()) != src.read_bytes():
                        raise ValueError(f"Outdated resource {src}")
            else:
                parts = ROOT/"tools/live"/("bliss" if "bliss" in file.name else "shiplight")
                for src in files(parts):
                    if src.suffix in (".json",".glsl",".vsh",".fsh",".png",".mcmeta",".html"):
                        if z.read(src.relative_to(parts).as_posix()) != src.read_bytes():
                            raise ValueError(f"Outdated resource {src}")
        entries[f"{folder}/{file.name}"] = file
    for folder in ["example/data", "compat/twilightforest", "src/main/java", "src/main/resources/data", "src/main/resources/assets/afterglow/afterglow_sky"]:
        entries.update({p.relative_to(ROOT).as_posix():p for p in files(ROOT/folder)})
    for name in ["example/pack.mcmeta","tools/live/bliss/BlissBridge.java"]:
        entries[name] = ROOT / name
    sums = OUT / (RELEASE+f"-bliss-{BLISS_VERSION}-files.sha256")
    sums.write_bytes("".join(sha256(f.read_bytes()).hexdigest()+"  "+n+"\n"
                       for n,f in sorted(entries.items())).encode())
    entries["SHA256SUMS.txt"] = sums
    result = OUT / (RELEASE+f"-bliss-{BLISS_VERSION}.zip")
    archive(result, entries)
    print(result.name, result.stat().st_size, sha256(result.read_bytes()).hexdigest())

if __name__ == "__main__":
    kit()
