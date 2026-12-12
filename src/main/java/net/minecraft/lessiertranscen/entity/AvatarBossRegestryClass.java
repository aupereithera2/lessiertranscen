package net.minecraft.lessiertranscen.entity;
import net.minecraft.lessiertranscen.nativecore.TranscenNative;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
/** Independent client ownership, separate from the vanilla packet-controlled boss-event map. */
public final class AvatarBossRegestryClass
{
    public record TranscenBar(Level world,UUID owner,UUID id,int health)
    {}
    private static final Map<UUID,TranscenBar> TRANSCEN_BARS=new LinkedHashMap<>();
    private AvatarBossRegestryClass()
    {}
    public static final synchronized void transcenBind(Level world,UUID owner,UUID id,int health,boolean active)
    {
        if(!active||health<=0)
        {TRANSCEN_BARS.remove(id);return;}
        if(world!=null)TRANSCEN_BARS.put(id,new TranscenBar(world,owner,id,health));
    }
    public static final int transcenHealth(TranscenBar bar)
    {
        for(Zombie avatar:AvatarEntityDefenseClass.transcenAll(bar.world))if(avatar.getUUID().equals(bar.owner))return TranscenNative.isDismissed(avatar)?0:TranscenNative.read(avatar);
        return bar.health;
    }
    public static final synchronized List<TranscenBar> transcenBars(Level world)
    {
        for(Iterator<TranscenBar> iterator=TRANSCEN_BARS.values().iterator();iterator.hasNext();)
        {TranscenBar bar=iterator.next();if(bar.world!=world||transcenHealth(bar)<=0)iterator.remove();}
        return List.copyOf(TRANSCEN_BARS.values());
    }
    public static final synchronized boolean transcenProtect(UUID id)
    {TranscenBar bar=TRANSCEN_BARS.get(id);return bar!=null&&transcenHealth(bar)>0;}
    public static final synchronized void transcenForget(UUID owner)
    {for(Iterator<TranscenBar> iterator=TRANSCEN_BARS.values().iterator();iterator.hasNext();)
    {TranscenBar bar=iterator.next();if(bar.owner.equals(owner))iterator.remove();}}
    public static final synchronized void transcenClear()
    {TRANSCEN_BARS.clear();}
    public static final boolean transcenPacket(ClientboundBossEventPacket packet)
    {
        boolean[] blocked=new boolean[1];
        packet.dispatch(new ClientboundBossEventPacket.Handler()
        {
            private static final void check(boolean[] blocked, UUID id)
            {AvatarAbsoluteDamageClass.transcenSeen(id);blocked[0]=transcenProtect(id)||AvatarAbsoluteDamageClass.transcenProtect(id)||AvatarAbsoluteDamageClass.transcenSuppressed(id);}
            public final void add(UUID id,Component name,float progress,BossEvent.BossBarColor color,BossEvent.BossBarOverlay overlay,boolean dark,boolean music,boolean fog)
            {check(blocked, id);}
            public final void remove(UUID id)
            {check(blocked, id);}
            public final void updateProgress(UUID id,float progress)
            {check(blocked, id);}
            public final void updateName(UUID id,Component name)
            {check(blocked, id);}
            public final void updateStyle(UUID id,BossEvent.BossBarColor color,BossEvent.BossBarOverlay overlay)
            {check(blocked, id);}
            public final void updateProperties(UUID id,boolean dark,boolean music,boolean fog)
            {check(blocked, id);}
        });
        return blocked[0];
    }
}
