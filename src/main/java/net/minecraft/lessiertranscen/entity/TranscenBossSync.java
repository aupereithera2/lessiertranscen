package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.LivingEntity;
import sun.misc.Unsafe;

/** Discover vanilla and custom BossEvent fields via cached Unsafe offsets and MethodHandles. */
public final class TranscenBossSync {
    private static final Unsafe UNSAFE = AliceHotSpot.unsafe();

    public record TranscenBar(UUID id, net.minecraft.network.chat.Component name, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay) {}
    private record BossSlot(long offset, boolean directBar, boolean foreignLink) {}
    private record BossAdapter(MethodHandle removeAll, MethodHandle setVisible, MethodHandle getPlayers) {}

    private static final Map<LivingEntity, List<TranscenBar>> TRANSCEN_SNAPSHOTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<LivingEntity, Set<BossEvent>> TRANSCEN_EVENTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<BossEvent, LivingEntity> BAR_OWNERS = Collections.synchronizedMap(new WeakHashMap<>());

    private static final ClassValue<BossAdapter> TRANSCEN_ADAPTERS = new ClassValue<>() {
        @Override
        protected final BossAdapter computeValue(Class<?> cls) {
            if (ServerBossEvent.class.isAssignableFrom(cls)) {
                return new BossAdapter(null, null, null);
            }
            var lookup = AliceHotSpot.trustedLookup();
            MethodHandle removeAll = null;
            MethodHandle setVisible = null;
            MethodHandle getPlayers = null;
            try { removeAll = lookup.findVirtual(cls, "removeAllPlayers", MethodType.methodType(void.class)); } catch (Throwable ignored) {}
            try { setVisible = lookup.findVirtual(cls, "setVisible", MethodType.methodType(void.class, boolean.class)); } catch (Throwable ignored) {}
            try { getPlayers = lookup.findVirtual(cls, "getPlayers", MethodType.methodType(Collection.class)); } catch (Throwable ignored) {}
            return new BossAdapter(removeAll, setVisible, getPlayers);
        }
    };

