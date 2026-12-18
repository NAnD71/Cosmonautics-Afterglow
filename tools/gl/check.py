"""Run after tools/offline.py check, using 1.21.1 LWJGL 3.3.3 Windows natives from an existing game."""
from pathlib import Path
import os, sys, subprocess, zipfile, hashlib
root=Path(__file__).resolve().parents[2]
jdk=Path(sys.argv[1])
libs=Path(sys.argv[2])
work=root/'build/gl-probe2'
work.mkdir(exist_ok=True,parents=True)
native=work/'native'
native.mkdir(exist_ok=True)
cp=max((p for p in (root/'run-test').glob('probe-*/classpath.txt') if p.with_name('java.args').is_file()),
       key=lambda p:p.stat().st_mtime,default=None)
if cp is None:
    raise RuntimeError("Run tools/offline.py check first to prepare a NeoForge classpath.")
files=cp.read_text(encoding='utf-8').splitlines()
params=[v.strip('"') for v in cp.with_name('java.args').read_text(encoding='utf-8').splitlines()]
files+=params[params.index('-p')+1].split(os.pathsep)
for name in ['lwjgl','lwjgl-opengl','lwjgl-glfw','lwjgl-stb','lwjgl-jemalloc','lwjgl-freetype','lwjgl-tinyfd']:
    f=libs/'org/lwjgl'/name/'3.3.3'/(name+'-3.3.3-natives-windows.jar')
    if not f.is_file():
        raise FileNotFoundError(f)
    with zipfile.ZipFile(f) as archive:
        for entry in archive.namelist():
            if entry.startswith('windows/x64/') and entry.endswith('.dll'):
                (native/Path(entry).name).write_bytes(archive.read(entry))
jar=root/'build/libs/afterglow-1.21.1-0.1.2.jar'
def run(tool,flags):
    args=work/(tool+'.args')
    args.write_text(''.join('"'+str(p).replace(chr(92),'/')+'"\n' for p in flags),encoding='utf8')
    with (work/(tool+'.log')).open('wb') as log:
        result=subprocess.run([str(jdk/'bin'/tool),'@'+args.name],cwd=work,
                              stdout=log,stderr=subprocess.STDOUT,timeout=35)
    output=(work/(tool+'.log')).read_text(encoding='utf-8',errors='replace')
    print(output,flush=True)
    result.check_returncode()
    return output
run('javac',['-proc:none','-encoding','UTF-8','--release','21','-cp',os.pathsep.join(files),
             '-d',work,root/'tools/gl/ShaderCheck.java'])
digest=hashlib.sha256(jar.read_bytes()).hexdigest()
debug=['-Dorg.lwjgl.util.Debug=true','-Dorg.lwjgl.util.DebugLoader=true'] if '--debug' in sys.argv else []
log=run('java',['-Dfile.encoding=UTF-8',*debug,
                '-Dterminal.jline=false','-Dterminal.ansi=false','-Dorg.jline.terminal.exec=false',
                '-Djava.io.tmpdir='+str(work),'-Dorg.lwjgl.librarypath='+str(native),
                '-cp',os.pathsep.join([str(work)]+files),'ShaderCheck',jar])
if 'Minecraft ShaderInstance linked successfully' not in log:
    raise RuntimeError("The GL test did not complete")
(work/'verified.txt').write_text(f'{jar.name} SHA-256 {digest}\n'+log,encoding='utf-8')
