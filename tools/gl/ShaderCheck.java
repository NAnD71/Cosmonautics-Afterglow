import java.nio.file.*;
import java.util.*;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/** Compile the packaged GLSL through Minecraft's actual loader on a hidden context. */
class ShaderCheck {
    public static void main(String[] args) throws Exception {
        var callback=GLFWErrorCallback.createPrint(System.err).set();
        System.out.println("Initializing GLFW");
        long window=0;
        try {
            if (!GLFW.glfwInit()) throw new IllegalStateException("No GLFW");
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR,3);
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE,GLFW.GLFW_OPENGL_CORE_PROFILE);
            window=GLFW.glfwCreateWindow(32,32,"Afterglow GLSL check",0,0);
            if (window==0) throw new IllegalStateException("No context");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            System.out.println("OpenGL "+GL11.glGetString(GL11.GL_VERSION)+" / "+GL11.glGetString(GL11.GL_RENDERER));
            RenderSystem.initRenderThread();
            check(Path.of(args[0]));
        } finally {
            if (window!=0) GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
            GLFW.glfwSetErrorCallback(null);
            callback.free();
        }
    }

    private static void check(Path jar) throws Exception {
        var info=new PackLocationInfo("afterglow",Component.literal("Afterglow"),PackSource.DEFAULT,Optional.empty());
        try (var fs=FileSystems.newFileSystem(jar);
             var pack=new PathPackResources(info,fs.getPath("/"))) {
            ResourceProvider resources=loc->{
                Path file=fs.getPath("/assets",loc.getNamespace(),loc.getPath());
                if (!Files.exists(file)) return Optional.empty();
                return Optional.of(new Resource(pack,()->Files.newInputStream(file)));
            };
            System.out.println("Loading orbit shader");
            try (var shader = new ShaderInstance(resources, ResourceLocation.parse("afterglow:orbit"),DefaultVertexFormat.POSITION)) {
                if (GL20.glGetProgrami(shader.getId(),GL20.GL_LINK_STATUS)==0)
                    throw new AssertionError(GL20.glGetProgramInfoLog(shader.getId()));
                if (GL20.glGetUniformLocation(shader.getId(),"Sampler0")<0) throw new AssertionError("Missing Sampler0");
                if (GL20.glGetAttribLocation(shader.getId(),"Position")!=0) throw new AssertionError("Position must use vertex location 0");
                var uniforms=List.of("ModelViewMat","ProjMat","View","Mode","Alpha","Origin","Sun","Spin",
                        "Halo","Belt","BeltColor","Box","Surface","Relief");
                for (var uniform: uniforms) {
                    if (shader.getUniform(uniform)==null || GL20.glGetUniformLocation(shader.getId(),uniform)<0)
                        throw new AssertionError("Missing "+uniform);
                }
                System.out.println("Minecraft ShaderInstance linked successfully, all "+uniforms.size()+
                    " uniforms verified, Sampler0 active, Position at vertex location 0.");
            }
        }
    }
}
