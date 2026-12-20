package net.minecraftforge.lessiertranscen;

import java.util.concurrent.locks.LockSupport;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Dynamic 26 Hz wall-clock cycling garbled + Tibetan-cursed name state for End Of Srp Lite.
 */
public final class EndOfSrpLiteNameClass
{
    public static final String GLITCH_MARKER = "\u200B\u200D";
    public static final String GARBLED_CHARS =
            "\u2588\u2593\u2592\u2591#@%&?!$*+=~^<>[]/\\|0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    public static final String TIBETAN_CURSE =
            "\u0F04\u0F05\u0F06\u0F08\u0F11\u0F12\u0F13\u0F14\u0F15\u0F16\u0F17\u0F1A\u0F1B\u0F1C"
                    + "\u0F40\u0F41\u0F42\u0F44\u0F45\u0F46\u0F47\u0F49\u0F4F\u0F50\u0F51\u0F53\u0F54\u0F55"
                    + "\u0F56\u0F58\u0F59\u0F5A\u0F5B\u0F5D\u0F5E\u0F5F\u0F60\u0F61\u0F62\u0F63\u0F64\u0F66\u0F67\u0F68";

    public static final String CN_TITLE = "\u4f2a \u00b7 \u5bc4\u7fa4\u7ec8\u7109";
    public static final int[] CN_CHAR_INDICES = {0, 2, 4, 5, 6, 7};
    public static final String EN_TITLE = "END OF SRP LITE";
    public static final int[] EN_LETTER_INDICES = {0, 1, 2, 4, 5, 7, 8, 9, 11, 12, 13, 14};

    public static final int COLOR_RED = 0xFFE61818;
    public static final int COLOR_YELLOW = 0xFFE2E260;

    public static final double GARBLE_HZ = 26.0D;

    private static final long GLOBAL_START_NANOS = System.nanoTime();
    private static final long WORKER_SLEEP_NANOS = 8_000_000L;

    private static volatile boolean workerStarted;
    private static volatile Frame liveNameFrame;
    private static volatile double liveNameSeconds;
    private static volatile Component liveNameComponent;

    static
    {
        double initT = 0.0D;
        Frame initFrame = computeFrame(initT);
        liveNameFrame = initFrame;
        liveNameSeconds = initT;
        liveNameComponent = buildComponentFromFrame(initFrame);
        ensureWorkerStarted();
    }

    private EndOfSrpLiteNameClass()
    {}

    public static final class Frame
    {
        public final char[] chars;
        public final int[] colors;
        public final boolean[] isGarbled;
        public final boolean[] isChineseCursed;
        public final float shakeAmp;
        public final boolean globalGlitchBurst;
        public final long jitterStep;

        public Frame(
                char[] chars,
                int[] colors,
                boolean[] isGarbled,
                boolean[] isChineseCursed,
                float shakeAmp,
                boolean globalGlitchBurst,
                long jitterStep)
        {
            this.chars = chars;
            this.colors = colors;
            this.isGarbled = isGarbled;
            this.isChineseCursed = isChineseCursed;
            this.shakeAmp = shakeAmp;
            this.globalGlitchBurst = globalGlitchBurst;
            this.jitterStep = jitterStep;
        }
    }

    private static final void ensureWorkerStarted()
    {
        if (workerStarted)
        {
            return;
        }
        synchronized (EndOfSrpLiteNameClass.class)
        {
            if (workerStarted)
            {
                return;
            }
            workerStarted = true;
            boot_AliceHotSpot.spawnNativeDaemon("SrParasitesLite-GarbleThread", new Runnable()
            {
                @Override
                public final void run()
                {
                    workerLoop();
                }
            }, Math.min(Thread.MAX_PRIORITY, Thread.NORM_PRIORITY + 2));
        }
    }

    private static final void workerLoop()
    {
        long lastNameStep = Long.MIN_VALUE;
        while (true)
        {
            try
            {
                long now = System.nanoTime();
                double globalT = (now - GLOBAL_START_NANOS) * 1.0e-9D;
                liveNameSeconds = globalT;
                long nameStep = (long) (globalT * GARBLE_HZ);
                if (nameStep != lastNameStep)
                {
                    lastNameStep = nameStep;
                    Frame frame = computeFrame(globalT);
                    liveNameFrame = frame;
                    liveNameComponent = buildComponentFromFrame(frame);
                }
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("EndOfSrpLiteNameClass.java:124", ignored); 
            }
            LockSupport.parkNanos(WORKER_SLEEP_NANOS);
        }
    }

    static final double globalSeconds()
    {
        ensureWorkerStarted();
        return (System.nanoTime() - GLOBAL_START_NANOS) * 1.0e-9D;
    }

    static final Frame getLiveNameFrame()
    {
        ensureWorkerStarted();
        Frame f = liveNameFrame;
        return f != null ? f : computeFrame((System.nanoTime() - GLOBAL_START_NANOS) * 1.0e-9D);
    }

