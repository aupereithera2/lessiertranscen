package net.minecraft.lessiertranscen.entity;

import net.minecraft.lessiertranscen.TranscenMod;
import net.minecraft.lessiertranscen.boot.TranscenKlassGuard;
import net.minecraft.lessiertranscen.nativecore.TranscenManifestClock;
import net.minecraft.lessiertranscen.nativecore.TranscenNative;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The independently retained entity is authoritative for queries, backed by native strong refs. */
@Mod.EventBusSubscriber(modid = TranscenMod.MODID)
public final class TranscenPresence {
    public static final AtomicReference<Zombie> TRANSCEN_SERVER = new AtomicReference<>();
    public static final AtomicReference<Zombie> TRANSCEN_CLIENT = new AtomicReference<>();
    private static final StackWalker UNLOAD_WALKER = StackWalker.getInstance();

    private static final AtomicReference<Zombie> transcenSlot(Level level) {
        return level.isClientSide ? TRANSCEN_CLIENT : TRANSCEN_SERVER;
    }

    public static final void transcenEnroll(Zombie avatar) {
        TranscenKlassGuard.registerAvatar(avatar);
        TranscenKlassGuard.registerLevel(avatar.level());
        transcenSlot(avatar.level()).compareAndSet(null, avatar);
        if (avatar.level().isClientSide) {
            TranscenAuthority.enrollClientShell(avatar);
        } else if (TranscenNative.activated(avatar)) {
            TranscenAuthority.enrollServer(avatar);
        }
    }

    public static final List<Zombie> transcenAll(Level level) {
        if (level == null) return List.of();
        var result = new ArrayList<>(TranscenAnchor.transcenRetained(level));
        var first = transcenSlot(level).get();
        if (first != null) {
            TranscenKlassGuard.ensureAvatarKlass(first);
        }
        if (first != null && first.level() == level
                && !TranscenNative.isDismissed(first)
                && TranscenNative.read(first) > 0
                && !result.contains(first)) {
            result.add(first);
        }
        // Native strong-reference recovery: even if a static reference scrubber clears Java maps,
        // recover live anchored Avatars directly from native C and re-anchor them.
        Object[] nativeHeld = TranscenNative.retained(level);
        if (nativeHeld != null) {
            for (Object obj : nativeHeld) {
                if (obj == null) continue;
                TranscenKlassGuard.ensureAvatarKlass(obj);
                if (obj instanceof Zombie avatar && avatar instanceof TranscenAvatarContract
                        && !TranscenNative.isDismissed(avatar) && TranscenNative.read(avatar) > 0) {
                    transcenEnroll(avatar);
                    TranscenAnchor.transcenEnsureCaptured(avatar);
                    if (!result.contains(avatar)) {
                        result.add(avatar);
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    public static final void transcenRelease(Zombie avatar) {
        if (!avatar.level().isClientSide) {
            TranscenManifestClock.transcenForget(avatar.getUUID());
        }
        TranscenAuthority.release(avatar.getUUID(), avatar.level().isClientSide);
        TranscenNative.releaseEntity(avatar);
        TranscenKlassGuard.unregisterAvatar(avatar);
        TranscenAnchor.transcenForget(avatar);
        transcenSlot(avatar.level()).compareAndSet(avatar, null);
    }

    private static final boolean isGenuineUnload(Level level) {
        if (level instanceof ServerLevel serverLevel) {
            var server = serverLevel.getServer();
            boolean serverStopping = server == null || !server.isRunning();
            boolean removedFromServer = true;
            if (!serverStopping) {
                for (ServerLevel active : server.getAllLevels()) {
                    if (active == serverLevel) {
                        removedFromServer = false;
                        break;
                    }
                }
            }
            if (!serverStopping && !removedFromServer) {
                return false;
            }
            return UNLOAD_WALKER.walk(frames -> frames.anyMatch(f -> {
                String cn = f.getClassName();
                return cn.startsWith("net.minecraft.server.") || cn.startsWith("net.minecraftforge.server.");
            }));
        }
        return UNLOAD_WALKER.walk(frames -> frames.anyMatch(f -> f.getClassName().startsWith("net.minecraft.client.Minecraft")));
    }

    @SubscribeEvent
    public static final void transcenUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            if (!isGenuineUnload(level)) {
                return;
            }
            var avatar = transcenSlot(level).get();
            if (avatar != null && avatar.level() == level) transcenRelease(avatar);
            TranscenAuthority.clearWorld(level);
            TranscenLivingIndex.purgeWorld(level);
            TranscenNative.releaseWorld(level);
            TranscenKlassGuard.unregisterLevel(level);
            TranscenSight.transcenClear(level);
            TranscenAnchor.transcenClear(level);
        }
    }
}
