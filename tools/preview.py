"""Off-screen regression render with the same orbital shaders and textures as the JAR.
Camera placements are for art review. This deliberately does not claim to simulate a Minecraft client."""
import json,sys
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "build/gl"))
import moderngl as gl
from PIL import Image
import numpy as np
ctx=gl.create_standalone_context(require=330)
print(ctx.info["GL_RENDERER"])
ASSETS=ROOT/"src/main/resources/assets/afterglow"
SHADERS=ASSETS/"shaders/core"
program=ctx.program(vertex_shader=(SHADERS/"orbit.vsh").read_text(),fragment_shader=(SHADERS/"orbit.fsh").read_text())
data=json.loads((SHADERS/"orbit.json").read_text())
for u in data['uniforms']:
    program[u['name']].value=u['values'][0] if u['count']==1 else tuple(u['values'])
# Unit directional cube, using exactly the same projection and winding as in Afterglow.
pos=[]
for n in range(3):
    for side in (-1,1):
        for a,b in [(-1,-1),(-1,1),(1,1),(-1,-1),(1,1),(1,-1)]:
            pos.append(np.roll([side,a,b],n))
v=ctx.buffer(np.array(pos,dtype='f4').tobytes())
mesh=ctx.simple_vertex_array(program,v,'Position')
ctx.enable(gl.BLEND)
ctx.blend_func=gl.SRC_ALPHA,gl.ONE_MINUS_SRC_ALPHA
out=ROOT/'preview'
out.mkdir(exist_ok=True)
tex={}
def use(key):
    if key not in tex:
        img=Image.open(ASSETS/key)
        tex[key]=ctx.texture(img.size,3,img.tobytes(),alignment=1)
    tex[key].use(0)
def rgb(h):
    return tuple(k/255. for k in bytes.fromhex(h[1:]))
def scene(name,shape,primary,moon,angle,view=None,sun=None,stream=None):
    w,h=1920,1080
    fb=ctx.simple_framebuffer((w,h),components=3)
    fb.use()
    ctx.clear()
    perspective=np.array([[1.34*h/w,0,0,0],[0,1.34,0,0],[0,0,-1.0001,-.02],[0,0,-1,0]],dtype='f4')
    program["ProjMat"].write(perspective.T.tobytes())
    program["View"].write(np.array(view if view is not None else np.eye(4),dtype='f4').T.tobytes())
    program["Mode"].value=0
    program["Box"].value=shape
    use("textures/sky/rift.png")
    mesh.render()
    program["Mode"].value=1
    bodies=[('cinnabar',moon), ('gloam' if name=='gloam' else 'verdigris',primary)]
    for key,p in sorted(bodies,key=lambda b: (np.linalg.norm(b[1])*(3/14 if b[0]=='cinnabar' else 1)) if b[1] is not None else 0,reverse=True):
        if p is None: continue
        info=json.loads((ASSETS/f'afterglow_sky/{key}.json').read_text())
        use(info["texture"].split(':')[1])
        program["Relief"].value=["atlas","ocean","volcanic","forest"].index(info.get("relief","atlas"))
        q=np.array([0,np.sin(angle*.5),0,np.cos(angle*.5)])
        program['Spin'].value=q
        rot=np.array([[np.cos(angle),0,np.sin(angle)],[0,1,0],[-np.sin(angle),0,np.cos(angle)]])
        program['Origin'].value=rot@np.array(p)
        program['Sun'].value=rot@np.array([-.92,.46,.24] if sun is None else sun)
        program['Halo'].value=rgb(info['atmosphere'])
        belt=info.get('ring')
        program['Belt'].value=(belt['inner'],belt['outer'],np.radians(belt['tilt']),belt['pitch']) if belt else (0,0,0,0)
        if belt: program['BeltColor'].value=rgb(belt['color'])
        mesh.render()
    raw=fb.read()
    if stream is not None:
        stream.write(raw)
    if name:
        Image.frombytes('RGB',fb.size,raw).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(out/(name+'.png'))
    fb.release()
    assert ctx.error=='GL_NO_ERROR'
scene("orbit",0,[-.88,-.15,3.28],[6.55,-3.02,8.2],.05)
scene("approach",0,[-.16,.95,1.31],[-5.9,-3.12,9.6],.62)
scene("cube",1,[-1.48,.08,3.50],[5.8,-2.75,8.2],-.32)
scene("night",0,None,None,0)
scene("gloam",0,[.68,.32,1.91],None,-1.06,sun=[.76,.42,.39])

if "--video" in sys.argv:
    import imageio_ffmpeg, subprocess
    from math import sin,cos,asin
    def unit(v):
        return v/np.linalg.norm(v)
    encoder=subprocess.Popen([imageio_ffmpeg.get_ffmpeg_exe(), "-hide_banner", "-loglevel", "error", "-y",
        "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "1920x1080", "-r", "30", "-i", "pipe:0",
        "-vf","vflip","-an","-vcodec","libx264","-threads","5","-preset","fast","-crf","16",
        "-pix_fmt","yuv420p","-movflags","+faststart", str(out/"afterglow-flight.mp4")],stdin=subprocess.PIPE)
    frames=480
    for k in range(frames):
        t=k/(frames-1)
        s=.5*t+.5*t*t*(3.-2.*t)
        lon=-.59+1.16*s
        lat=.31-.16*s
        radius=1.047+4.94*(1-s)**2.26
        eye=np.array([sin(lon)*cos(lat),sin(lat),cos(lon)*cos(lat)])*radius
        # Cinematic, time-compressed approach, using two relative body sizes and the moon's orbital distance.
        satellite=3.75*np.array([sin(-1.28+.18*s),0,cos(-1.28+.18*s)])
        aim=unit(-eye)
        right=unit(np.cross(aim,[0,1,0]))
        up=unit(np.cross(right,aim))
        yaw=-.22*(1-s)
        pitch=asin(1/radius)*(.06+.91*s**2)
        fwd=unit((cos(yaw)*aim+sin(yaw)*right)*cos(pitch)+sin(pitch)*up)
        right=unit(np.cross(fwd,up))
        screen=np.eye(4)
        screen[:3,:3]=np.array([right,np.cross(right,fwd),-fwd])
        scene('descent' if k==479 else None,0,eye,(eye-satellite)*14/3,.15+.10*s,screen,[-.69,.42,.59],encoder.stdin)
    encoder.stdin.close()
    assert encoder.wait()==0
    print("Rendered",frames,"frames")
