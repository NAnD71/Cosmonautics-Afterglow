"""Render near-orbit views with the two shipped GLSL programs. Needs ModernGL, Pillow and numpy."""
from pathlib import Path
import json
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "build/gl"))
import moderngl as gl
from PIL import Image
import numpy as np

ASSETS = ROOT / "src/main/resources/assets/afterglow"
CORE = ASSETS / "shaders/core/orbit"
VAULT = ROOT / "tools/live/bliss/assets/afterglow_bliss/shaders/core/vault"
SIZE = (1280, 720)
ctx = gl.create_standalone_context(require=330)
ctx.enable(gl.BLEND)
ctx.blend_func = gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA
print(ctx.info["GL_RENDERER"])
fb = ctx.simple_framebuffer(SIZE, components=3)
fb.use()

def shader(stem):
    return ctx.program(vertex_shader=stem.with_suffix(".vsh").read_text(),
                       fragment_shader=stem.with_suffix(".fsh").read_text())

def rgb(s):
    return tuple(v / 255. for v in bytes.fromhex(s[1:]))

def unit(v):
    return v / np.linalg.norm(v)

def texture(name):
    with Image.open(ASSETS / name) as im:
        return ctx.texture(im.size, 3, im.convert("RGB").tobytes(), alignment=1)

def matrix(u, m):
    u.write(np.asarray(m.T, dtype="f4").tobytes())

# A narrow angle above the local tangent includes both the limb and the surface.
def render(stem, planet, radius, lon, lat, box=0, style=None, night=False, control=False):
    program = shared if control else programs[stem]
    pos = np.array([np.sin(lon)*np.cos(lat),np.sin(lat),np.cos(lon)*np.cos(lat)])
    right = np.array([np.cos(lon),0.,-np.sin(lon)])
    tangent = np.cross(pos,right)
    pitch = np.arccos(1./radius) + .215
    fwd = tangent*np.cos(pitch)-pos*np.sin(pitch)
    view = np.eye(4)
    view[:3,:3] = [right,np.cross(right,fwd),-fwd]
    proj = np.array([[1.38*SIZE[1]/SIZE[0],0,0,0],[0,1.38,0,0],[0,0,-1.0001,-.02],[0,0,-1.,0]])
    corners = [(-1,-1),(1,-1),(1,1),(-1,-1),(1,1),(-1,1)]
    if stem == CORE:
        matrix(program["ModelViewMat"],np.eye(4))
        matrix(program["View"],view)
        matrix(program["ProjMat"],proj)
        v = ctx.buffer(np.array([view[:3,:3].T @ [x/proj[0,0],y/proj[1,1],-1] for x,y in corners],dtype="f4"))
        mesh = ctx.simple_vertex_array(program,v,"Position")
    else:
        matrix(program["View"],np.linalg.inv(proj @ view))
        matrix(program["Project"],np.eye(4))
        v = ctx.buffer(np.array([[x,y,0,-1,-1] for x,y in corners],dtype="f4"))
        mesh = ctx.simple_vertex_array(program,v,"Position","UV0")
    profile = json.loads((ASSETS / f"afterglow_sky/{planet}.json").read_text())
    surface = texture(profile["texture"].split(":")[1])
    material = None
    if "Sampler4" in program:
        material = texture(VAULT.parents[2] / "textures/surface" / (planet + ".png"))
        material.use(4)
        program["Sampler4"].value = 4
    ring = profile.get("ring")
    sun = unit(-.73*right + .24*tangent + (-.8 if night else .56)*pos)
    values = dict(Mode=0, Alpha=1., Surface=1., Origin=pos*radius, Spin=(0,0,0,1),
                  Halo=rgb(profile["atmosphere"]), Sun=sun, Box=box,
                  Belt=(ring["inner"],ring["outer"],np.radians(ring["tilt"]),ring["pitch"]) if ring else (0,0,0,0),
                  BeltColor=rgb(ring["color"]) if ring else (1,1,1),
                  Relief=style if style is not None else ["atlas","ocean","volcanic","forest"].index(profile["relief"]))
    for k,value in values.items():
        program[k].value = value
    ctx.clear()
    sky.use(0)
    mesh.render()
    program["Mode"].value = 1
    surface.use(0)
    mesh.render()
    a = np.frombuffer(fb.read(),dtype=np.uint8).reshape(SIZE[1],SIZE[0],3)[::-1]
    if material is not None: material.release()
    surface.release()
    mesh.release()
    v.release()
    assert ctx.error == "GL_NO_ERROR"
    return a

def terrain_code(stem):
    src = stem.with_suffix(".fsh").read_text()
    return src[src.index("// BEGIN LOW ORBIT"):src.index("// END LOW ORBIT")]

# Check the shared terrain exactly, then render the extra client material in a separate pass.
detail = "    rocks=lithosphere(rocks,n,travel,pixel,light,sea,Relief);\n"
assert terrain_code(CORE) == terrain_code(VAULT).replace(detail,"").replace(", float travel) {",") {")
shared = ctx.program(vertex_shader=VAULT.with_suffix(".vsh").read_text(),
                     fragment_shader=VAULT.with_suffix(".fsh").read_text().replace(detail,""))
programs = {k:shader(k) for k in (CORE, VAULT)}
sky = texture("textures/sky/rift.png")
out = Path(sys.argv[1]) if len(sys.argv)>1 else ROOT / "preview"
out.mkdir(exist_ok=True)
for name, args in [
    ("verdigris", ("verdigris",1.027,1.7,.14)),
    ("cinnabar", ("cinnabar",1.12,-1.18,.33)),
    ("gloam", ("gloam",1.037,.1,.08)),
    ("polar", ("verdigris",1.027,0.,1.566)),
    ("seam", ("cinnabar",1.12,0.,-.24)),
    ("box", ("gloam",1.035,0.,0.,1)),
    ("night", ("verdigris",1.027,1.7,.14,0,1,True)),
    ("atlas", ("gloam",1.037,.1,.08,0,0)),
    ("far", ("gloam",2.25,.1,.08)),
]:
    a,b = (render(k,*args) for k in (CORE, VAULT))
    baseline = render(VAULT,*args,control=True)
    error = np.abs(a.astype(float)-baseline).mean()
    change = np.abs(b.astype(float)-baseline).mean()
    print(name,"material diff",round(change,4))
    if name in ("atlas","far"): assert change < .01
    if name in ("verdigris","gloam","cinnabar"): assert change > .001
    print(name, "mean diff", round(error,3), "luma", round(a.mean(),1))
    assert a.std() > 3 and error < .6
    if name in ("verdigris","cinnabar","gloam"):
        Image.fromarray(b).save(out / f"detail-{name}.jpg", quality=95, subsampling=0)
        Image.fromarray(a).save(out / f"low-{name}.jpg", quality=95, subsampling=0)
    if name == "far":
        assert np.array_equal(a,render(CORE,*args,style=0))
