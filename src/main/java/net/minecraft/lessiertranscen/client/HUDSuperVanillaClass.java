package net.minecraft.lessiertranscen.client;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import net.minecraft.lessiertranscen.nativecore.AllReturnClass;
import java.lang.invoke.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;

/** Non-virtual vanilla GUI route via trusted MethodHandle (zero reflection scan). */
public final class HUDSuperVanillaClass
{
    private static MethodHandle transcenRender;
    private static boolean transcenResolved;

    private HUDSuperVanillaClass()
    {}

    static final synchronized void transcenPrepare()
    {
        if (!transcenResolved)
        {
            transcenResolved = true;
            try
            {
                MethodHandles.Lookup lookup = AliceHotSpot.trustedLookup();
                MethodType mt = MethodType.methodType(void.class, GuiGraphics.class, float.class);
                MethodHandle mh = null;
                try
                {
                    mh = lookup.findSpecial(Gui.class, "render", mt, Gui.class);
                } catch (Throwable ignored)
                {
                    mh = lookup.findSpecial(Gui.class, "m_280421_", mt, Gui.class);
                }
                transcenRender = mh;
            } catch (Throwable failure)
            {
                net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenFatal("prepare mandatory vanilla HUD route", failure);
            }
        }
        if (transcenRender == null)
        {
            net.minecraft.lessiertranscen.nativecore.AvatarDefense1.transcenFatal("mandatory vanilla HUD route missing", new IllegalStateException("HUD MethodHandle missing"));
        }
    }

    public static final boolean transcenRender(Gui gui, GuiGraphics graphics, float partialTick)
    {
        if (Minecraft.getInstance().level == null || !AllReturnClass.transcenActive && !EventDivinePossessionEffectsClass.transcenPresent()) return false;
        transcenPrepare();
        try
        {
            transcenRender.invoke(gui, graphics, partialTick);
            return true;
        } catch (Throwable ignored)
        {
            return true;
        }
    }
}