    private static final long mixHash(long seed)
    {
        long h = seed * 6364136223846793005L + 0x9E3779B97F4A7C15L;
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        return h;
    }

    static final float hashFloat(long seed)
    {
        return (mixHash(seed) & 0xFFFFFFL) / (float) 0x1000000L;
    }

    private static final char garbledChar(long tickSeed, int slot)
    {
        long h = mixHash(tickSeed * 131L + slot * 997L + 17L);
        int idx = (int) (Long.remainderUnsigned(h, GARBLED_CHARS.length()));
        return GARBLED_CHARS.charAt(idx);
    }

    static final char tibetanChar(long seed)
    {
        long h = mixHash(seed);
        int idx = (int) (Long.remainderUnsigned(h, TIBETAN_CURSE.length()));
        return TIBETAN_CURSE.charAt(idx);
    }

    private static final boolean isRandomHoldGlitchFlash(double t)
    {
        double slotLen = 1.45D;
        long win = (long) Math.floor(t / slotLen);
        double local = t - win * slotLen;
        double start = 0.25D + hashFloat(win * 37L + 11L) * 0.85D;
        double dur = 0.20D + hashFloat(win * 53L + 29L) * 0.10D;
        return local >= start && local <= start + dur;
    }

    private static final Frame computeFrame(double t)
    {
        long jitterStep = (long) (t * GARBLE_HZ);
        return computeCycleFrame(t, t, jitterStep);
    }

    private static final Frame computeCycleFrame(double rel, double absT, long jitterStep)
    {
        double cyc = ((rel % 13.30D) + 13.30D) % 13.30D;
        if (cyc < 0.45D)
        {
            int totalCn = CN_CHAR_INDICES.length;
            int vanished = Math.min(totalCn, (int) Math.floor((cyc / 0.45D) * (double) totalCn) + 1);
            char[] chars = CN_TITLE.toCharArray();
            int[] colors = new int[chars.length];
            boolean[] isGarbled = new boolean[chars.length];
            boolean[] isChineseCursed = new boolean[chars.length];
            for (int i = 0; i < chars.length; i++)
            {
                colors[i] = COLOR_YELLOW;
            }
            for (int k = 0; k < totalCn; k++)
            {
                int pos = CN_CHAR_INDICES[k];
                if (k < vanished)
                {
                    chars[pos] = garbledChar(jitterStep, pos + 10);
                    colors[pos] = COLOR_RED;
                    isGarbled[pos] = true;
                } else
                {
                    isChineseCursed[pos] = isCursedChineseSlot(pos);
                }
            }
            return new Frame(chars, colors, isGarbled, isChineseCursed, 2.0F, true, jitterStep);
        }
        if (cyc < 1.95D)
        {
            double p = (cyc - 0.45D) / 1.50D;
            double letterProg = p * EN_LETTER_INDICES.length;
            int activeIdx = Math.min(EN_LETTER_INDICES.length - 1, (int) Math.floor(letterProg));
            double sub = letterProg - Math.floor(letterProg);
            char[] chars = new char[EN_TITLE.length()];
            int[] colors = new int[EN_TITLE.length()];
            boolean[] isGarbled = new boolean[EN_TITLE.length()];
            boolean[] isChineseCursed = new boolean[EN_TITLE.length()];
            for (int i = 0; i < EN_TITLE.length(); i++)
            {
                if (EN_TITLE.charAt(i) == ' ')
                {
                    chars[i] = ' ';
                    colors[i] = COLOR_YELLOW;
                } else
                {
                    chars[i] = garbledChar(jitterStep, i + 20);
                    colors[i] = COLOR_RED;
                    isGarbled[i] = true;
                }
            }
            for (int k = 0; k < EN_LETTER_INDICES.length; k++)
            {
                int pos = EN_LETTER_INDICES[k];
                char upper = EN_TITLE.charAt(pos);
                if (k < activeIdx)
                {
                    chars[pos] = upper;
                    colors[pos] = COLOR_YELLOW;
                    isGarbled[pos] = false;
                } else if (k == activeIdx)
                {
                    chars[pos] = (sub < 0.5D) ? Character.toLowerCase(upper) : upper;
                    colors[pos] = COLOR_YELLOW;
                    isGarbled[pos] = false;
                }
            }
            return new Frame(chars, colors, isGarbled, isChineseCursed, 1.6F, false, jitterStep);
        }
        if (cyc < 6.95D)
        {
            boolean flash = isRandomHoldGlitchFlash(absT);
            char[] chars = EN_TITLE.toCharArray();
            int[] colors = new int[chars.length];
            boolean[] isGarbled = new boolean[chars.length];
            boolean[] isChineseCursed = new boolean[chars.length];
            for (int i = 0; i < chars.length; i++)
            {
                colors[i] = COLOR_YELLOW;
                if (flash && chars[i] != ' ' && hashFloat(jitterStep * 17L + i * 11L) > 0.22F)
                {
                    chars[i] = garbledChar(jitterStep, i + 70);
                    colors[i] = COLOR_RED;
                    isGarbled[i] = true;
                }
            }
            return new Frame(chars, colors, isGarbled, isChineseCursed, flash ? 2.8F : 0.65F, flash, jitterStep);
        }
        if (cyc < 7.40D)
        {
            int vanished = Math.min(EN_LETTER_INDICES.length,
                    (int) Math.floor(((cyc - 6.95D) / 0.45D) * EN_LETTER_INDICES.length) + 1);
            char[] chars = EN_TITLE.toCharArray();
            int[] colors = new int[chars.length];
            boolean[] isGarbled = new boolean[chars.length];
            boolean[] isChineseCursed = new boolean[chars.length];
            for (int i = 0; i < chars.length; i++)
            {
                colors[i] = COLOR_YELLOW;
            }
            for (int k = 0; k < vanished; k++)
            {
                int pos = EN_LETTER_INDICES[k];
                chars[pos] = garbledChar(jitterStep, pos + 30);
                colors[pos] = COLOR_RED;
                isGarbled[pos] = true;
            }
            return new Frame(chars, colors, isGarbled, isChineseCursed, 2.0F, true, jitterStep);
        }
        if (cyc < 8.30D)
        {
            return morphToCn((cyc - 7.40D) / 0.90D, jitterStep, 40);
        }
        return holdCn(absT, jitterStep);
    }

