package net.minecraft.lessiertranscen;

import java.util.concurrent.*;
import net.minecraft.server.MinecraftServer;

/** Independent TPS decision and automatic long-tick stack evidence. */
public final class nativecore_EventDivinePossesionLaggingLauncherClass
{
    private static volatile MinecraftServer transcenOwner;
    private static volatile Thread transcenServerThread;
    private static long transcenSampleTime,transcenBad5Since,transcenBad1Since;
    private static int transcenTicks;
    private static boolean transcenEligible,transcenSevere;
    public static volatile boolean transcenPaused;
    public static volatile boolean clientLevelAbsent;
    private static volatile boolean serverInTick;
    private static volatile long serverTickEnteredAt;
    static
    {
        net.minecraft.lessiertranscen.boot_AliceHotSpot.spawnNativeDaemon("LessierTranscen-TPS-monitor", new Runnable()
        {
            @Override
            public final void run()
            {
                while (true)
                {
                    try
                    {
                        Thread.sleep(1000L);
                        transcenSample();
                    } catch (InterruptedException interrupted)
                    {
                        Thread.interrupted();
                    } catch (Throwable ignored)
                    { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_EventDivinePossesionLaggingLauncherClass.java:34", ignored); }
                }
            }
        });
    }
    private nativecore_EventDivinePossesionLaggingLauncherClass()
    {}
    static final void enterServerTick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        long now = System.nanoTime();
        serverTickEnteredAt = now;
        serverInTick = true;
        Thread cur = Thread.currentThread();
        if (transcenOwner != server || transcenServerThread != cur) {
            synchronized (nativecore_EventDivinePossesionLaggingLauncherClass.class) {
                if (transcenOwner != server) {
                    transcenOwner = server;
                    transcenSampleTime = now;
                    transcenTicks = 0;
                    transcenBad5Since = 0;
                    transcenBad1Since = 0;
                    transcenSevere = false;
                }
                if (transcenServerThread != cur) {
                    transcenServerThread = cur;
                    net.minecraft.lessiertranscen.boot_AliceHotSpot.registerCurrentThreadProtected();
                }
            }
        }
    }

    static final void exitServerTick() {
        serverInTick = false;
        serverTickEnteredAt = 0L;
    }

    static final boolean isEffectivelyPaused() {
        if (!transcenPaused) {
            return false;
        }
        if (clientLevelAbsent) {
            return true;
        }
        boolean inTick = serverInTick;
        long entered = inTick ? serverTickEnteredAt : 0L;
        MinecraftServer owner = transcenOwner;
        if (inTick && entered != 0L && owner != null && owner.isRunning()
                && (System.nanoTime() - entered) >= 250_000_000L) {
            return false;
        }
        return true;
    }

    static final synchronized void transcenEnroll(MinecraftServer server)
    {if(transcenOwner!=server)
    {transcenOwner=server;transcenSampleTime=System.nanoTime();transcenTicks=0;transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;}transcenEligible=true;Thread cur=Thread.currentThread();if(transcenServerThread!=cur)
    {transcenServerThread=cur;net.minecraft.lessiertranscen.boot_AliceHotSpot.registerCurrentThreadProtected();}}
    static final synchronized void transcenObserve(MinecraftServer server,boolean eligible)
    {if(transcenOwner!=server)
    {transcenOwner=server;transcenSampleTime=System.nanoTime();transcenTicks=0;transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;}transcenTicks++;transcenEligible=eligible;Thread cur=Thread.currentThread();if(transcenServerThread!=cur)
    {transcenServerThread=cur;net.minecraft.lessiertranscen.boot_AliceHotSpot.registerCurrentThreadProtected();}if(!eligible)
    {transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;}}
    static final synchronized boolean transcenSevere(MinecraftServer server)
    {return transcenOwner==server&&transcenSevere;}
    static final synchronized void transcenStop()
    {transcenOwner=null;transcenEligible=false;transcenSevere=false;transcenTicks=0;transcenBad5Since=0;transcenBad1Since=0;transcenServerThread=null;serverInTick=false;serverTickEnteredAt=0L;}
    private static final void transcenSample()
    {
        try
        {
            MinecraftServer owner;Thread stalled;boolean trigger=false;double tps;String reason=null;
            long now = System.nanoTime();
            boolean paused = isEffectivelyPaused();
            boolean inTick = serverInTick;
            long entered = inTick ? serverTickEnteredAt : 0L;
            boolean singleTickStalled = inTick && entered != 0L && (now - entered) >= 5_000_000_000L;
            synchronized(nativecore_EventDivinePossesionLaggingLauncherClass.class)
            {
                long previous=transcenSampleTime;transcenSampleTime=now;int ticks=transcenTicks;transcenTicks=0;
                if(transcenOwner==null||!transcenEligible||paused||previous==0)
                {
                    transcenBad5Since=0;transcenBad1Since=0;transcenSevere=false;
                    stalled = (!paused && singleTickStalled) ? transcenServerThread : null;
                    tps = 0.0D;
                    owner = null;
                } else {
                    double elapsed=(now-previous)/1_000_000_000D;tps=ticks/elapsed;
                    if(tps>=5)
                    {transcenBad5Since=0;transcenBad1Since=0;return;}
                    if(transcenBad5Since==0)transcenBad5Since=previous;
                    if(tps<1)
                    {if(transcenBad1Since==0)transcenBad1Since=previous;}else
                    {transcenBad1Since=0;}
                    owner=transcenOwner;stalled=transcenServerThread;
                    if(!transcenSevere)
                    {
                        boolean stuckLong = inTick && entered != 0L && (now - entered) >= 15_000_000_000L;
                        if((transcenBad1Since!=0&&now-transcenBad1Since>=15_000_000_000L)||stuckLong)
                        {transcenSevere=true;trigger=true;reason="tps_below_1_for_15_seconds";}
                        else if(now-transcenBad5Since>=30_000_000_000L)
                        {transcenSevere=true;trigger=true;reason="tps_below_5_for_30_seconds";}
                    }
                }
            }
            // Request before diagnostics: a slow log writer cannot postpone the activation decision.
            if(trigger)
            {nativecore_EventDivinePossesionLauncherClass.transcenRequestAll(owner,reason);nativecore_AvatarDefense1.transcenEvent("LOW_TPS_MANIFESTATION_REQUESTED","tps="+tps+" reason="+reason+"; independent clock, signal/dialogue acknowledgement before allReturn");}
            long stackInterval = owner != null ? 2_000_000_000L : 5_000_000_000L;
            if(stalled!=null&&nativecore_AvatarDefense1.transcenDue("long-server-tick-stack",stackInterval))
            {
                StringBuilder stack=new StringBuilder("tps=").append(tps);
                if (owner == null && entered != 0L) {
                    stack.append(" singleTickMs=").append((now - entered) / 1_000_000L);
                }
                for(StackTraceElement frame:stalled.getStackTrace())stack.append("\n  at ").append(frame);
                nativecore_AvatarDefense1.transcenDetail("LONG_TICK_STACK",stack.toString());
            }
        }catch(Throwable failure)
        {nativecore_AvatarDefense1.transcenFatal("TPS monitor",failure);}
    }
}
