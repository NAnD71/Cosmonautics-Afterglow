package dev.afterglowbliss;

import com.google.common.collect.ForwardingMap;
import com.mojang.blaze3d.shaders.Uniform;
import java.util.Map;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL31C;

/**
 * Veil 4.3.2 asks containsKey before synthesizing a standalone Uniform for every
 * active name. Members of named blocks are already supplied by their owner's UBO,
 * never by glUniform*. This view only participates in location discovery. No dummy
 * uniform is inserted, and all real writes still go to the ShaderInstance map.
 * Iris also supplies a boolean via CommonUniforms.uniform1b on its hand programs.
 */
public final class BlockUniformView extends ForwardingMap<String,Uniform> {
    private final Map<String,Uniform> backing;
    private final int program;
    private final boolean irisHand;
    private boolean irisOwned;
    private int members;

    public static boolean applies(String name,int program){
        return program>0 && name!=null && switch(name){
            case "endfield_npr:npr_character", "endfield_npr:npr_outline",
                 "physics_ocean_fft", "physics_ocean_fft_shadow", "physics_smoke", "physics_smoke_shadow" ->
                GL20C.glGetProgrami(program,GL31C.GL_ACTIVE_UNIFORM_BLOCKS)>0;
            default -> false;
        };
    }

    public BlockUniformView(Map<String,Uniform> backing,int program,boolean irisHand){
        this.backing=backing;
        this.program=program;
        this.irisHand=irisHand;
    }

    @Override protected Map<String,Uniform> delegate(){return backing;}
    public int blockMembers(){return members;}
    public boolean irisOwned(){return irisOwned;}

    @Override public boolean containsKey(Object key){
        if(backing.containsKey(key))return true;
        if(!(key instanceof String name))return false;
        if(irisHand && !"isRightHanded".equals(name))return false;
        int index=GL31C.glGetUniformIndices(program,name);
        if(index==GL31C.GL_INVALID_INDEX)return false;
        if(irisHand){
            irisOwned=GL31C.glGetActiveUniformsi(program,index,GL31C.GL_UNIFORM_TYPE)==GL20C.GL_BOOL
                    && GL31C.glGetActiveUniformsi(program,index,GL31C.GL_UNIFORM_BLOCK_INDEX)<0;
            return irisOwned;
        }
        if(GL31C.glGetActiveUniformsi(program,index,GL31C.GL_UNIFORM_BLOCK_INDEX)<0)return false;
        members++;
        return true;
    }
}