    private static final boolean isCursedChineseSlot(int pos)
    {
        return pos >= 0 && pos < CN_TITLE.length() && CN_TITLE.charAt(pos) != '\u00b7' && CN_TITLE.charAt(pos) != ' ';
    }

    private static final Frame morphToCn(double u, long jitterStep, int salt)
    {
        int totalCn = CN_CHAR_INDICES.length;
        int revealed = Math.min(totalCn, (int) Math.floor(u * (double) totalCn) + 1);
        char[] chars = CN_TITLE.toCharArray();
        int[] colors = new int[chars.length];
        boolean[] isGarbled = new boolean[chars.length];
        boolean[] isChineseCursed = new boolean[chars.length];
        for (int i = 0; i < chars.length; i++)
        {
            colors[i] = COLOR_YELLOW;
        }
        for (int k = 0; k < totalCn; k++)
        {
            int pos = CN_CHAR_INDICES[k];
            if (k < revealed)
            {
                colors[pos] = COLOR_YELLOW;
                isChineseCursed[pos] = isCursedChineseSlot(pos);
            } else
            {
                chars[pos] = garbledChar(jitterStep, pos + salt);
                colors[pos] = COLOR_RED;
                isGarbled[pos] = true;
            }
        }
        return new Frame(chars, colors, isGarbled, isChineseCursed, 1.6F, false, jitterStep);
    }

    private static final Frame holdCn(double absT, long jitterStep)
    {
        int totalCn = CN_CHAR_INDICES.length;
        boolean flash = isRandomHoldGlitchFlash(absT);
        char[] chars = CN_TITLE.toCharArray();
        int[] colors = new int[chars.length];
        boolean[] isGarbled = new boolean[chars.length];
        boolean[] isChineseCursed = new boolean[chars.length];
        for (int i = 0; i < chars.length; i++)
        {
            colors[i] = COLOR_YELLOW;
        }
        for (int k = 0; k < totalCn; k++)
        {
            int pos = CN_CHAR_INDICES[k];
            if (flash && hashFloat(jitterStep * 19L + k * 13L) > 0.25F)
            {
                chars[pos] = garbledChar(jitterStep, pos + 90);
                colors[pos] = COLOR_RED;
                isGarbled[pos] = true;
            } else
            {
                isChineseCursed[pos] = isCursedChineseSlot(pos);
            }
        }
        return new Frame(chars, colors, isGarbled, isChineseCursed, flash ? 2.8F : 0.7F, flash, jitterStep);
    }

    private static final Component buildComponentFromFrame(Frame frame)
    {
        MutableComponent root = Component.literal(GLITCH_MARKER);
        for (int i = 0; i < frame.chars.length; i++)
        {
            int rgb = frame.colors[i] & 0x00FFFFFF;
            Style style = Style.EMPTY.withColor(TextColor.fromRgb(rgb));
            if (frame.isGarbled[i])
            {
                style = style.withObfuscated(Boolean.TRUE);
            }
            root.append(Component.literal(String.valueOf(frame.chars[i])).setStyle(style));
        }
        return root;
    }

    static final Component buildDynamicNameComponent()
    {
        ensureWorkerStarted();
        Component cached = liveNameComponent;
        return cached != null ? cached : buildComponentFromFrame(getLiveNameFrame());
    }
}
