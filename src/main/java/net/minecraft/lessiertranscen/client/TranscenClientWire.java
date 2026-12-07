package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.entity.*;
import net.minecraft.lessiertranscen.nativecore.EngenderHooks;
import net.minecraft.lessiertranscen.network.TranscenPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

public final class TranscenClientWire {
    public static final void transcenZero(TranscenPackets.TranscenZero message) {
        var world = Minecraft.getInstance().level;
        if (world == null) return;
        var entity = world.getEntity(message.id());
        var living = entity instanceof LivingEntity target && entity.getUUID().equals(message.entity()) ? target : null;
        TranscenZeroBars.transcenAccept(world, message.id(), message.entity(), living, message.bars());
        if (message.entity() != null) TranscenSeverance.TRANSCEN_CLIENT_UUID_START.putIfAbsent(message.entity(), System.currentTimeMillis());
        if (living != null) {
            TranscenSeverance.transcenAccept(living, 0);
            TranscenSeverance.TRANSCEN_CLIENT_PROXIES.add(new TranscenSeverance.TranscenProxy(living.getUUID(), living.getClass(), living.getX(), living.getY(), living.getZ(), System.currentTimeMillis()));
        }
    }

    public static final void transcenBoss(TranscenPackets.TranscenBossBinding message) {
        TranscenBossRegistry.transcenBind(Minecraft.getInstance().level, message.owner(), message.bar(), message.health(), message.active());
    }

    public static final void transcenFacing(TranscenPackets.TranscenFacing message) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(message.id()) instanceof TranscenAvatarContract avatar
                && avatar.transcenAsZombie().getUUID().equals(message.owner())) {
            avatar.transcenOrientation(message.yaw(), message.pitch(), message.head(), message.body());
        }
    }

    public static final void transcenAccept(TranscenPackets.TranscenMessage message) {
        if (message.kind() == 4) {
            TranscenAuthority.release(message.uuid(), true);
        }
        if (message.kind() == 0 && message.value() <= 0 && message.uuid() != null) {
            TranscenSeverance.TRANSCEN_CLIENT_UUID_START.putIfAbsent(message.uuid(), System.currentTimeMillis());
        } else if (message.kind() == 1 && message.uuid() != null) {
            TranscenSeverance.TRANSCEN_CLIENT_UUID_START.remove(message.uuid());
            TranscenSeverance.TRANSCEN_CLIENT_PROXIES.removeIf(p -> message.uuid().equals(p.uuid()));
        }
        var world = Minecraft.getInstance().level;
        if (world == null) return;
        var entity = world.getEntity(message.id());
        if (entity == null || !entity.getUUID().equals(message.uuid())) return;
        switch (message.kind()) {
            case 0 -> {
                if (entity instanceof LivingEntity living) TranscenSeverance.transcenAccept(living, message.value());
                else if (message.value() <= 0) TranscenSeverance.transcenAcceptEntity(entity);
                if (message.value() <= 0) TranscenSeverance.TRANSCEN_CLIENT_PROXIES.add(new TranscenSeverance.TranscenProxy(entity.getUUID(), entity.getClass(), entity.getX(), entity.getY(), entity.getZ(), System.currentTimeMillis()));
            }
            case 1 -> { TranscenExecution.transcenRemember(entity); TranscenExecution.transcenErase(entity); }
            case 2 -> { if (entity instanceof TranscenArrowContract arrow) arrow.transcenVanish(false); }
            case 3 -> { if (entity instanceof LivingEntity living) EngenderHooks.syncKarma(living, message.value(), message.extra()); }
            case 4 -> { if (entity instanceof TranscenAvatarContract avatar) avatar.transcenDismiss(); }
            case 5 -> { if (entity instanceof TranscenAvatarContract) net.minecraft.lessiertranscen.nativecore.TranscenNative.mirror(entity, Math.round(message.value())); }
        }
    }
}
