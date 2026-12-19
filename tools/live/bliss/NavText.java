package dev.afterglowbliss;

import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Planet names and colours, number formats and translations shared by the HUD and the atlas.
 * Strings live under the afterglow_bliss namespace. Arguments are preformatted and use %s. */
final class NavText {
    private record Planet(String key,int color){}
    private static final int PLAIN=0xffcfd6d9;
    // Keyed by linked dimension, or by orbital frame for bodies without one.
    private static final Map<String,Planet> PLANETS=Map.of(
        "minecraft:overworld",new Planet("overworld",0xff72c8fa),
        "afterglow:verdigris",new Planet("verdigris",0xff7ce2d2),
        "afterglow:cinnabar",new Planet("cinnabar",0xffff865f),
        "twilightforest:twilight_forest",new Planet("gloam",0xffbc9ffa),
        "rocketnautics:moon",new Planet("moon",PLAIN),
        "sol",new Planet("sol",0xffffcd75),
        "mars",new Planet("mars",0xffff865f),
        "gas_giant",new Planet("gas_giant",PLAIN),
        "ice_world",new Planet("ice_world",PLAIN));
    private NavText(){}
    static String tr(String key,Object... args){return I18n.get("afterglow_bliss."+key,args);}
    static Component message(String key,Object... args){return Component.translatable("afterglow_bliss."+key,args);}
    private static String id(CubePlanet p){
        return p.linkedDimension()!=null?p.linkedDimension().key().location().toString():p.frame().getName();
    }
    static String name(ResourceLocation dimension){
        Planet p=PLANETS.get(dimension.toString());
        return p==null?dimension.getPath():tr("planet."+p.key);
    }
    static String name(CubePlanet body){
        if(body.linkedDimension()!=null)return name(body.linkedDimension().key().location());
        Planet p=PLANETS.get(body.frame().getName());
        return p==null?body.frame().getName():tr("planet."+p.key);
    }
    static int color(CubePlanet body){
        Planet p=PLANETS.get(id(body));
        return p==null?PLAIN:p.color;
    }
    static String grouped(long n){return String.format(Locale.ROOT,"%,d",n);}
    static String signed(long n){return n>0?"+"+grouped(n):grouped(n);}
    static String blocks(long n){return tr("unit.blocks",grouped(n));}
    static String km(double meters){return grouped(Math.round(meters/1000))+" km";}
}
