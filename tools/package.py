"""Build an install kit and complete extension sources from verified binaries (no upstream mods)."""
from pathlib import Path
import hashlib, io, json, zipfile, shutil

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT/"build"
OUT = ROOT/"dist"
JAR = BUILD/"libs/afterglow-1.21.1-0.1.2.jar"
DIGEST = hashlib.sha256(JAR.read_bytes()).hexdigest()
RELEASE = "Afterglow-0.1.2-1.21.1"
DOCS = ("README.md", "PLANETS.md", "STRUCTURE.md", "COMPAT.md", "LICENSE")
PICS = tuple("preview/"+n+".png" for n in ("orbit","observatory","gloam","cube")) + tuple(
    "preview/"+p.name for p in sorted((ROOT/"preview").glob("low-*.jpg")))

def files(directory):
    return [p for p in sorted(directory.rglob("*")) if p.is_file() and "__pycache__" not in p.parts]

def tree(directory):
    return {p.relative_to(ROOT).as_posix():p for p in files(ROOT/directory)}

def archive(path,entries):
    with zipfile.ZipFile(path,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for name,p in sorted(entries.items()):
            assert not name.startswith("/") and ".." not in Path(name).parts
            meta=zipfile.ZipInfo(name,(2026,12,18,0,0,0))
            meta.external_attr=(0o100755 if name=="gradlew" else 0o100644)<<16
            z.writestr(meta,p.read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
    with zipfile.ZipFile(path) as z:
        assert not z.testzip()

def pack(folder,name):
    root=ROOT/folder
    entries={p.relative_to(root).as_posix():p for p in files(root/"data")}
    entries["pack.mcmeta"]=root/"pack.mcmeta"
    for key,p in entries.items():
        if key.endswith((".json",".mcmeta")): json.loads(p.read_text(encoding="utf-8"))
    archive(OUT/name,entries)

def recent(kind):
    for f in sorted((ROOT/"run-test").glob(kind+"-*/verified.txt"),key=lambda f:f.stat().st_mtime,reverse=True):
        jar=f.parent/"mods"/JAR.name
        if not jar.exists() or hashlib.sha256(jar.read_bytes()).hexdigest()!=DIGEST: continue
        tag="AFTERGLOW_AUTO_OK" if kind=="combat" else "Mixin verified dev/afterglow/mixin/IrisMixin"
        if tag in f.read_text(encoding="utf8"): return f
    raise RuntimeError("Run the full "+kind+" checks for the current JAR first")

def compare_pack(candidate,original):
    with zipfile.ZipFile(candidate) as a, zipfile.ZipFile(original) as b:
        assert sorted(a.namelist())==sorted(b.namelist())
        assert all(a.read(name)==b.read(name) for name in a.namelist())

def main():
    OUT.mkdir(exist_ok=True)
    probe=recent("probe")
    combat=recent("combat")
    pack("example","Afterglow-Planets.zip")
    pack("compat/twilightforest","Afterglow-Twilight.zip")
    compare_pack(OUT/"Afterglow-Planets.zip",probe.parent/"datapacks/example.zip")
    compare_pack(OUT/"Afterglow-Planets.zip",combat.parent/"world/datapacks/afterglow-example.zip")
    compare_pack(OUT/"Afterglow-Twilight.zip",combat.parent/"world/datapacks/gloam.zip")
    with zipfile.ZipFile(JAR) as z:
        assert z.testzip() is None
        for path in files(ROOT/"src/main/resources"):
            assert z.read(path.relative_to(ROOT/"src/main/resources").as_posix())==path.read_bytes()
        assert "LICENSE" in z.namelist() and not any(n.endswith(".jar") for n in z.namelist())
    shutil.copyfile(JAR,OUT/JAR.name)
    evidence={"world.txt":probe, "flight.txt":combat,
              "opengl.txt":BUILD/"gl-probe2/verified.txt","iris.txt":BUILD/"iris-check/verified.txt"}
    checks=[(BUILD/("confirm"+str(i)+".log")).read_text(encoding="utf8") for i in range(3)]
    assert "4791" in checks[0] and "8 arrival forecasts matched" in checks[1] and "PLOT_OK" in checks[2]
    for name in ("opengl.txt","iris.txt"):
        assert DIGEST in evidence[name].read_text(encoding="utf8")
    report=OUT/"verification.txt"
    report.write_text("Afterglow 0.1.2 | SHA-256 "+DIGEST+"\n\n"+"\n".join(
        p.read_text(encoding="utf8").strip()+"\n" for p in evidence.values())+"\n"+"".join(checks),encoding="utf8")
    docs={p:ROOT/p for p in (*DOCS,*PICS)}
    docs["verification.txt"]=report
    source={**docs, **tree("src"), **{k:v for k,v in tree("tools").items() if not k.startswith("tools/live/") or
           k.startswith(("tools/live/bliss/","tools/live/shiplight/")) or k=="tools/live/compat_build.py"}, **tree("gradle/wrapper"), **tree("example/data"),
            **tree("compat/twilightforest")}
    for name in ("build.gradle","settings.gradle","gradle.properties","gradlew","gradlew.bat","example/pack.mcmeta",
                 "example/tests/FlightCheck.java","example/tests/verify_flight.py"):
        source[name]=ROOT/name
    archive(OUT/(RELEASE+"-source.zip"),source)
    kit={**docs, "mods/"+JAR.name:JAR,"datapacks/Afterglow-Planets.zip":OUT/"Afterglow-Planets.zip",
         "optional/Afterglow-Twilight.zip":OUT/"Afterglow-Twilight.zip"}
    # Provide the editable examples referenced by the guides, without any dependency binaries.
    for path,p in source.items():
        if path.startswith(("example/","compat/","src/main/java/","tools/","src/main/resources/assets/afterglow/afterglow_sky/")):
            kit[path]=p
    archive(OUT/(RELEASE+".zip"),kit)
    result=[JAR.name,"Afterglow-Planets.zip","Afterglow-Twilight.zip",RELEASE+".zip",RELEASE+"-source.zip","verification.txt"]
    (OUT/"SHA256SUMS.txt").write_text("".join(hashlib.sha256((OUT/f).read_bytes()).hexdigest()+"  "+f+"\n" for f in result),encoding="utf8")
    for f in result: print(f,(OUT/f).stat().st_size)
if __name__=="__main__": main()
