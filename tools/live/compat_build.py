"""Compile with JDK 21 and a remapped NeoForge classpath, one file per line."""
import os
from pathlib import Path
import sys
import subprocess
import tempfile
import zipfile

root = Path(__file__).resolve().parent
artifacts = {'bliss':'afterglow-bliss-experiment-0.2.13.jar',
             'shiplight':'sable-ship-lights-1.21.1-1.0.2.jar'}
choice = sys.argv[2] if len(sys.argv)>2 else next(k for k in artifacts if (root/k).is_dir())
jar = artifacts[choice]
src = root / choice
cp = os.pathsep.join(Path(sys.argv[1]).read_text(encoding='utf-8-sig').splitlines())
with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    args = work / 'cp.args'
    args.write_text('-cp "' + cp.replace(chr(92), '/') + '"\n',encoding='utf8')
    subprocess.run(['javac', '@'+str(args), '-J-Dfile.encoding=UTF-8', '-encoding','UTF-8','--release','21','-proc:none','-processorpath',str(work),
                    '-d',str(work),*sorted(src.glob('*.java'))], check=True)
    with zipfile.ZipFile(jar,'x',zipfile.ZIP_DEFLATED) as out:
        out.write(root.parents[1]/'LICENSE','LICENSE')
        for f in work.rglob('*.class'):
            out.write(f,f.relative_to(work))
        out.write(src/'neoforge.mods.toml','META-INF/neoforge.mods.toml')
        for f in src.iterdir():
            if f.suffix in ('.json','.glsl'):
                out.write(f,f.name)
        for f in (src/'assets').rglob('*'):
            if f.is_file():
                out.write(f,f.relative_to(src))
