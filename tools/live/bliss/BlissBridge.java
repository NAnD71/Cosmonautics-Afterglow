package dev.afterglowbliss;

import net.neoforged.fml.common.Mod;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Opt-in only. An unknown archive, different Iris build or shaderpack must take the normal path. */
@Mod("afterglow_bliss")
public final class BlissBridge {
    public static final String PACK="Bliss_v2.1.2_(Chocapic13_Shaders_edit).zip";
    public static final String UNSTABLE="Bliss-Unstable-e6deca3ace.zip";
    private static final String SHA256="f950997b7d17fb1517a65ab57dd53e3dc00610914ece4ee173ffcd2906ede67f";
    public static final String UNBOUND="ComplementaryUnbound_r5.9.3.zip";
    public static final String BSL="BSL_v10.1.3 + Clrwl_1.0.5.zip";
    private static final java.util.Set<String> verified=new java.util.HashSet<>();
    static {
        if("reuse".equals(System.getProperty("afterglow.shaders"))){
            check(PACK,1806728L,SHA256);
            check(UNSTABLE,2050017L,"f261841fa9fc62abcba1e7941ff2f8eb3aed07d8bafef39851c347ed3deaf9c3");
            check(UNBOUND,592634L,"43d16173fd142cdd7d94b0f2e9ae00474b9bc742225ce4666c816c1c49c122b6");
            check(BSL,1148701L,"e8bcf356a12c688b4c44d9d5862bb866ed2ecc6f90e71ee72dba0774b7857e76");
        }
    }
    public static final boolean ENABLED=!verified.isEmpty();
    public static boolean supported(String pack){return verified.contains(pack);}
    private static final net.minecraft.resources.ResourceLocation VERDIGRIS =
            net.minecraft.resources.ResourceLocation.parse("afterglow:verdigris");
    private static final net.minecraft.resources.ResourceLocation CINNABAR =
            net.minecraft.resources.ResourceLocation.parse("afterglow:cinnabar");
    public static boolean surface(net.minecraft.resources.ResourceLocation id) {
        return net.minecraft.world.level.Level.OVERWORLD.location().equals(id) || VERDIGRIS.equals(id) || CINNABAR.equals(id);
    }
    private static boolean bliss() {
        String name=net.irisshaders.iris.Iris.getCurrentPackName();
        return PACK.equals(name) || UNSTABLE.equals(name);
    }
    public static boolean horizon() {
        return supported(UNSTABLE) && UNSTABLE.equals(net.irisshaders.iris.Iris.getCurrentPackName())
                && net.neoforged.fml.ModList.get().isLoaded("voxy");
    }
    public static float ascent(){
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.level==null || mc.level.dimension()!=net.minecraft.world.level.Level.OVERWORLD
                || mc.player==null || !mc.player.isPassenger())return 0;
        float day=Math.clamp(
            (float)Math.cos(mc.level.getSunAngle(1f))*2f+.15f,0f,1f);
        float t=(float)Math.clamp((mc.gameRenderer.getMainCamera().getPosition().y-4100.)/13900.,0.,1.);
        return day*t*t*(3-2*t);
    }
    static float orbitProgress(boolean earth, double cameraY) {
        return (float) Math.clamp(earth ? (cameraY-4200.)/8000. : (cameraY-1400.)/3800., 0., 1.);
    }
    private static boolean wasVacuum;
    public static boolean deepPass(){
        var world=net.minecraft.client.Minecraft.getInstance().level;
        return world!=null && world.dimension()==dev.devce.rocketnautics.content.RocketDimensions.DEEP_SPACE && active();
    }
    public static float cloudOpacity(){
        var mc=net.minecraft.client.Minecraft.getInstance();
        var world=mc.level;
        boolean here=world!=null && world.dimension().location().toString().equals("rocketnautics:deep_space");
        if(here!=wasVacuum)LogUtils.getLogger().info("AFSKY disable {} clouds = {}",
                bliss()?"Bliss":net.irisshaders.iris.Iris.getCurrentPackName(),here);
        wasVacuum=here;
        if(here)return 0;
        if(world==null || mc.player==null)return 1;
        double height=mc.gameRenderer.getMainCamera().getPosition().y;
        if (bliss()) {
            var sea = profile(world);
            if (sea == null) return 1;
            if (!sea.enabled()) return 0;
            if (!Vault.available()) return 1;
            return 1 - sea.blend(height);
        }
        if (!surface(world.dimension().location())) return 1;
        boolean earth=world.dimension()==net.minecraft.world.level.Level.OVERWORLD;
        float t=(float)Math.clamp(earth?(height-8000.)/10000.:(height-1400.)/3800.,0.,1.);
        return 1-t*t*(3-2*t);
    }
    /** Resolve by dimension, including planets that keep their own local sky. */
    static dev.afterglow.CloudSea profile(net.minecraft.world.level.Level level) {
        if (level == null || !bliss()) return null;
        var universe = dev.devce.rocketnautics.client.DeepSpaceHandler.getUniverse();
        if (universe == null) return null;
        var planet = universe.getPlanetByDimension(level.dimension());
        if (planet == null) return null;
        var profile = dev.afterglow.CloudSea.lookup(level);
        if (profile != null) return profile;
        return planet.extras().clouds() ? dev.afterglow.CloudSea.DEFAULT : dev.afterglow.CloudSea.CLEAR;
    }
    public static boolean useBlissClouds() {
        var pack = net.irisshaders.iris.Iris.getCurrentPack().orElse(null);
        if (pack == null || !bliss()) return false;
        var options = pack.getShaderPackOptions().getOptionValues();
        if (UNSTABLE.equals(net.irisshaders.iris.Iris.getCurrentPackName()))
            return options.getBooleanValueOrDefault("CloudLayer0") || options.getBooleanValueOrDefault("CloudLayer1")
                    || options.getBooleanValueOrDefault("CloudLayer2");
        return options.getOptionSet().getBooleanOptions().containsKey("VOLUMETRIC_CLOUDS")
                && options.getBooleanValueOrDefault("VOLUMETRIC_CLOUDS");
    }
    public static boolean replaceMapClouds() {
        if (!active()) return false;
        var sea = profile(net.minecraft.client.Minecraft.getInstance().level);
        return sea != null && (!sea.enabled() || useBlissClouds());
    }
    public static boolean active(){
        return ENABLED && supported(net.irisshaders.iris.Iris.getCurrentPackName())
            && net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse()
            && !net.irisshaders.iris.api.v0.IrisApi.getInstance().isRenderingShadowPass();
    }
    private static void check(String name,long size,String sha) {
        try {
            var zip=Path.of("shaderpacks",name);
            if(!Files.isRegularFile(zip) || Files.size(zip)!=size)return;
            var digest=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(zip));
            if(HexFormat.of().formatHex(digest).equals(sha))verified.add(name);
        } catch (Exception failure) {
            LogUtils.getLogger().warn("Afterglow could not verify {}",name,failure);
        }
    }
    public BlissBridge() {
        LogUtils.getLogger().info("Bliss shared pipeline policy enabled: {}",ENABLED);
    }
}
