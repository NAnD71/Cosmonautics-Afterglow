"""Bake our game textures on a GL 3.3 context. Rows run south to north, as read by Minecraft."""
from pathlib import Path
import sys
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "build/gl"))
import moderngl as gl
from PIL import Image
ctx=gl.create_standalone_context(require=330)
program=ctx.program(vertex_shader="""#version 330
out vec2 uv;
void main(){
    uv=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
    gl_Position=vec4(uv*2.-1.,0.,1.);
}""",fragment_shader=(ROOT/"tools/bake.frag").read_text(encoding="utf-8"))
mesh=ctx.vertex_array(program, [])
for layer,name,width in [(0,"sky/rift",4096),(1,"planet/verdigris",2048),(2,"planet/cinnabar",1024),(3,"planet/gloam",2048)]:
    if len(sys.argv)>1 and name != sys.argv[1]: continue
    target=ROOT/"src/main/resources/assets/afterglow/textures"/(name+".png")
    target.parent.mkdir(parents=True,exist_ok=True)
    fbo=ctx.simple_framebuffer((width,width//2),components=3)
    fbo.use()
    program["Layer"]=layer
    mesh.render(vertices=3)
    Image.frombytes("RGB", fbo.size, fbo.read()).save(target)
    target.with_suffix(".png.mcmeta").write_text('{"texture":{"blur":true,"clamp":false}}\n')
    print(target, target.stat().st_size)
    fbo.release()
