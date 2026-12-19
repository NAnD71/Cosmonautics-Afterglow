package dev.afterglowbliss.mixin;

import com.mojang.logging.LogUtils;
import dev.afterglowbliss.BlissBridge;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** In-memory only. No global change to shader options and no write to the user's archive. */
@Mixin(targets="net.irisshaders.iris.shaderpack.include.IncludeGraph",remap=false)
abstract class CloudSource {
    @Inject(method="readFile",at=@At("RETURN"),cancellable=true)
    private static void afterglow$volume(Path path,CallbackInfoReturnable<String> ci){
        if(!BlissBridge.ENABLED)return;
        if(BlissBridge.supported(BlissBridge.UNSTABLE) && path.endsWith("dimensions/final.fsh")
                && path.toUri().toString().contains("/"+BlissBridge.UNSTABLE+"!")){
            String src=ci.getReturnValue();
            if(src!=null && src.contains("gl_FragColor.rgb = COLOR;") && src.contains("uniform sampler2D depthtex0;")){
                ci.setReturnValue(src.replace("uniform sampler2D depthtex0;", "uniform float afterglowAscent;\nuniform sampler2D depthtex0;")
                    .replace("gl_FragColor.rgb = COLOR;", """
                    // Grade only nearby geometry. Keep the sky, planet and HUD out of the correction.
                    if(afterglowAscent > 0.0) {
                        float agDepth=texture(depthtex0,texcoord*RENDER_SCALE).r;
                        float agNear=1.0-smoothstep(0.9975,0.99965,agDepth);
                        COLOR *= mix(vec3(1.),vec3(.72,.64,.57),agNear*afterglowAscent);
                    }
                    gl_FragColor.rgb = COLOR;
                    """));
                LogUtils.getLogger().info("AFSKY Bliss vehicle exposure ramp installed");
            }
            return;
        }
        if(BlissBridge.supported(BlissBridge.UNSTABLE) && path.endsWith("lib/volumetricClouds.glsl")
                && path.toUri().toString().contains("/"+BlissBridge.UNSTABLE+"!")){
            String src=ci.getReturnValue();
            if(src==null)return;
            int end=src.lastIndexOf("return vec4(color, totalAbsorbance);");
            if(end<0 || !src.contains("float GetCloudShadow(vec3 playerPos, vec3 sunVector){"))return;
            String patch=src.substring(0,end)+"return mix(vec4(0.,0.,0.,1.), vec4(color, totalAbsorbance), afterglowCloudOpacity);"
                +src.substring(end+"return vec4(color, totalAbsorbance);".length());
            patch=patch.replace("return totalShadow;","return mix(1.0,totalShadow,afterglowCloudOpacity);")
                .replace("vec4 cloudColor = vec4(color, totalAbsorbance);",
                    "vec4 cloudColor = vec4(color, totalAbsorbance);\nif(afterglowCloudOpacity<=0.)return cloudColor;");
            ci.setReturnValue("uniform float afterglowCloudOpacity;\n"+patch);
            LogUtils.getLogger().info("AFSKY Bliss Unstable cloud layers and shadows installed");
            return;
        }
        if(BlissBridge.supported(BlissBridge.UNBOUND) && path.toString().endsWith(".glsl") &&
                path.toUri().toString().contains("/"+BlissBridge.UNBOUND+"!")){
            String raw=ci.getReturnValue();
            if(raw!=null){
                String source=dev.afterglowbliss.OrbitalLight.patch(path.toString(),raw);
                if(!source.equals(raw)){
                    ci.setReturnValue(source);
                    LogUtils.getLogger().info("AFSOLAR installed {}",path);
                    return;
                }
            }
        }
        if(path.endsWith("atmospherics/clouds/mainClouds.glsl") || path.endsWith("atmospherics/clouds.glsl")){
            String url=path.toUri().toString().replace("%20"," ");
            boolean comp=path.endsWith("clouds/mainClouds.glsl");
            String pack=comp?BlissBridge.UNBOUND:BlissBridge.BSL;
            if(!BlissBridge.supported(pack) || !url.contains("/"+pack+"!"))return;
            String text=ci.getReturnValue();
            if(text==null)return;
            String edit=comp?text.replace("return clouds;","clouds.a *= afterglowCloudOpacity; return clouds;")
                    :text.replace("return vec4(cloudColor, cloud);","return vec4(cloudColor, cloud * afterglowCloudOpacity);")
                        .replace("return vec4(cloudColor, cloudFaded);","return vec4(cloudColor, cloudFaded * afterglowCloudOpacity);");
            if(!edit.equals(text)){
                ci.setReturnValue("uniform float afterglowCloudOpacity;\n"+edit);
                com.mojang.logging.LogUtils.getLogger().info("AFSKY cloud opacity installed for {}",pack);
            }
            return;
        }
        if(!BlissBridge.ENABLED || !path.endsWith("lib/volumetricClouds.glsl")
                || !BlissBridge.supported(BlissBridge.PACK)
                || !path.toUri().toString().contains(BlissBridge.PACK))return;
        String src=ci.getReturnValue();
        try{
            var hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(src.getBytes(StandardCharsets.UTF_8)));
            if(!hash.equals("3750109b2f73a19c825ff886396edb6327f3da07ae389bc1358f53b937b7229a"))return;
        }catch(java.security.NoSuchAlgorithmException unavailable){return;}
        String patched=src.replace("vec3 SignedWsunvec = WsunVec;",
                "if (afterglowCloudOpacity <= 0.) return vec4(0.,0.,0.,1.);\nvec3 SignedWsunvec = WsunVec;")
            .replace("return vec4(color, total_extinction);",
                    "return mix(vec4(0.,0.,0.,1.),vec4(color, total_extinction),afterglowCloudOpacity);")
            .replace("vec4(color, total_extinction), clamp(distantfog2,0.0,1.0)",
                    "vec4(color, total_extinction), afterglowCloudOpacity * clamp(distantfog2,0.0,1.0)")
            .replace("float GetCloudShadow(vec3 feetPlayerPos){","float GetCloudShadow(vec3 feetPlayerPos){\nif(afterglowCloudOpacity <= 0.)return 1.0;")
            .replace("float GetCloudShadow_VLFOG(vec3 WorldPos, vec3 WorldSpace_sunVec){",
                    "float GetCloudShadow_VLFOG(vec3 WorldPos, vec3 WorldSpace_sunVec){\nif(afterglowCloudOpacity <= 0.)return 1.0;")
            .replace("return mix(1.0, shadow, CLOUD_SHADOW_STRENGTH);",
                    "return mix(1.0, shadow, afterglowCloudOpacity * (CLOUD_SHADOW_STRENGTH));");
        // Float also avoids Veil's unsupported bool uniform type.
        ci.setReturnValue("uniform float afterglowCloudOpacity;\n"+patched);
        LogUtils.getLogger().info("AFSKY Bliss volume and shadow switch installed");
    }
}
