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
    private static final AtomicBoolean WATCHDOG_STARTED = new AtomicBoolean();
    private static volatile Thread writerThread;
    private static volatile Path logPath;
    private static PrintWriter writer;
    private static volatile Thread serverThreadRef;
    private static volatile long lastServerHeartbeatNs;
    private static volatile Thread renderThreadRef;
    private static volatile long lastRenderHeartbeatNs;
    private static volatile long lastServerDumpNs;
    private static volatile long lastRenderDumpNs;
    private static volatile long lastServerHbSeenNs;
    private static volatile long lastRenderHbSeenNs;
    private static volatile int serverConsecutiveStalls;
    private static volatile int renderConsecutiveStalls;
    static volatile java.util.function.BooleanSupplier serverPausedProbe;
    static volatile Thread modmainBootstrapThread;

    private boot_TranscenLog() {}

    static final void heartbeatServer()
    {
        serverThreadRef = Thread.currentThread();
        lastServerHeartbeatNs = System.nanoTime();
        ensureWatchdogStarted();
    }

    static final void heartbeatRender()
    {
        renderThreadRef = Thread.currentThread();
        lastRenderHeartbeatNs = System.nanoTime();
        ensureWatchdogStarted();
    }

    private static final boolean isServerPausedSafe()
    {
        java.util.function.BooleanSupplier probe = serverPausedProbe;
        if (probe == null) return false;
        try
        {
            return probe.getAsBoolean();
        } catch (Throwable ignored)
        {
            return false;
        }
    }

    private static final boolean isActivelyStalledState(Thread.State state)
    {
        return state == Thread.State.RUNNABLE || state == Thread.State.BLOCKED;
    }

    private static final long stallCooldownNs(int consecutive)
    {
        if (consecutive <= 0) return 1_000_000_000L;
        if (consecutive == 1) return 3_000_000_000L;
        return 10_000_000_000L;
    }

    private static final void ensureWatchdogStarted()
    {
        if (!WATCHDOG_STARTED.compareAndSet(false, true)) return;
        Thread wd = new Thread(new Runnable()
        {
            @Override
            public final void run()
            {
                while (true)
                {
                    try
                    {
                        Thread.sleep(250L);
                        long now = System.nanoTime();
                        Thread st = serverThreadRef;
                        long stLast = lastServerHeartbeatNs;
                        if (st != null && st.isAlive() && stLast != 0L)
                        {
                            if (stLast != lastServerHbSeenNs)
                            {
                                lastServerHbSeenNs = stLast;
                                serverConsecutiveStalls = 0;
                            }
                            long stallMs = (now - stLast) / 1_000_000L;
                            if (stallMs >= 500L
                                    && !isServerPausedSafe()
                                    && isActivelyStalledState(st.getState())
                                    && (now - lastServerDumpNs) >= stallCooldownNs(serverConsecutiveStalls))
                            {
                                Thread.sleep(10L);
                                if (lastServerHeartbeatNs == stLast
                                        && !isServerPausedSafe()
                                        && isActivelyStalledState(st.getState()))
                                {
                                    lastServerDumpNs = System.nanoTime();
                                    serverConsecutiveStalls++;
                                    dumpThreadStall("STALL_SERVER", st, (lastServerDumpNs - stLast) / 1_000_000L);
                                }
                            }
                        }
                        Thread rt = renderThreadRef;
                        long rtLast = lastRenderHeartbeatNs;
                        if (rt != null && rt.isAlive() && rtLast != 0L)
                        {
                            if (rtLast != lastRenderHbSeenNs)
                            {
                                lastRenderHbSeenNs = rtLast;
                                renderConsecutiveStalls = 0;
                            }
                            now = System.nanoTime();
                            long stallMs = (now - rtLast) / 1_000_000L;
                            if (stallMs >= 500L
                                    && isActivelyStalledState(rt.getState())
                                    && (now - lastRenderDumpNs) >= stallCooldownNs(renderConsecutiveStalls))
                            {
                                Thread.sleep(10L);
                                if (lastRenderHeartbeatNs == rtLast
                                        && isActivelyStalledState(rt.getState()))
                                {
                                    lastRenderDumpNs = System.nanoTime();
                                    renderConsecutiveStalls++;
                                    dumpThreadStall("STALL_RENDER", rt, (lastRenderDumpNs - rtLast) / 1_000_000L);
                                }
                            }
                        }
                    } catch (InterruptedException interrupted)
                    {
                        Thread.interrupted();
                    } catch (Throwable ignored)
                    {
                    }
                }
            }
        }, "lt-stall-watch");
        wd.setDaemon(true);
        wd.setPriority(Thread.NORM_PRIORITY);
        wd.start();
    }

    private static final void dumpThreadStall(String kind, Thread target, long stallMs)
    {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("thread=").append(target.getName())
                .append(" state=").append(target.getState())
                .append(" stallMs=").append(stallMs);
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) >>> 20;
        long maxMb = rt.maxMemory() >>> 20;
        sb.append(" heapMB=").append(usedMb).append('/').append(maxMb);
        // Single-thread JDK 17 handshake (never Thread.getAllStackTraces() which causes global STW VM_ThreadDump).
        StackTraceElement[] trace = target.getStackTrace();
        for (int i = 0; i < trace.length && i < 40; i++)
        {
            sb.append("\n\tat ").append(trace[i]);
        }
        Thread peer = (target == serverThreadRef) ? renderThreadRef : serverThreadRef;
        if (peer != null && peer != target && peer.isAlive() && peer.getState() == Thread.State.RUNNABLE)
        {
            StackTraceElement[] ot = peer.getStackTrace();
            if (ot != null && ot.length > 0)
            {
                sb.append("\n  [co-running ").append(peer.getName()).append(']');
                for (int i = 0; i < ot.length && i < 12; i++)
                {
                    sb.append("\n    at ").append(ot[i]);
                }
            }
        }
        log(kind, sb.toString(), null);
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
                while (true)
                {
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
        if (failure == null) return;
        log("SWALLOWED_EXCEPTION", "at=" + location + " ex=" + failure.getClass().getName() + ": " + failure.getMessage(), failure);
    }

    public static final void swallowed(String location, String context, Throwable failure)
    {
        if (failure == null) return;
        log("SWALLOWED_EXCEPTION", "at=" + location + " ctx=" + context + " ex=" + failure.getClass().getName() + ": " + failure.getMessage(), failure);
    }
}