    private static final ClassValue<BossSlot[]> TRANSCEN_SLOTS = new ClassValue<>() {
        @Override
        protected final BossSlot[] computeValue(Class<?> cls) {
            List<BossSlot> out = new ArrayList<>();
            for (Class<?> type = cls; type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : AliceHotSpot.getDeclaredFieldsBypass(type)) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    Class<?> ft = field.getType();
                    boolean direct = BossEvent.class.isAssignableFrom(ft);
                    boolean col = Map.class.isAssignableFrom(ft) || Collection.class.isAssignableFrom(ft);
                    boolean linked = net.minecraft.lessiertranscen.nativecore.TranscenAllReturn.transcenForeign(ft.getName().replace('.', '/'));
                    if (!direct && !col && !linked) continue;
                    try {
                        out.add(new BossSlot(UNSAFE.objectFieldOffset(field), direct, linked));
                    } catch (Throwable ignored) {}
                }
            }
            return out.toArray(BossSlot[]::new);
        }
    };

    private TranscenBossSync() {}

    private static final Set<BossEvent> transcenFind(LivingEntity target) {
        Set<BossEvent> result = Collections.newSetFromMap(new IdentityHashMap<>());
        transcenCollect(target, result, Collections.newSetFromMap(new IdentityHashMap<>()), 1);
        return result;
    }

    private static final void transcenCollect(Object owner, Set<BossEvent> result, Set<Object> seen, int depth) {
        if (owner == null || !seen.add(owner)) return;
        for (BossSlot slot : TRANSCEN_SLOTS.get(owner.getClass())) {
            Object value = UNSAFE.getObject(owner, slot.offset);
            if (value == null) continue;
            if (value instanceof BossEvent bar) result.add(bar);
            else if (value instanceof Map<?, ?> map) {
                for (var item : map.values()) if (item instanceof BossEvent bar) result.add(bar);
            } else if (value instanceof Collection<?> items) {
                for (var item : items) if (item instanceof BossEvent bar) result.add(bar);
            } else if (depth > 0 && slot.foreignLink && !(value instanceof net.minecraft.world.entity.Entity)) {
                transcenCollect(value, result, seen, depth - 1);
            }
        }
    }

    private static final Collection<ServerPlayer> transcenViewers(BossEvent bar) {
        if (bar instanceof ServerBossEvent serverBar) return serverBar.getPlayers();
        var mh = TRANSCEN_ADAPTERS.get(bar.getClass()).getPlayers;
        if (mh != null) {
            try {
                Object result = mh.invoke(bar);
                if (result instanceof Collection<?> col) {
                    var players = new ArrayList<ServerPlayer>(col.size());
                    for (var item : col) if (item instanceof ServerPlayer sp) players.add(sp);
                    return players;
                }
            } catch (Throwable ignored) {}
        }
        return List.of();
    }

    private static final void transcenHide(BossEvent bar) {
        try { bar.setProgress(0F); } catch (Throwable ignored) {}
        if (bar instanceof ServerBossEvent serverBar) {
            serverBar.removeAllPlayers();
            serverBar.setVisible(false);
            return;
        }
        var adapter = TRANSCEN_ADAPTERS.get(bar.getClass());
        if (adapter.removeAll != null) {
            try { adapter.removeAll.invoke(bar); } catch (Throwable ignored) {}
        }
        if (adapter.setVisible != null) {
            try { adapter.setVisible.invoke(bar, false); } catch (Throwable ignored) {}
        }
    }

    static final void transcenRetire(LivingEntity target) {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel world)) return;
        transcenRemember(target);
        var ids = new HashSet<UUID>();
        ids.add(target.getUUID());
        for (var view : TRANSCEN_SNAPSHOTS.getOrDefault(target, List.of())) ids.add(view.id());
        Set<ServerPlayer> viewers = Collections.newSetFromMap(new IdentityHashMap<>());
        viewers.addAll(world.players());
        for (var bar : TRANSCEN_EVENTS.getOrDefault(target, Set.of())) {
            ids.add(bar.getId());
            viewers.addAll(transcenViewers(bar));
            transcenHide(bar);
        }
        for (var id : ids) {
            var packet = ClientboundBossEventPacket.createRemovePacket(id);
            for (var viewer : viewers) viewer.connection.send(packet);
        }
    }

    static final void transcenRemember(LivingEntity target) {
        var bars = transcenFind(target);
        if (bars.isEmpty()) return;
        var retained = TRANSCEN_EVENTS.computeIfAbsent(target, key -> Collections.newSetFromMap(new IdentityHashMap<>()));
        retained.addAll(bars);
        var views = new LinkedHashMap<UUID, TranscenBar>();
        for (var view : TRANSCEN_SNAPSHOTS.getOrDefault(target, List.of())) views.put(view.id(), view);
        for (var bar : bars) {
            BAR_OWNERS.put(bar, target);
            views.put(bar.getId(), new TranscenBar(bar.getId(), bar.getName().copy(), bar.getColor(), bar.getOverlay()));
        }
        TRANSCEN_SNAPSHOTS.put(target, List.copyOf(views.values()));
    }

    public static final float clampProgress(BossEvent bar, float progress) {
        if (bar == null || BAR_OWNERS.isEmpty()) return progress;
        LivingEntity owner = BAR_OWNERS.get(bar);
        if (owner == null || owner instanceof TranscenAvatarContract) return progress;
        if (TranscenSeverance.transcenForcedZero(owner)) return 0.0F;
        float max = owner.getMaxHealth();
        if (max > 0.0F) {
            float cap = net.minecraft.util.Mth.clamp(TranscenDamage.currentHealth(owner) / max, 0.0F, 1.0F);
            if (progress > cap) return cap;
        }
        return progress;
    }

    static final void transcenZero(LivingEntity target) {
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel level) || target instanceof TranscenAvatarContract || TranscenDamage.transcenIgnored(target)) return;
        transcenRemember(target);
        var views = TRANSCEN_SNAPSHOTS.getOrDefault(target, List.of());
        net.minecraft.lessiertranscen.network.TranscenPackets.transcenZero(target, views);
        for (var bar : transcenFind(target)) send(bar, 0);
        level.getChunkSource().broadcastAndSend(target, new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(target.getId(), List.of(net.minecraft.network.syncher.SynchedEntityData.DataValue.create(LivingEntity.DATA_HEALTH_ID, 0F))));
    }

    static final void update(LivingEntity target) {
        if (target.level().isClientSide) return;
        Set<BossEvent> sent = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BossSlot slot : TRANSCEN_SLOTS.get(target.getClass())) {
            if (!slot.directBar) continue;
            if (UNSAFE.getObject(target, slot.offset) instanceof BossEvent bar && sent.add(bar)) {
                BAR_OWNERS.put(bar, target);
                var max = target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
                send(bar, TranscenDamage.currentHealth(target) / Math.max(1, max == null ? target.getMaxHealth() : (float) max.getValue()));
            }
        }
    }

    static final void send(BossEvent bar, float progress) {
        bar.setProgress(net.minecraft.util.Mth.clamp(progress, 0, 1));
        var packet = ClientboundBossEventPacket.createUpdateProgressPacket(bar);
        for (var player : transcenViewers(bar)) player.connection.send(packet);
    }
}
