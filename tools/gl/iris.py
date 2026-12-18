"""Check rendering decisions against installed NeoForge Iris and Sodium binaries."""
from pathlib import Path
import sys, os, subprocess, shutil, hashlib, zipfile
root=Path(__file__).resolve().parents[2]
jdk=Path(sys.argv[1])
mods=Path(sys.argv[2])
work=root/'build/iris-check'
work.mkdir(exist_ok=True,parents=True)
cp=max((root/'run-test').glob('probe-*/classpath.txt'),key=lambda p:p.stat().st_mtime)
files=cp.read_text(encoding='utf-8').splitlines()
params=[v.strip('"') for v in cp.with_name('java.args').read_text(encoding='utf-8').splitlines()]
files+=params[params.index('-p')+1].split(os.pathsep)
for pattern,out in [('*iris-neoforge-1.8.14*.jar','iris.jar'),('*sodium-neoforge-0.8.13*.jar','sodium.jar')]:
    shutil.copyfile(next(mods.glob(pattern)),work/out)
    files.append(str(work/out))
    with zipfile.ZipFile(work/out) as bundle:
        for name in bundle.namelist():
            if name.startswith('META-INF/jarjar/') and name.endswith('.jar'):
                child=work/Path(name).name
                child.write_bytes(bundle.read(name))
                files.append(str(child))
jar=root/'build/libs/afterglow-1.21.1-0.1.2.jar'
files += [str(jar),str(work)]
(work/'class.args').write_text('-cp "'+os.pathsep.join(files).replace(chr(92),'/')+'"\n')
def run(*cmd):
    p=subprocess.run([str(jdk/'bin'/cmd[0]),'@class.args',*cmd[1:]],cwd=work,timeout=45,
                     stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    txt=p.stdout.decode('utf-8','replace')
    print(txt)
    p.check_returncode()
    return txt
run('javac','-proc:none','-encoding','UTF-8','-d',str(work),str(root/'tools/gl/IrisCheck.java'))
summary=jar.name+" SHA-256 "+hashlib.sha256(jar.read_bytes()).hexdigest()+"\n"
for mode in ['pack','off','split']:
    summary+=run('java','-Dterminal.jline=false','-Dorg.jline.terminal.exec=false','-Dafterglow.shaders='+mode,'IrisCheck',mode)
(work/'verified.txt').write_text(summary,encoding='utf8')
