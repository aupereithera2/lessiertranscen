package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.entity.TranscenAvatarContract;
import net.minecraft.lessiertranscen.entity.TranscenPresence;
import net.minecraft.lessiertranscen.nativecore.TranscenDefense;
import net.minecraft.lessiertranscen.nativecore.TranscenTopology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;

/**
 * Client-side visual, event, and world-removal defense for protected hidden avatars.
 * Defeats RenderLivingEvent.Pre hurtTime/deathTime latches (e.g. DoomedRenderer), render cancellations,
 * spoofed ClientRemovePacket / ClientLevel.removeEntity calls, and inter-tick storage tampering.
 */
public final class TranscenClientDefense {
    public static final int CLEAN_OVERLAY = OverlayTexture.NO_OVERLAY;

    private TranscenClientDefense() {}

    /** Immediately clears any forged hurt/death/removal visual state before rendering. */
    public static final void sanitizeBeforeDraw(Entity entity) {
        if (entity instanceof TranscenAvatarContract avatar && TranscenTopology.transcenProtected(entity)) {
            avatar.transcenSanitizeClient();
        }
    }

    /**
     * Invoked inside {@code LivingEntityRenderer.render} immediately after {@code RenderLivingEvent.Pre}
     * finishes posting. Cancels any foreign attempt to hide our avatar and wipes any hurtTime/deathTime
     * mutation written by Pre-render listeners before {@code setupRotations} or {@code getOverlayCoords}.
     */
    public static final boolean afterRenderPre(boolean canceled, LivingEntity entity) {
        if (TranscenTopology.transcenProtected(entity)) {
            if (canceled) {
                TranscenDefense.transcenAttempt(entity, "client.RenderLivingEvent.Pre.cancel", null);
            }
            sanitizeBeforeDraw(entity);
            return false;
        }
        if (net.minecraft.lessiertranscen.entity.TranscenEntityCalls.isTumbling(entity)) {
            entity.deathTime = 0;
            entity.hurtTime = 20;
            return false;
        }
        return canceled;
    }

    /**
     * Invoked at entry of {@code LivingEntityRenderer.getOverlayCoords}. Forces {@link OverlayTexture#NO_OVERLAY}
     * for live protected avatars unless a legitimate server-confirmed hurt flash is active, neutralizing
     * even Unsafe/JNI field writes to {@code hurtTime}/{@code deathTime}.
     */
    public static final boolean shouldForceCleanOverlay(LivingEntity entity) {
        if (!TranscenTopology.transcenProtected(entity)) {
            return false;
        }
        if (entity instanceof TranscenAvatarContract avatar) {
            if (!avatar.transcenHurtVisualAllowed()) {
                avatar.transcenSanitizeClient();
                return true;
            }
        }
        return false;
    }

    /**
     * Invoked at entry of {@code ClientLevel.removeEntity(int, RemovalReason)}. Refuses to remove
     * a protected alive avatar from the client world.
     */
    public static final boolean allowClientRemove(ClientLevel level, int entityId) {
        if (level == null) {
            return true;
        }
        Entity entity = level.getEntity(entityId);
        if (TranscenTopology.transcenProtected(entity)) {
            TranscenDefense.transcenAttempt(entity, "client.removeEntity", entityId);
            return false;
        }
        Zombie clientAvatar = TranscenPresence.TRANSCEN_CLIENT.get();
        if (clientAvatar != null && clientAvatar.level() == level && clientAvatar.getId() == entityId
                && TranscenTopology.transcenProtected(clientAvatar)) {
            TranscenDefense.transcenAttempt(clientAvatar, "client.removeEntity.retained", entityId);
            return false;
        }
        return true;
    }

    /** Runs every client render frame before entity draw to repair inter-tick client removal/tampering. */
    static final void onClientRenderFrame() {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) {
            return;
        }
        TranscenClientAnchor.transcenFrameRepair(world);
        for (Zombie avatar : TranscenPresence.transcenAll(world)) {
            sanitizeBeforeDraw(avatar);
        }
    }
}
