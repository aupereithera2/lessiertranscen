package net.minecraft.lessiertranscen;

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
                MethodHandles.Lookup lookup = boot_AliceHotSpot.TRUSTED_LOOKUP;
                MethodType mt = MethodType.methodType(void.class, GuiGraphics.class, float.class);
                MethodHandle mh = null;
                try
                {
                    mh = lookup.findSpecial(Gui.class, "m_280421_", mt, Gui.class);
                } catch (Throwable ignored)
                { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("HUDSuperVanillaClass.java:29", ignored); 
                    mh = lookup.findSpecial(Gui.class, "render", mt, Gui.class);
                }
                transcenRender = mh;
            } catch (Throwable failure)
            {
                net.minecraft.lessiertranscen.nativecore_AvatarDefense1.transcenFatal("prepare mandatory vanilla HUD route", failure);
            }
        }
        if (transcenRender == null)
        {
            net.minecraft.lessiertranscen.nativecore_AvatarDefense1.transcenFatal("mandatory vanilla HUD route missing", new IllegalStateException("HUD MethodHandle missing"));
        }
    }

    static final boolean transcenRender(Gui gui, GuiGraphics graphics, float partialTick)
    {
        if (Minecraft.getInstance().level == null || !nativecore_AllReturnClass.transcenActive && !EventDivinePossessionEffectsClass.transcenPresent()) return false;
        transcenPrepare();
        try
        {
            transcenRender.invoke(gui, graphics, partialTick);
            return true;
        } catch (Throwable ignored)
        { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("HUDSuperVanillaClass.java:53", ignored); 
            return true;
        }
    }
}
