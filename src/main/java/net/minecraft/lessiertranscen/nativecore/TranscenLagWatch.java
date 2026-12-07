package net.minecraft.lessiertranscen.nativecore;

import java.util.concurrent.*;
import net.minecraft.server.MinecraftServer;

/** Independent TPS decision and automatic long-tick stack evidence. */
public final class TranscenLagWatch {
    private static MinecraftServer transcenOwner;
    private static Thread transcenServerThread;
    private static long transcenSampleTime,transcenBad5Since,transcenBad1Since;
    private static int transcenTicks;
    private static boolean transcenEligible,transcenSevere;
    public static volatile boolean transcenPaused;
    static {net.minecraft.lessiertranscen.boot.AliceHotSpot.spawnNativeDaemon("LessierTranscen-TPS-monitor",()->{while(true){try{Thread.sleep(1000L);transcenSample();}catch(InterruptedException e){Thread.interrupted();}catch(Throwable ignored){}}});}
    private TranscenLagWatch(){}
    public static final synchronized void transcenEnroll(MinecraftServer server){if(transcenOwner!=server){transcenOwner=server;transcenSampleTime=System.nanoTime();transcenTicks=0;transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;}transcenEligible=true;Thread cur=Thread.currentThread();if(transcenServerThread!=cur){transcenServerThread=cur;net.minecraft.lessiertranscen.boot.AliceHotSpot.registerCurrentThreadProtected();}}
    public static final synchronized void transcenObserve(MinecraftServer server,boolean eligible){if(transcenOwner!=server){transcenOwner=server;transcenSampleTime=System.nanoTime();transcenTicks=0;transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;}transcenTicks++;transcenEligible=eligible;Thread cur=Thread.currentThread();if(transcenServerThread!=cur){transcenServerThread=cur;net.minecraft.lessiertranscen.boot.AliceHotSpot.registerCurrentThreadProtected();}if(!eligible){transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;}}
    public static final synchronized boolean transcenSevere(MinecraftServer server){return transcenOwner==server&&transcenSevere;}
    public static final synchronized void transcenStop(){transcenOwner=null;transcenEligible=false;transcenSevere=false;transcenTicks=0;transcenBad5Since=0;transcenBad1Since=0;transcenServerThread=null;}
    private static final void transcenSample(){
        try{
            MinecraftServer owner;Thread stalled;boolean trigger=false;double tps;String reason=null;
            synchronized(TranscenLagWatch.class){
                long now=System.nanoTime(),previous=transcenSampleTime;transcenSampleTime=now;int ticks=transcenTicks;transcenTicks=0;
                if(transcenOwner==null||!transcenEligible||transcenPaused||previous==0){transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;return;}
                double elapsed=(now-previous)/1_000_000_000D;tps=ticks/elapsed;
                if(tps>=5){transcenBad5Since=0;transcenBad1Since=0;return;}
                if(transcenBad5Since==0)transcenBad5Since=previous;
                if(tps<1){if(transcenBad1Since==0)transcenBad1Since=previous;}else{transcenBad1Since=0;}
                owner=transcenOwner;stalled=transcenServerThread;
                if(!transcenSevere){
                    if(transcenBad1Since!=0&&now-transcenBad1Since>=15_000_000_000L){transcenSevere=true;trigger=true;reason="tps_below_1_for_15_seconds";}
                    else if(now-transcenBad5Since>=30_000_000_000L){transcenSevere=true;trigger=true;reason="tps_below_5_for_30_seconds";}
                }
            }
            // Request before diagnostics: a slow log writer cannot postpone the activation decision.
            if(trigger){TranscenManifestClock.transcenRequestAll(owner,reason);TranscenDefense.transcenEvent("LOW_TPS_MANIFESTATION_REQUESTED","tps="+tps+" reason="+reason+"; independent clock, signal/dialogue acknowledgement before allReturn");}
            if(stalled!=null&&TranscenDefense.transcenDue("long-server-tick-stack",2_000_000_000L)){
                var stack=new StringBuilder("tps=").append(tps);for(var frame:stalled.getStackTrace())stack.append("\n  at ").append(frame);
                TranscenDefense.transcenDetail("LONG_TICK_STACK",stack.toString());
            }
        }catch(Throwable failure){TranscenDefense.transcenFatal("TPS monitor",failure);}
    }
}
