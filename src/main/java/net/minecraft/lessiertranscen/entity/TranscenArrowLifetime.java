package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import java.util.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Lifetime also advances when a high-speed arrow leaves the ticking chunks. */
@Mod.EventBusSubscriber(modid = TranscenMod.MODID)
public final class TranscenArrowLifetime {
    private static final Map<Level, Map<AbstractArrow, Long>> TRANSCEN_ENDS = Collections.synchronizedMap(new IdentityHashMap<>());

    private TranscenArrowLifetime() {}

    static final void transcenTrack(AbstractArrow arrow) {
        int life = arrow instanceof TranscenArrowContract c ? c.transcenLifetime() : 0;
        synchronized (TRANSCEN_ENDS) {
            TRANSCEN_ENDS.computeIfAbsent(arrow.level(), level -> new IdentityHashMap<>())
                    .put(arrow, arrow.level().getGameTime() + Math.max(0, 20 - life));
        }
    }

    public static final void transcenForget(AbstractArrow arrow) {
        synchronized (TRANSCEN_ENDS) {
            var entries = TRANSCEN_ENDS.get(arrow.level());
            if (entries != null) entries.remove(arrow);
        }
    }

    public static final void transcenClear(Level level) {
        List<AbstractArrow> arrows;
        synchronized (TRANSCEN_ENDS) {
            var entries = TRANSCEN_ENDS.remove(level);
            arrows = entries == null ? List.of() : new ArrayList<>(entries.keySet());
        }
        for (var arrow : arrows) {
            if (arrow instanceof TranscenArrowContract c) c.transcenVanish(!level.isClientSide);
            else arrow.discard();
        }
    }

    @SubscribeEvent
    public static final void transcenTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        transcenLevelTick(event.level);
    }

    public static final void transcenLevelTick(Level world) {
        if (world == null) return;
        var expired = new ArrayList<AbstractArrow>();
        synchronized (TRANSCEN_ENDS) {
            var entries = TRANSCEN_ENDS.get(world);
            if (entries == null) return;
            long now = world.getGameTime();
            for (var entry : entries.entrySet()) if (now >= entry.getValue()) expired.add(entry.getKey());
        }
        for (var arrow : expired) {
            if (arrow instanceof TranscenArrowContract c) c.transcenVanish(true);
            else arrow.discard();
        }
    }

    @SubscribeEvent
    public static final void transcenUnload(LevelEvent.Unload event) {
        synchronized (TRANSCEN_ENDS) {
            TRANSCEN_ENDS.remove(event.getLevel());
        }
    }
}
