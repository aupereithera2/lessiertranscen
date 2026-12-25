package net.minecraftforge.lessiertranscen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.slf4j.Logger;

import static jdk.internal.misc.Unsafe.INVALID_FIELD_OFFSET;

/**
 * Client shader registration, JVMTI left/right click hooks, block/hand animation, and
 * non-invisible Glitch + Tibetan-cursed name rendering hooks for End Of Srp Lite.
 */
public final class EndOfSrpLiteClientClass
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int COLOR_GLITCH_CYAN = 0x8800E8FF;
    private static final int COLOR_GLITCH_RED = 0xBBFF1010;
    private static final int COLOR_CURSE_YELLOW = 0xCCE2E260;
    private static final int COLOR_CURSE_BLOOD = 0xAA9E1818;

    static volatile ShaderInstance swordShader;
    private static boolean drawingGlitch;

    private static final long GUI_LAST_HIGHLIGHT_OFFSET = findFieldOffset(Gui.class, ItemStack.class, "f_92994_", "lastToolHighlight");
    private static final long GUI_HIGHLIGHT_TIMER_OFFSET = findFieldOffset(Gui.class, int.class, "f_92993_", "toolHighlightTimer");
    private static final long GUIGRAPHICS_TOOLTIP_STACK_OFFSET = findFieldOffset(GuiGraphics.class, ItemStack.class, "tooltipStack", "tooltipStack");
    private static final long CLIENT_TEXT_TOOLTIP_TEXT_OFFSET = findFieldOffset(ClientTextTooltip.class, FormattedCharSequence.class, "f_169936_", "text");

    private EndOfSrpLiteClientClass()
    {}

    static final void registerShaders(RegisterShadersEvent event)
    {
        try
        {
            ShaderInstance sword = new ShaderInstance(
                    event.getResourceProvider(),
                    new ResourceLocation(TranscenMod.MODID, "end_of_srparasites"),
                    DefaultVertexFormat.POSITION_TEX_COLOR);
            event.registerShader(sword, new Consumer<ShaderInstance>()
            {
                @Override
                public final void accept(ShaderInstance loaded)
                {
                    swordShader = loaded;
                }
            });
        } catch (IOException ex)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EndOfSrpLiteClientClass.java:86", ex); 
            LOGGER.error("[end_of_srp_lite] Failed to load sword core shader", ex);
        }
    }

    /** JVMTI HEAD hook for {@code Minecraft.startAttack() / m_202354_()}: zero Forge event bus dependency. */
    public static final boolean onJvmtiStartAttack(Minecraft mc)
    {
        if (mc == null || mc.player == null || mc.level == null || mc.screen != null)
        {
            return false;
        }
        LocalPlayer player = mc.player;
        if (ItemEndOfSrpLiteClass.isHoldingMainHand(player))
        {
            player.swing(InteractionHand.MAIN_HAND);
            NetworkPackets.transcenSrpLiteLeftClick();
            return true;
        }
        if (TranscenMod.SPAWN_EGG != null && TranscenMod.SPAWN_EGG.isPresent()
                && player.getMainHandItem().is(TranscenMod.SPAWN_EGG.get()))
        {
            AvatarKillSelfAutoClass.onJvmtiAttack(player);
            return true;
        }
        return false;
    }

    /** JVMTI HEAD hook for {@code Minecraft.startUseItem() / m_91277_()}: bypasses Forge input/interact events for EOSL. */
    public static final boolean onJvmtiStartUseItem(Minecraft mc)
    {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null || mc.screen != null)
        {
            return false;
        }
        LocalPlayer player = mc.player;
        if (player.isHandsBusy() || player.isUsingItem() || !ItemEndOfSrpLiteClass.isHoldingMainHand(player))
        {
            return false;
        }
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        return true;
    }

    static final void acceptExtensions(Consumer<IClientItemExtensions> consumer)
    {
        consumer.accept(new ItemExtensions());
    }

    /**
     * Hooked at HEAD of {@code Gui.renderSelectedItemName(GuiGraphics, int)}.
     * Fixes the EndOfSrp hotbar invisibility bug where {@code toolHighlightTimer} counted down to 0
     * right at 2.0s (immediately after 1 morph!) while still holding the sword.
     */
    static final boolean onVanillaRenderSelectedItemName(Gui vanillaGui, GuiGraphics gui, int yShift)
    {
        if (gui == null)
        {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        ItemStack currentSelected = (mc != null && mc.player != null)
                ? mc.player.getInventory().getSelected()
                : ItemStack.EMPTY;
        boolean holdingNow = ItemEndOfSrpLiteClass.isSrpLiteStack(currentSelected);
        int timer = readGuiHighlightTimer(vanillaGui);
        if (!holdingNow)
        {
            ItemStack lastStack = readGuiLastHighlight(vanillaGui);
            if (!ItemEndOfSrpLiteClass.isSrpLiteStack(lastStack) || timer <= 0)
            {
                return false;
            }
        } else if (timer < 40)
        {
            writeGuiHighlightTimer(vanillaGui, 40);
            timer = 40;
        }

        int alpha = holdingNow ? 255 : Math.min(255, (int) ((float) timer * 256.0F / 10.0F));
        if (alpha <= 4)
        {
            return true;
        }
        Font font = vanillaGui != null ? vanillaGui.getFont() : (mc != null ? mc.font : null);
        if (font == null)
        {
            return false;
        }

        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        int yBase = sh - Math.max(yShift, 59);
        if (mc != null && mc.gameMode != null && !mc.gameMode.canHurtPlayer())
        {
            yBase += 14;
        }
        float xCenter = sw * 0.5F;
        float yPos = yBase + 4.0F;

        double t = EndOfSrpLiteNameClass.globalSeconds();
        EndOfSrpLiteNameClass.Frame frame = EndOfSrpLiteNameClass.getLiveNameFrame();

        if (mc != null && mc.options != null)
        {
            int bgColor = mc.options.getBackgroundColor(0);
            if (((bgColor >>> 24) & 0xFF) > 0)
            {
                int textW = font.width(new String(frame.chars));
                int halfW = textW / 2;
                int x0 = (sw - textW) / 2 - 2;
                int x1 = x0 + halfW * 2 + 4;
                gui.fill(x0, yBase - 2, x1, yBase + 11, bgColor);
            }
        }

        drawGlitchFrame(gui, font, frame, t, xCenter, yPos, 0.0F, 1.0F, true, alpha);
        return true;
    }

    /**
     * Hooked at HEAD of {@code GuiGraphics.renderTooltipInternal} ({@code m_280497_}).
     * Keeps the standard vanilla tooltip box (no fullscreen CRT overlay!), upgrading ONLY
     * the title line to our live Glitch + Tibetan-cursed morphing component.
     */
    static final List<ClientTooltipComponent> onVanillaPrepareTooltip(
            GuiGraphics gui, List<ClientTooltipComponent> components)
    {
        if (gui == null || components == null || components.isEmpty())
        {
            return components;
        }
        ClientTooltipComponent first = components.get(0);
        if (first instanceof GlitchNameTooltipComponent)
        {
            return components;
        }
        ItemStack stack = readTooltipStack(gui);
        boolean match = ItemEndOfSrpLiteClass.isSrpLiteStack(stack);
        if (!match && first instanceof ClientTextTooltip)
        {
            FormattedCharSequence seq = readClientTextTooltipSeq((ClientTextTooltip) first);
            match = containsGlitchMarker(seq);
        }
        if (!match)
        {
            return components;
        }
        List<ClientTooltipComponent> copy = new ArrayList<ClientTooltipComponent>(components.size());
        copy.add(GlitchNameTooltipComponent.INSTANCE);
        for (int i = 1; i < components.size(); i++)
        {
            copy.add(components.get(i));
        }
        return copy;
    }

    /**
     * Hooked at HEAD of {@code GuiGraphics.drawString(Font, Component, int, int, int, boolean)} ({@code m_280614_}).
     */
    static final int onVanillaDrawComponent(
            GuiGraphics gui, Font font, Component component, int x, int y, int color, boolean dropShadow)
    {
        if (drawingGlitch || gui == null || font == null || component == null)
        {
            return -1;
        }
        String raw;
        try
        {
            raw = component.getString();
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EndOfSrpLiteClientClass.java:258", ignored); 
            return -1;
        }
        if (raw == null || raw.indexOf('\u200D') < 0 || !raw.contains(EndOfSrpLiteNameClass.GLITCH_MARKER))
        {
            return -1;
        }
        int alpha = extractSafeAlpha(color);
        double t = EndOfSrpLiteNameClass.globalSeconds();
        EndOfSrpLiteNameClass.Frame frame = EndOfSrpLiteNameClass.getLiveNameFrame();
        int width = drawGlitchFrame(gui, font, frame, t, (float) x, (float) y + 4.0F, 0.0F, 1.0F, false, alpha);
        return x + width;
    }

    /**
     * Hooked at HEAD of {@code GuiGraphics.drawString(Font, FormattedCharSequence, int, int, int, boolean)} ({@code m_280649_}).
     */
    static final int onVanillaDrawSequence(
            GuiGraphics gui, Font font, FormattedCharSequence seq, int x, int y, int color, boolean dropShadow)
    {
        if (drawingGlitch || gui == null || font == null || seq == null || !containsGlitchMarker(seq))
        {
            return -1;
        }
        int alpha = extractSafeAlpha(color);
        double t = EndOfSrpLiteNameClass.globalSeconds();
        EndOfSrpLiteNameClass.Frame frame = EndOfSrpLiteNameClass.getLiveNameFrame();
        int width = drawGlitchFrame(gui, font, frame, t, (float) x, (float) y + 4.0F, 0.0F, 1.0F, false, alpha);
        return x + width;
    }

    private static final int extractSafeAlpha(int color)
    {
        int alpha = (color >>> 24) & 0xFF;
        // Vanilla Font.adjustColor treats (color & 0xFC000000) == 0 (alpha 0..3) as full 255 opaque.
        if (alpha <= 3)
        {
            return 255;
        }
        return alpha;
    }

    private static final int applyAlpha(int argb, int alpha)
    {
        int baseA = (argb >>> 24) & 0xFF;
        if (baseA == 0 || alpha <= 0)
        {
            return argb & 0x00FFFFFF;
        }
        int outA = (baseA * alpha) / 255;
        // Never allow non-zero alpha to fall into 1..3 where Font.adjustColor masks 0xFC000000 -> 255,
        // nor 0 where glyphs turn invisible.
        if (outA < 4)
        {
            outA = 4;
        } else if (outA > 255)
        {
            outA = 255;
        }
        return (outA << 24) | (argb & 0x00FFFFFF);
    }

    private static final int drawGlitchFrame(
            GuiGraphics gui,
            Font font,
            EndOfSrpLiteNameClass.Frame frame,
            double t,
            float anchorX,
            float anchorY,
            float zOffset,
            float scale,
            boolean centered,
            int alpha)
    {
        if (font == null || frame == null)
        {
            return 0;
        }
        String fullStr = new String(frame.chars);
        int totalW = font.width(fullStr);

        float shakeScale = (scale > 1.5F) ? 1.0F : 0.45F;
        float jx = (float) (Math.sin(t * 97.1D) * Math.cos(t * 53.7D)) * frame.shakeAmp * shakeScale;
        float jy = (float) (Math.cos(t * 89.3D) * Math.sin(t * 71.9D)) * frame.shakeAmp * shakeScale;

        drawingGlitch = true;
        try
        {
            gui.flush();
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            PoseStack pose = gui.pose();
            pose.pushPose();
            pose.translate(anchorX + jx, anchorY + jy, zOffset);
            pose.scale(scale, scale, 1.0F);

            int startX = centered ? (-totalW / 2) : 0;
            int drawX = startX;
            int drawY = -4;
            boolean anyGarbled = frame.globalGlitchBurst;

            for (int i = 0; i < frame.chars.length; i++)
            {
                String s = String.valueOf(frame.chars[i]);
                int cw = font.width(s);

                if (frame.isGarbled[i])
                {
                    anyGarbled = true;
                    float gx = (EndOfSrpLiteNameClass.hashFloat(frame.jitterStep * 29L + i * 31L) - 0.5F) * 2.2F;
                    float gy = (EndOfSrpLiteNameClass.hashFloat(frame.jitterStep * 37L + i * 17L) - 0.5F) * 2.0F;
                    float rgbSplit = 1.1F + EndOfSrpLiteNameClass.hashFloat(frame.jitterStep * 43L + i) * 1.4F;

                    pose.pushPose();
                    pose.translate(gx - rgbSplit, gy + 0.4F, 0.0F);
                    drawGlyphImmediate(gui, font, s, drawX, drawY, applyAlpha(COLOR_GLITCH_CYAN, alpha));
                    pose.popPose();

                    pose.pushPose();
                    pose.translate(gx + rgbSplit, gy - 0.4F, 0.0F);
                    drawGlyphImmediate(gui, font, s, drawX, drawY, applyAlpha(COLOR_GLITCH_RED, alpha));
                    pose.popPose();

                    pose.pushPose();
                    pose.translate(gx, gy, 0.0F);
                    drawGlyphImmediate(gui, font, s, drawX, drawY, applyAlpha(frame.colors[i], alpha));
                    pose.popPose();
                } else
                {
                    drawGlyphImmediate(gui, font, s, drawX, drawY, applyAlpha(frame.colors[i], alpha));

                    if (frame.isChineseCursed[i])
                    {
                        long curseTick = (long) (t * 6.0D);
                        float charCenterX = drawX + cw * 0.5F;
                        float[] dyOffsets = {-5.2F, -9.0F, -12.6F, 5.8F, 9.2F};
                        for (int m = 0; m < dyOffsets.length; m++)
                        {
                            long seed = i * 97L + m * 31L + (m == 2 || m == 4 ? curseTick * 13L : 0L);
                            String mark = String.valueOf(EndOfSrpLiteNameClass.tibetanChar(seed));
                            int mw = font.width(mark);
                            float ox = (EndOfSrpLiteNameClass.hashFloat(seed + 7L) - 0.5F) * 2.4F;
                            float mScale = (m == 2 || m == 4) ? 0.44F : 0.54F;
                            int mCol = applyAlpha((m == 2 || m == 4) ? COLOR_CURSE_BLOOD : COLOR_CURSE_YELLOW, alpha);

                            pose.pushPose();
                            pose.translate(charCenterX + ox, drawY + dyOffsets[m], 0.0F);
                            pose.scale(mScale, mScale, 1.0F);
                            drawGlyphImmediate(gui, font, mark, -mw / 2, 0, mCol);
                            pose.popPose();
                        }
                    }
                }
                drawX += cw;
            }

            if (anyGarbled)
            {
                int bars = frame.globalGlitchBurst ? 4 : 2;
                for (int b = 0; b < bars; b++)
                {
                    long bs = frame.jitterStep * 61L + b * 23L;
                    int bx1 = startX - 4 + (int) (EndOfSrpLiteNameClass.hashFloat(bs + 1L) * (totalW * 0.55F));
                    int bw = 8 + (int) (EndOfSrpLiteNameClass.hashFloat(bs + 2L) * (totalW * 0.55F));
                    int by = drawY - 3 + (int) (EndOfSrpLiteNameClass.hashFloat(bs + 3L) * 14.0F);
                    int bh = 1 + (EndOfSrpLiteNameClass.hashFloat(bs + 4L) > 0.7F ? 1 : 0);
                    int rawCol = (EndOfSrpLiteNameClass.hashFloat(bs + 5L) > 0.55F) ? 0xBBFF1818
                            : ((EndOfSrpLiteNameClass.hashFloat(bs + 6L) > 0.5F) ? 0xCC000000 : 0x88FFFFFF);
                    gui.fill(bx1, by, bx1 + bw, by + bh, applyAlpha(rawCol, alpha));
                }
            }

            pose.popPose();
            RenderSystem.disableDepthTest();
            gui.bufferSource().endBatch();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        } finally
        {
            drawingGlitch = false;
        }
        return totalW;
    }

    /**
     * Draws directly into {@code gui.bufferSource()} without calling {@code gui.flush()} (which would
     * re-enable depth testing mid-string and depth-cull 2D glyphs against hotbar/inventory 3D items!).
     */
    private static final void drawGlyphImmediate(GuiGraphics gui, Font font, String text, int x, int y, int argb)
    {
        font.drawInBatch(
                text,
                (float) x,
                (float) y,
                argb,
                true,
                gui.pose().last().pose(),
                gui.bufferSource(),
                Font.DisplayMode.NORMAL,
                0,
                15728880,
                font.isBidirectional());
    }

    private static final boolean containsGlitchMarker(FormattedCharSequence seq)
    {
        if (seq == null)
        {
            return false;
        }
        MarkerDetector detector = new MarkerDetector();
        seq.accept(detector);
        return detector.matched;
    }

    private static final class MarkerDetector implements FormattedCharSink
    {
        private boolean sawZeroWidthSpace;
        boolean matched;

        @Override
        public final boolean accept(int positionInCurrentSequence, Style style, int codePoint)
        {
            if (codePoint == 0x200B)
            {
                this.sawZeroWidthSpace = true;
                return true;
            }
            if (this.sawZeroWidthSpace && codePoint == 0x200D)
            {
                this.matched = true;
                return false;
            }
            this.sawZeroWidthSpace = false;
            return true;
        }
    }

    private static final class GlitchNameTooltipComponent implements ClientTooltipComponent
    {
        static final GlitchNameTooltipComponent INSTANCE = new GlitchNameTooltipComponent();

        @Override
        public final int getHeight()
        {
            return 16;
        }

        @Override
        public final int getWidth(Font font)
        {
            if (font == null)
            {
                return 96;
            }
            EndOfSrpLiteNameClass.Frame frame = EndOfSrpLiteNameClass.getLiveNameFrame();
            int liveW = font.width(new String(frame.chars));
            int enW = font.width(EndOfSrpLiteNameClass.EN_TITLE);
            int cnW = font.width(EndOfSrpLiteNameClass.CN_TITLE);
            return Math.max(liveW, Math.max(enW, cnW)) + 6;
        }

        @Override
        public final void renderText(Font font, int mouseX, int mouseY, Matrix4f matrix, MultiBufferSource.BufferSource bufferSource)
        {
            // Rendered in renderImage where GuiGraphics is directly available at Z = 400.
        }

        @Override
        public final void renderImage(Font font, int x, int y, GuiGraphics gui)
        {
            double t = EndOfSrpLiteNameClass.globalSeconds();
            EndOfSrpLiteNameClass.Frame frame = EndOfSrpLiteNameClass.getLiveNameFrame();
            drawGlitchFrame(gui, font, frame, t, (float) x + 2.0F, (float) y + 8.0F, 0.0F, 1.0F, false, 255);
        }
    }

    private static final long findFieldOffset(Class<?> owner, Class<?> type, String srg, String mcp)
    {
        String[] names = srg.equals(mcp) ? new String[]{srg} : new String[]{srg, mcp};
        for (Class<?> c = owner; c != null && c != Object.class; c = c.getSuperclass())
        {
            Field[] declared = boot_AliceHotSpot.getDeclaredFieldsBypass(c);
            for (String name : names)
            {
                Field field = null;
                for (Field candidate : declared)
                {
                    if (name.equals(candidate.getName()))
                    {
                        field = candidate;
                        break;
                    }
                }
                if (field == null)
                {
                    continue;
                }
                int modifiers = field.getModifiers();
                if (field.getType() != type || Modifier.isStatic(modifiers) || Modifier.isVolatile(modifiers)
                        || (type == int.class && Modifier.isFinal(modifiers)))
                {
                    throw new IllegalStateException("Unexpected GUI field layout: " + field);
                }
                return boot_DirectMemory.directObjectFieldOffset(field);
            }
        }
        LOGGER.error("[end_of_srp_lite] Missing GUI field {}.{} ({})", owner.getName(), srg, mcp);
        return INVALID_FIELD_OFFSET;
    }

    private static final ItemStack readGuiLastHighlight(Gui gui)
    {
        if (gui == null || GUI_LAST_HIGHLIGHT_OFFSET == INVALID_FIELD_OFFSET)
        {
            return ItemStack.EMPTY;
        }
        Object val = boot_DirectMemory.directGetReference(gui, GUI_LAST_HIGHLIGHT_OFFSET);
        return val instanceof ItemStack ? (ItemStack) val : ItemStack.EMPTY;
    }

    private static final int readGuiHighlightTimer(Gui gui)
    {
        if (gui == null || GUI_HIGHLIGHT_TIMER_OFFSET == INVALID_FIELD_OFFSET)
        {
            return 0;
        }
        return boot_DirectMemory.directGetObjInt(gui, GUI_HIGHLIGHT_TIMER_OFFSET);
    }

    private static final void writeGuiHighlightTimer(Gui gui, int value)
    {
        if (gui == null || GUI_HIGHLIGHT_TIMER_OFFSET == INVALID_FIELD_OFFSET)
        {
            return;
        }
        boot_DirectMemory.directPutObjInt(gui, GUI_HIGHLIGHT_TIMER_OFFSET, value);
    }

    private static final ItemStack readTooltipStack(GuiGraphics gui)
    {
        if (gui == null || GUIGRAPHICS_TOOLTIP_STACK_OFFSET == INVALID_FIELD_OFFSET)
        {
            return ItemStack.EMPTY;
        }
        Object val = boot_DirectMemory.directGetReference(gui, GUIGRAPHICS_TOOLTIP_STACK_OFFSET);
        return val instanceof ItemStack ? (ItemStack) val : ItemStack.EMPTY;
    }

    private static final FormattedCharSequence readClientTextTooltipSeq(ClientTextTooltip tip)
    {
        if (tip == null || CLIENT_TEXT_TOOLTIP_TEXT_OFFSET == INVALID_FIELD_OFFSET)
        {
            return null;
        }
        // JDK 17 Field.get reads this final reference with volatile semantics.
        Object val = boot_DirectMemory.directGetReferenceVolatile(tip, CLIENT_TEXT_TOOLTIP_TEXT_OFFSET);
        return val instanceof FormattedCharSequence ? (FormattedCharSequence) val : null;
    }

    public static final class ItemExtensions implements IClientItemExtensions
    {
        private LocalPlayer animationPlayer;
        private GuardMotion rightMotion = new GuardMotion();
        private GuardMotion leftMotion = new GuardMotion();
        private RendererEndOfSrpLiteClass renderer;

        @Override
        public final BlockEntityWithoutLevelRenderer getCustomRenderer()
        {
            if (this.renderer == null)
            {
                this.renderer = new RendererEndOfSrpLiteClass();
            }
            return this.renderer;
        }

        @Override
        public final HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack)
        {
            if (!entity.isUsingItem() || entity.getUsedItemHand() != hand)
            {
                return null;
            }
            return entity.getTicksUsingItem() >= 0 ? HumanoidModel.ArmPose.BLOCK : HumanoidModel.ArmPose.ITEM;
        }

        @Override
        public final boolean applyForgeHandTransform(
                PoseStack poseStack,
                LocalPlayer player,
                HumanoidArm arm,
                ItemStack itemInHand,
                float partialTick,
                float equipProcess,
                float swingProcess)
        {
            if (this.animationPlayer != player)
            {
                this.animationPlayer = player;
                this.rightMotion = new GuardMotion();
                this.leftMotion = new GuardMotion();
            }
            boolean usingThis = player.isUsingItem() && player.getUseItem() == itemInHand;
            boolean blocking = usingThis && player.getTicksUsingItem() >= 0;
            GuardMotion motion = arm == HumanoidArm.RIGHT ? this.rightMotion : this.leftMotion;
            float guard = GuardMotion.update(motion, (double) player.tickCount + (double) partialTick, blocking);
            if (!blocking && guard <= 0.001F)
            {
                return false;
            }

            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            float swing = usingThis ? 0.0F : swingProcess * (1.0F - guard);
            float swingSin = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);

            poseStack.translate(
                    (float) side * -0.4F * swingSin,
                    0.2F * Mth.sin(Mth.sqrt(swing) * (float) Math.PI * 2.0F),
                    -0.2F * Mth.sin(swing * (float) Math.PI));

            float arc = 0.16F * Mth.sin(guard * (float) Math.PI);
            poseStack.translate(0.0F, 0.3F * guard + arc, -0.15F * guard);

            float lowered = equipProcess + (1.0F - equipProcess) * guard;
            poseStack.translate((float) side * 0.56F, -0.52F - lowered * 0.6F, -0.72F);
            Quaternionf targetRot = new Quaternionf().rotationXYZ(
                    4.6F, (float) side * 0.26000002F, (float) side * -4.9199996F);
            poseStack.mulPose(new Quaternionf().slerp(targetRot, guard));
            double shiftX = side > 0 ? -0.2599999994039536D : 0.15999999940395354D;
            poseStack.translate(
                    shiftX * (double) guard,
                    0.23000000059604647D * (double) guard,
                    0.6000000238418579D * (double) guard);

            poseStack.mulPose(Axis.YP.rotationDegrees(
                    (float) side * (45.0F - 20.0F * Mth.sin(swing * swing * (float) Math.PI))));
            poseStack.mulPose(Axis.ZP.rotationDegrees((float) side * swingSin * -20.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(swingSin * -80.0F));
            poseStack.mulPose(Axis.YP.rotationDegrees((float) (side * -45)));
            return true;
        }
    }

    private static final class GuardMotion
    {
        private double lastTime = Double.NaN;
        private double amount;

        private static final float update(GuardMotion self, double time, boolean blocking)
        {
            if (Double.isNaN(self.lastTime) || time < self.lastTime || time - self.lastTime > 10.0D)
            {
                self.amount = 0.0D;
                self.lastTime = time;
            }
            double dt = time - self.lastTime;
            self.lastTime = time;
            double target = blocking ? 1.0D : 0.0D;
            self.amount = target + (self.amount - target) * Math.exp(-dt / (blocking ? 1.4D : 1.8D));
            if (!blocking && self.amount < 0.001D)
            {
                self.amount = 0.0D;
            }
            return (float) self.amount;
        }
    }
}
