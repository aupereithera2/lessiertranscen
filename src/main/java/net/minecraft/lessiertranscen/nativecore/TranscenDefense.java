package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.entity.TranscenAnchor;
import net.minecraft.lessiertranscen.entity.TranscenAvatarContract;
import net.minecraft.world.entity.monster.Zombie;
import com.mojang.logging.LogUtils;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.*;
import net.minecraft.CrashReport;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.loading.FMLPaths;

/** Diagnostic observations never replace entity state or decide which foreign mod to intercept. */
public final class TranscenDefense {
    private static final boolean TRANSCEN_DEBUG=Boolean.getBoolean("lessiertranscen.debug");
    private static final org.slf4j.Logger TRANSCEN_LOG=LogUtils.getLogger();
    private static final AtomicBoolean TRANSCEN_FATAL=new AtomicBoolean();
    private static final ConcurrentHashMap<String,Long> TRANSCEN_TIMES=new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String,AtomicLong> TRANSCEN_COUNTS=new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String,String> TRANSCEN_LAST_STATE=new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String,Long> TRANSCEN_RENDERED=new ConcurrentHashMap<>();
    private static PrintWriter transcenFile;
    private static Path transcenPath;
    private static volatile String transcenPhase="0";
    private TranscenDefense(){}

    static final synchronized void transcenOpen(){
        if(!TRANSCEN_DEBUG||transcenFile!=null)return;
        try{
            transcenPath=FMLPaths.GAMEDIR.get().resolve("logs/lt-diag.log").toAbsolutePath();
            Files.createDirectories(transcenPath.getParent());
            transcenFile=new PrintWriter(Files.newBufferedWriter(transcenPath,StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND),true);
        }catch(IOException failure){throw new IllegalStateException(failure);}
    }
    private static final synchronized void transcenWrite(String kind,String detail,Throwable failure){
        if(!TRANSCEN_DEBUG)return;
        if(transcenFile==null)transcenOpen();
        transcenFile.println(Instant.now()+" ["+Thread.currentThread().getName()+"] "+kind+" "+detail);
        if(failure!=null)failure.printStackTrace(transcenFile);
        transcenFile.flush();
    }
    public static final void transcenDetail(String kind,String detail){if(TRANSCEN_DEBUG)transcenWrite(kind,detail,null);}
    public static final void transcenEvent(String kind,String detail){
        if(TRANSCEN_DEBUG){transcenWrite(kind,detail,null);TRANSCEN_LOG.info("[lt] {} {}",kind,detail);}
    }
    public static final void transcenPhase(String phase){transcenPhase=phase;if(TRANSCEN_DEBUG)transcenEvent("P",phase);}
    public static final String transcenType(Class<?> type){
        if(type==null)return "<null>";
        String location;
        try{var source=type.getProtectionDomain().getCodeSource();location=String.valueOf(source==null?null:source.getLocation());}
        catch(SecurityException failure){location="unavailable:"+failure;}
        return type.getName()+" identity="+Integer.toHexString(System.identityHashCode(type))+" loader="+type.getClassLoader()+" module="+type.getModule()+" layer="+Integer.toHexString(System.identityHashCode(type.getModule().getLayer()))+" super="+(type.getSuperclass()==null?"null":type.getSuperclass().getName())+" origin="+location;
    }
    private static final String transcenKey(Zombie avatar){return (avatar.level().isClientSide?"client:":"server:")+Integer.toHexString(System.identityHashCode(avatar));}
    public static final String transcenState(Zombie avatar){
        Long rendered=TRANSCEN_RENDERED.get(transcenKey(avatar));
        var contract=avatar instanceof TranscenAvatarContract c?c:null;
        return "side="+(avatar.level().isClientSide?"CLIENT":"SERVER")+" object="+Integer.toHexString(System.identityHashCode(avatar))+" hidden="+avatar.getClass().isHidden()+" uuid="+avatar.getUUID()+" id="+avatar.getId()+" dimension="+avatar.level().dimension().location()+" tick="+avatar.tickCount+" pos="+avatar.position+" block="+avatar.blockPosition+" box="+avatar.bb+" registered="+TranscenNative.isAnchored(avatar)+" dismissed="+TranscenNative.isDismissed(avatar)+" movementAllowed="+(contract!=null&&contract.transcenPositionAllowed())+" added="+avatar.isAddedToWorld+" valid="+avatar.valid+" fieldRemoval="+avatar.removalReason+" fieldDead="+avatar.dead+" hurtTime="+avatar.hurtTime+" deathTime="+avatar.deathTime+" nativeHealth="+TranscenNative.read(avatar)+" nativeActive="+TranscenNative.activated(avatar)+" allReturn="+TranscenAllReturn.transcenActive+" renderAgeMs="+(rendered==null?-1:(System.nanoTime()-rendered)/1_000_000L)+" stores={"+TranscenAnchor.transcenDescribe(avatar)+"}";
    }
    public static final void transcenEntity(Zombie avatar,String stage){transcenEvent("ENTITY_"+stage,transcenState(avatar));}
    public static final void transcenObserve(Zombie avatar,String stage){
        if(!TRANSCEN_DEBUG)return;
        String key=transcenKey(avatar)+":"+stage;
        String state=TranscenNative.isAnchored(avatar)+":"+avatar.isAddedToWorld+":"+avatar.valid+":"+avatar.removalReason+":"+avatar.dead+":"+TranscenAnchor.transcenDescribe(avatar);
        String previous=TRANSCEN_LAST_STATE.put(key,state);
        boolean changed=previous!=null&&!previous.equals(state);
        if(changed||transcenDue(key,5_000_000_000L)){
            transcenEvent(changed?"STATE_CHANGED":"HEARTBEAT",stage+" previous="+previous+" "+transcenState(avatar)+(avatar.level().isClientSide?" "+net.minecraft.lessiertranscen.client.TranscenClientAnchor.transcenCamera(avatar):""));
            if(changed)transcenWrite("STATE_CALLER",key,new Throwable("State change observed here; may follow a direct field/list write"));
        }
    }
    public static final boolean transcenDue(String key,long interval){
        long now=System.nanoTime();Long old=TRANSCEN_TIMES.get(key);
        if(old!=null&&now-old<interval)return false;
        return old==null?TRANSCEN_TIMES.putIfAbsent(key,now)==null:TRANSCEN_TIMES.replace(key,old,now);
    }
    public static final void transcenAttempt(Object value,String operation,Object proposed){
        if(!TRANSCEN_DEBUG)return;
        if(value instanceof net.minecraft.server.level.ChunkMap.TrackedEntity tracked)value=tracked.entity;
        if(!(value instanceof TranscenAvatarContract contract)||!(value instanceof Zombie avatar)||avatar.level()==null)return;
        String key=transcenKey(avatar)+":"+operation;
        long count=TRANSCEN_COUNTS.computeIfAbsent(key,k->new AtomicLong()).incrementAndGet();
        if(count<=3||transcenDue("attempt:"+key,5_000_000_000L)){
            String message="operation="+operation+" count="+count+" proposed="+proposed+" "+transcenState(avatar);
            transcenWrite("DEFENSE_ATTEMPT",message,new Throwable("Caller of defense operation"));
            TRANSCEN_LOG.warn("[lessiertranscen-defense] DEFENSE_ATTEMPT {} (stack in {})",message,transcenPath);
        }
    }
    public static final void transcenRendered(Zombie avatar){
        TRANSCEN_RENDERED.put(transcenKey(avatar),System.nanoTime());
        if(transcenDue("render:"+transcenKey(avatar),5_000_000_000L))transcenEntity(avatar,"RENDERED");
    }
    public static final void transcenReleased(Zombie avatar,String reason){
        transcenAttempt(avatar,"RELEASE",reason);
        transcenEntity(avatar,"RELEASE_"+reason);String key=transcenKey(avatar);
        TRANSCEN_RENDERED.remove(key);TRANSCEN_LAST_STATE.keySet().removeIf(k->k.startsWith(key+":"));
        TRANSCEN_TIMES.keySet().removeIf(k->k.contains(key+":"));TRANSCEN_COUNTS.keySet().removeIf(k->k.startsWith(key+":"));
    }
    /** Fatal failures must not be swallowed by PacketUtils, executors, or the JNI callback. */
    public static final void transcenFatal(String stage,Throwable cause){
        if(!TRANSCEN_FATAL.compareAndSet(false,true))throw new Error("Defense already failed fatally: "+stage,cause);
        try{
            transcenWrite("FATAL","stage="+stage+" bootPhase="+transcenPhase,cause);
            TRANSCEN_LOG.error("[lessiertranscen-defense] FATAL stage="+stage+" bootPhase="+transcenPhase+"; terminating game, diagnostic="+transcenPath,cause);
            var report=CrashReport.forThrowable(cause,"LessierTranscen defense initialization/protection failure");
            var category=report.addCategory("LessierTranscen mandatory defense");
            category.setDetail("Failure stage",stage);category.setDetail("Boot phase",transcenPhase);
            category.setDetail("Thread",Thread.currentThread().getName());category.setDetail("Diagnostic log",String.valueOf(transcenPath));
            Path output=FMLPaths.GAMEDIR.get().resolve("crash-reports/crash-"+System.currentTimeMillis()+"-lessiertranscen-defense.txt");
            Files.createDirectories(output.getParent());
            if(!report.saveToFile(output.toFile()))throw new IOException("Cannot save defense crash report: "+output);
            transcenWrite("FATAL_REPORT",output.toAbsolutePath().toString(),null);
            System.err.println("[lessiertranscen-defense] FATAL: "+stage+"; report="+output.toAbsolutePath()+"; exit code=86");
        }catch(Throwable reportingFailure){
            System.err.println("[lessiertranscen-defense] Fatal report failure; original stage="+stage);
            cause.printStackTrace(System.err);reportingFailure.printStackTrace(System.err);
        }finally{
            if(transcenFile!=null)transcenFile.flush();System.err.flush();System.out.flush();Runtime.getRuntime().halt(86);
        }
        throw new AssertionError("Runtime.halt returned",cause);
    }
}
