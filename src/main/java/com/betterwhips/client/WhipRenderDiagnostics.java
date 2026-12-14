package com.betterwhips.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import java.util.Arrays;
import java.util.Locale;

public final class WhipRenderDiagnostics {
    enum Kind { ITEM_HAND, ITEM_OTHER, ITEM_SHADOW, HAND_MATRIX_MEASURED, HAND_MATRIX_FALLBACK, HAND_ENTITY_VIEW, FLAME_SHELL, FLAME_SAMPLE, EFFECT_PIXELS, LIGHTNING_TIP, OCCLUSION, FLAME_FLUSH, FLAME_BULK, RELAY_ANIMATION, RELAY_BUFFERED, RELAY_SHADOW, RELAY_VISUALS }
    private static final int WINDOW=120;
    private static final Kind[] KINDS=Kind.values();
    private static final long[][] TIMES=new long[KINDS.length][WINDOW];
    private static final long[] SUM=new long[KINDS.length], CALLS=new long[KINDS.length], FRAME_CALLS=new long[KINDS.length], MAX_CALLS=new long[KINDS.length];
    private static final long[] FRAME_TIMES=new long[WINDOW];
    private static boolean enabled, inFrame;
    private static boolean bulkEnabled=!Boolean.getBoolean("better_whips.disablePixelBulk");
    static boolean bulkEnabled(){return bulkEnabled;}
    enum RelayMode { GPU, FULL, OPTIMIZED, DETAIL, HIDDEN }
    private static RelayMode relayMode=RelayMode.GPU;
    private static boolean relayShadow=true,relayCull=true,relayEffects=true;
    static RelayMode relayMode(){return relayMode;}
    static boolean relayShadow(){return relayShadow;}
    static boolean relayCull(){return relayCull;}
    static boolean relayEffects(){return relayEffects;}
    private static long relaySubmitted,relayCulled;
    static void relayVertices(int submitted,int culled){if(enabled&&inFrame){relaySubmitted+=submitted;relayCulled+=culled;}}
    private static long frameId, frameStarted, hits, misses, vertices, bulkVertices, sampleBatches;
    private static int count;
    private WhipRenderDiagnostics(){}
    static long frameId(){return frameId;}
    static boolean inFrame(){return inFrame;}
    static long start(){return enabled&&inFrame&&RenderSystem.isOnRenderThread()?System.nanoTime():0;}
    static void end(Kind kind,long start){end(kind,start,1);}
    static void end(Kind kind,long start,int calls){if(start!=0){int i=kind.ordinal();SUM[i]+=System.nanoTime()-start;CALLS[i]+=calls;FRAME_CALLS[i]+=calls;if(kind==Kind.FLAME_SAMPLE)sampleBatches++;}}
    static void cache(boolean hit){if(enabled&&inFrame){if(hit)hits++;else misses++;}}
    static void vertices(int n){if(enabled&&inFrame)vertices+=n;}
    static void bulkVertices(int n){if(enabled&&inFrame)bulkVertices+=n;}
    public static void onRenderTick(TickEvent.RenderTickEvent event){
        if(event.phase==TickEvent.Phase.START){
            frameId++;inFrame=true;RelayHands.beginFrame();WhipWorldRenderSpace.beginFrame();WhipShaderpackOcclusion.beginFrame();
            if(enabled){Arrays.fill(SUM,0);Arrays.fill(FRAME_CALLS,0);frameStarted=System.nanoTime();}
        }else{
            if(enabled&&inFrame){
                FRAME_TIMES[count]=System.nanoTime()-frameStarted;
                for(int i=0;i<KINDS.length;i++){TIMES[i][count]=SUM[i];MAX_CALLS[i]=Math.max(MAX_CALLS[i],FRAME_CALLS[i]);}
                if(++count==WINDOW){report();reset();}
            }
            inFrame=false;
        }
    }
    private static void report(){
        if(count==0)return;
        var log=LogUtils.getLogger();
        log.info("[BetterWhipsPerf] frames={} frame CPU window avg/p95/max ms={} flame cache hit/miss={}/{} flame+pixel vertices={} bulk vertices={} sample batches={} (inclusive CPU timings; not GPU/TPS; FLAME_SAMPLE batched incl. axis)",count,stats(FRAME_TIMES),hits,misses,vertices,bulkVertices,sampleBatches);
        log.info("[BetterWhipsPerf] relay mode={} shadow={} cull={} effects={} submitted/frame={} culled/frame={}",relayMode,relayShadow,relayCull,relayEffects,relaySubmitted/count,relayCulled/count);
        for(int i=0;i<KINDS.length;i++)if(CALLS[i]>0)log.info("[BetterWhipsPerf] {} avg/p95/max ms per frame={} calls={} max calls/frame={}",KINDS[i],stats(TIMES[i]),CALLS[i],MAX_CALLS[i]);
    }
    private static String stats(long[] raw){
        long[] sorted=Arrays.copyOf(raw,count);Arrays.sort(sorted);double sum=0;for(long t:sorted)sum+=t;
        return String.format(Locale.ROOT,"%.3f / %.3f / %.3f",sum/count/1e6,sorted[(int)Math.ceil(count*.95)-1]/1e6,sorted[count-1]/1e6);
    }
    private static void reset(){count=0;relaySubmitted=relayCulled=0;hits=misses=vertices=bulkVertices=sampleBatches=0;Arrays.fill(SUM,0);Arrays.fill(CALLS,0);Arrays.fill(FRAME_CALLS,0);Arrays.fill(MAX_CALLS,0);}
    public static void commands(RegisterClientCommandsEvent event){
        event.getDispatcher().register(Commands.literal("bwperf")
                .then(Commands.literal("start").executes(ctx->{reset();enabled=true;inFrame=false;ctx.getSource().sendSuccess(()->Component.literal("Better Whips CPU profiling enabled; latest.log every 120 frames."),false);return 1;}))
                .then(Commands.literal("stop").executes(ctx->{report();enabled=false;reset();ctx.getSource().sendSuccess(()->Component.literal("Better Whips CPU profiling stopped."),false);return 1;}))
                .then(Commands.literal("relay")
                        .then(Commands.literal("gpu").executes(ctx->{relayMode=RelayMode.GPU;ctx.getSource().sendSuccess(()->Component.literal("Relay gpu shader mesh."),false);return 1;}))
                        .then(Commands.literal("optimized").executes(ctx->{relayMode=RelayMode.OPTIMIZED;ctx.getSource().sendSuccess(()->Component.literal("Relay optimized shader mesh."),false);return 1;}))
                        .then(Commands.literal("detail").executes(ctx->{relayMode=RelayMode.DETAIL;ctx.getSource().sendSuccess(()->Component.literal("Relay detail shader mesh."),false);return 1;}))
                        .then(Commands.literal("full").executes(ctx->{relayMode=RelayMode.FULL;ctx.getSource().sendSuccess(()->Component.literal("Relay full shader mesh."),false);return 1;}))
                        .then(Commands.literal("hidden").executes(ctx->{relayMode=RelayMode.HIDDEN;ctx.getSource().sendSuccess(()->Component.literal("Relay shader mesh hidden for profiling."),false);return 1;}))
                        .then(Commands.literal("shadow")
                                .then(Commands.literal("on").executes(ctx->{relayShadow=true;return 1;}))
                                .then(Commands.literal("off").executes(ctx->{relayShadow=false;return 1;})))
                        .then(Commands.literal("cull")
                                .then(Commands.literal("on").executes(ctx->{relayCull=true;return 1;}))
                                .then(Commands.literal("off").executes(ctx->{relayCull=false;return 1;})))
                        .then(Commands.literal("effects")
                                .then(Commands.literal("on").executes(ctx->{relayEffects=true;return 1;}))
                                .then(Commands.literal("off").executes(ctx->{relayEffects=false;return 1;}))))
                .then(Commands.literal("bulk").then(Commands.literal("on").executes(ctx->{bulkEnabled=true;ctx.getSource().sendSuccess(()->Component.literal("Better Whips exact flame bulk vertices enabled (compatible buffers only)."),false);return 1;}))
                        .then(Commands.literal("off").executes(ctx->{bulkEnabled=false;ctx.getSource().sendSuccess(()->Component.literal("Better Whips legacy vertex submission enabled."),false);return 1;}))));
    }
}
