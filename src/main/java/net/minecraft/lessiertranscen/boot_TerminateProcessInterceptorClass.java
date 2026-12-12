package net.minecraft.lessiertranscen;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class boot_TerminateProcessInterceptorClass
{
    private static final boolean DEBUG = Boolean.getBoolean("lessiertranscen.debug");
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final Process DUMMY_PROCESS = new boot_NoCreateProcess();
    private static final AtomicInteger EXIT_DENIALS = new AtomicInteger();
    private static final AtomicInteger PROC_DENIALS = new AtomicInteger();
    public static volatile boolean allReturnActive;
    private static volatile java.util.function.BooleanSupplier allReturnGate;
    private static final ThreadLocal<Boolean> ALL_RETURN_IN_GATE = new ThreadLocal<Boolean>();

    private boot_TerminateProcessInterceptorClass()
    {}

    public static final void setAllReturnActive(boolean active)
    {
        allReturnActive = active;
    }

    public static final void setAllReturnGate(java.util.function.BooleanSupplier gate)
    {
        allReturnGate = gate;
    }

    public static final boolean allReturnBlocked()
    {
        if (!allReturnActive)
        {
            return false;
        }
        if (Boolean.TRUE.equals(ALL_RETURN_IN_GATE.get()))
        {
            return false;
        }
        ALL_RETURN_IN_GATE.set(Boolean.TRUE);
        try
        {
            java.util.function.BooleanSupplier gate = allReturnGate;
            return gate == null || gate.getAsBoolean();
        } finally
        {
            ALL_RETURN_IN_GATE.set(Boolean.FALSE);
        }
    }

    public static final void warm()
    {
        findInitiator();
        DUMMY_PROCESS.isAlive();
    }

    public static final boolean allowExit(int status)
    {
        try
        {
            Class<?> initiator = findInitiator();
            if (initiator == null || isTrustedExitOrigin(initiator.getName()))
            {
                return true;
            }
            if (DEBUG && EXIT_DENIALS.getAndIncrement() < 32)
            {
            }
            return false;
        } catch (Throwable ignored)
        {
            return true;
        }
    }

    public static final boolean allowThreadControl()
    {
        try
        {
            Class<?> initiator = findInitiator();
            if (initiator == null || isTrustedExitOrigin(initiator.getName()))
            {
                return true;
            }
            if (DEBUG && EXIT_DENIALS.getAndIncrement() < 32)
            {
            }
            return false;
        } catch (Throwable ignored)
        {
            return true;
        }
    }

    public static final boolean allowProcess()
    {
        try
        {
            Class<?> initiator = findInitiator();
            if (initiator == null || isTrustedProcessOrigin(initiator.getName()))
            {
                return true;
            }
            if (DEBUG && PROC_DENIALS.getAndIncrement() < 32)
            {
            }
            return false;
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    public static final Process interceptProcess(Object commandSource)
    {
        try
        {
            Class<?> initiator = findInitiator();
            if (initiator == null || isTrustedProcessOrigin(initiator.getName()))
            {
                return null;
            }
            if (DEBUG && PROC_DENIALS.getAndIncrement() < 32)
            {
                Object cmd = commandSource;
                if (commandSource instanceof ProcessBuilder)
                {
                    ProcessBuilder processBuilder = (ProcessBuilder) commandSource;
                    try
                    { cmd = processBuilder.command(); } catch (Throwable ignored)
                    {}
                } else if (commandSource instanceof String[])
                {
                    String[] commandArgs = (String[]) commandSource;
                    cmd = List.of(commandArgs);
                }
            }
            return DUMMY_PROCESS;
        } catch (Throwable ignored)
        {
            return null;
        }
    }

    private static final Class<?> findInitiator()
    {
        final Class<?>[] found = new Class<?>[1];
        WALKER.forEach(new boot_CallStackResearcherClass(found));
        return found[0];
    }

    static final boolean isJdkFrame(String name)
    {
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("sun.")
                || name.startsWith("com.sun.")
                || name.startsWith("net.minecraft.lessiertranscen.boot_");
    }

    private static final boolean isTrustedExitOrigin(String name)
    {
        return name.startsWith("net.minecraft.")
                || name.startsWith("com.mojang.")
                || name.startsWith("net.minecraftforge.")
                || name.startsWith("cpw.mods.")
                || name.startsWith("org.lwjgl.")
                || name.startsWith("org.gradle.")
                || name.startsWith("worker.org.gradle.")
                || name.startsWith("net.minecraft.lessiertranscen.");
    }

    private static final boolean isTrustedProcessOrigin(String name)
    {
        return isTrustedExitOrigin(name) || name.startsWith("oshi.");
    }
}
