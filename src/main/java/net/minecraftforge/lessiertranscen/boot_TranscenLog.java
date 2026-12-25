package net.minecraftforge.lessiertranscen;

import java.io.BufferedWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

/**
 * Dedicated isolated log writer targeting {@code logs/lessiertranscen.log} exclusively.
 * Never writes to {@code latest.log}, {@code stdout}, or {@code stderr}.
 * Uncapped, full stack traces, asynchronous background writer thread so unlimited logging
 * never stalls the server/render threads with synchronous disk flushes.
 */
public final class boot_TranscenLog
{
    private record Entry(Instant time, String thread, String kind, String detail, Throwable failure) {}

    private static final ConcurrentLinkedQueue<Entry> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicBoolean STARTED = new AtomicBoolean();
    private static volatile Thread writerThread;
    private static volatile Path logPath;
    private static PrintWriter writer;
    static volatile java.util.function.BooleanSupplier serverPausedProbe;
    static volatile Thread modmainBootstrapThread;

    private boot_TranscenLog() {}

    static final void heartbeatServer()
    {
    }

    static final void heartbeatRender()
    {
    }

    static final void initPath(Path gameDir)
    {
        if (gameDir != null && logPath == null)
        {
            logPath = gameDir.resolve("logs/lessiertranscen.log").toAbsolutePath();
        }
    }

    private static final Path resolveLogPath()
    {
        Path existing = logPath;
        if (existing != null) return existing;
        Path gameDir = null;
        try
        {
            gameDir = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get();
        } catch (Throwable ignored)
        {
        }
        if (gameDir == null)
        {
            gameDir = Path.of(System.getProperty("user.dir", "."));
        }
        Path resolved = gameDir.resolve("logs/lessiertranscen.log").toAbsolutePath();
        logPath = resolved;
        return resolved;
    }

    private static final synchronized void writeEntry(Entry e)
    {
        try
        {
            if (writer == null)
            {
                Path out = resolveLogPath();
                Files.createDirectories(out.getParent());
                BufferedWriter bw = Files.newBufferedWriter(
                        out, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                writer = new PrintWriter(bw, false);
            }
            writer.println(e.time + " [" + e.thread + "] " + e.kind + " " + e.detail);
            if (e.failure != null)
            {
                e.failure.printStackTrace(writer);
            }
        } catch (Throwable ignored)
        {
        }
    }

    private static final synchronized void flushWriter()
    {
        try
        {
            if (writer != null) writer.flush();
        } catch (Throwable ignored)
        {
        }
    }

    private static final void drainAll()
    {
        boolean wrote = false;
        Entry e;
        while ((e = QUEUE.poll()) != null)
        {
            writeEntry(e);
            wrote = true;
        }
        if (wrote)
        {
            flushWriter();
        }
    }

    private static final void ensureWriterStarted()
    {
        if (!STARTED.compareAndSet(false, true)) return;
        Thread t = new Thread(new Runnable()
        {
            @Override
            public final void run()
            {
                boolean protectedSelf = false;
                while (true)
                {
                    if (!protectedSelf)
                    {
                        try
                        {
                            if (boot_AliceHotSpot.LAST_CTL_FN != 0L)
                            {
                                boot_AliceHotSpot.registerCurrentThreadProtected();
                                protectedSelf = true;
                            }
                        } catch (Throwable ignored)
                        {
                        }
                    }
                    drainAll();
                    if (QUEUE.isEmpty())
                    {
                        LockSupport.parkNanos(25_000_000L);
                    }
                }
            }
        }, "lt-log-writer");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        writerThread = t;
        t.start();
        try
        {
            Runtime.getRuntime().addShutdownHook(new Thread(new Runnable()
            {
                @Override
                public final void run()
                {
                    drainAll();
                }
            }, "lt-log-flush"));
        } catch (Throwable ignored)
        {
        }
    }

    public static final void log(String kind, String detail, Throwable failure)
    {
        try
        {
            ensureWriterStarted();
            QUEUE.add(new Entry(
                    Instant.now(),
                    Thread.currentThread().getName(),
                    kind != null ? kind : "LOG",
                    detail != null ? detail : "",
                    failure));
            Thread wt = writerThread;
            if (wt != null)
            {
                LockSupport.unpark(wt);
            }
        } catch (Throwable ignored)
        {
        }
    }

    public static final void swallowed(String location, Throwable failure)
    {
    }

    public static final void swallowed(String location, String context, Throwable failure)
    {
    }

    static final void traceBoot(String stage, boolean reset)
    {
    }

    static final void traceBootEx(String stage, Throwable failure)
    {
    }
}
