package dev.afterglow;

import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Dedicated servers explicitly opt in. VSS owns chunk tickets, caching and disk writes. */
public final class TerrainWarmup {
    public static volatile boolean fastLocalCache;
    public static volatile long pendingRevision=-1;
    private long prepared=-1;
    private Object config;
    private java.lang.reflect.Field limit;
    private int original, current, online;

    @SubscribeEvent public void start(ServerStartedEvent event){
        var file=Path.of("config","afterglow-prewarm.properties");
        if(!Files.isRegularFile(file))return;
        var server=event.getServer();
        try(var in=Files.newBufferedReader(file)){
            var props=new Properties();
            props.load(in);
            int x=Integer.parseInt(props.getProperty("x","0"));
            int z=Integer.parseInt(props.getProperty("z","0"));
            int r=Integer.parseInt(props.getProperty("radius","512"));
            online=Integer.parseInt(props.getProperty("onlineQueue","4"));
            if(r<1 || r>8192 || online<1 || Files.getFileStore(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)).getUsableSpace()<4L*1024*1024*1024){
                LogUtils.getLogger().warn("Afterglow prewarm skipped: invalid bounds or low free space");
                return;
            }
            fastLocalCache = "127.0.0.1".equals(server.getLocalIp())
                    && Boolean.parseBoolean(props.getProperty("fastLocalCache","false"));
            var type=Class.forName("dev.xantha.vss.config.VSSServerConfig");
            config=type.getField("CONFIG").get(null);
            limit=type.getField("chunkyQueueLimit");
            original=current=limit.getInt(config);
            var src=server.createCommandSourceStack();
            int result=server.getCommands().getDispatcher().execute("vss chunky start "+x+" "+z+" "+r,src);
            if(result<=0){config=null;return;}
            LogUtils.getLogger().info("Afterglow VSS prewarm x={} z={} radius={} blocks",x,z,r);
        }catch(Exception|LinkageError ex){
            config=null;
            LogUtils.getLogger().warn("Afterglow VSS prewarm unavailable",ex);
        }
    }
    private void change(int wanted){
        if(config==null || wanted==current)return;
        try{
            // Respect administrator changes made while running.
            if(limit.getInt(config)!=current){config=null;return;}
            limit.setInt(config,wanted);
            current=wanted;
            LogUtils.getLogger().info("Afterglow VSS prewarm queue={}",wanted);
        }catch(IllegalAccessException ex){config=null;}
    }
    @SubscribeEvent public void tick(ServerTickEvent.Post e){
        long revision=pendingRevision;
        if(fastLocalCache && revision>=0 && revision!=prepared){
            prepared=revision;
            try{
                var key=dev.devce.rocketnautics.content.RocketDimensions.DEEP_SPACE;
                if(e.getServer().getLevel(key)!=null){
                    Class.forName("dev.xantha.vss.networking.server.session.WorldgenProfileHolder")
                        .getMethod("payloadFor",net.minecraft.server.MinecraftServer.class,long.class,net.minecraft.resources.ResourceKey.class)
                        .invoke(null,e.getServer(),revision,key);
                    LogUtils.getLogger().info("Afterglow prepared VSS orbit profile revision {}",revision);
                }
            }catch(ReflectiveOperationException|LinkageError ex){
                LogUtils.getLogger().warn("VSS orbit profile will load on demand",ex);
            }
        }
        if(config!=null && e.getServer().getTickCount()%20==0)
            change(e.getServer().getPlayerCount()==0?original:(original==0?online:Math.min(original,online)));
    }
    @SubscribeEvent public void stop(ServerStoppingEvent e){pendingRevision=prepared=-1;fastLocalCache=false;change(original);config=null;}
}
