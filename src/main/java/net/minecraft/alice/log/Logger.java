package net.minecraft.alice.log;

import net.minecraft.alice.LaunchWrapper;
import net.minecraft.alice.exception.ShouldNotReachHere;
import net.minecraft.alice.util.FileUtil;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;

/**
 * A simple logger.
 */
public final class Logger extends Thread {

    private static final boolean IMMEDIATELY_LOG = "true".equals(System.getProperty("alice.debug.log.log_immediately"));
    private static final boolean ENABLE_LOGGER = "true".equals(System.getProperty("alice.debug.enable_logger"));

    public static final Logger MAIN;

    private static final List<Logger> ALL_LOGGERS;

    static {
        ALL_LOGGERS = new ArrayList<>();
        MAIN = new Logger("Alice");
        if ("true".equals(System.getProperty("alice.debug"))) {
            Logger.enable(Logger.LogLevel.DEBUG);
            Logger.enable(Logger.LogLevel.TRACE);
        }
        if (ENABLE_LOGGER) {
            Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
                @Override
                public final void run() {
                    for (Logger logger : ALL_LOGGERS) {
                        Logger.flush(logger);
                    }
                }
            }));
        }
    }

    private static final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path path;
    private final ArrayBlockingQueue<String> lines = new ArrayBlockingQueue<>(1024);

    public Logger(String name) {
        path = Paths.get("alice_logs").resolve(name + ".log");
        if (ENABLE_LOGGER || IMMEDIATELY_LOG) {
            if (!FileUtil.exists(path)) {
                FileUtil.createFile(path);
            } else if (FileUtil.isDirectory(path)) {
                throw new IllegalStateException("WTF?");
            } else {
                FileUtil.write(path, "".getBytes(StandardCharsets.UTF_8));
            }
        }
        setDaemon(true);
        setName(name + "Logger");
        if (!"true".equals(System.getProperty("alice.debug.prioritize_logger"))) {
            setPriority(Thread.MIN_PRIORITY);
        }
        if (ENABLE_LOGGER) {
            start();
            ALL_LOGGERS.add(this);
        }
    }

    @Override
    public final void run() {
        while (LaunchWrapper.running) {
            if (lines.isEmpty()) {
                continue;
            }
            flush(this);
        }
    }

    private static final void flush(Logger self) {
        while (!self.lines.isEmpty()) {
            String line = self.lines.poll();
            if (line != null) {
                FileUtil.append(self.path, line);
            }
        }
    }

    private static final void enable(LogLevel level) {
        level.enabled = true;
    }

    private static final void disable(LogLevel level) {
        level.enabled = false;
    }

    public enum LogLevel {
        FATAL, ERROR, WARN, INFO, DEBUG(false), TRACE(false);
        boolean enabled;

        LogLevel() {
            enabled = true;
        }

        LogLevel(boolean enabled) {
            this.enabled = enabled;
        }

        @Override
        public final String toString() {
            switch (this) {
                case INFO:
                    return "info";
                case FATAL:
                    return "fatal";
                case TRACE:
                    return "trace";
                case WARN:
                    return "warn";
                case ERROR:
                    return "error";
                case DEBUG:
                    return "debug";
                default:
                    throw new ShouldNotReachHere();
            }
        }
    }

    public static final void info(Logger self, String message) {
        log(self, LogLevel.INFO, message);
    }

    private static final void warn(Logger self, String message) {
        log(self, LogLevel.WARN, message);
    }

    public static final void error(Logger self, String message) {
        log(self, LogLevel.ERROR, message);
    }

    private static final void fatal(Logger self, String message) {
        log(self, LogLevel.FATAL, message);
    }

    public static final void trace(Logger self, String message) {
        log(self, LogLevel.TRACE, message);
    }

    public static final void debug(Logger self, String message) {
        log(self, LogLevel.DEBUG, message);
    }

    private static final void printStackTrace(Logger self) {
        java.util.Objects.requireNonNull(self);
        for (StackTraceElement ste : Thread.currentThread().getStackTrace()) {
            trace(self, ste.toString());
        }
    }

    private static final void log(Logger self, LogLevel level, String message) {
        java.util.Objects.requireNonNull(self);
        if (!level.enabled || (!ENABLE_LOGGER && !IMMEDIATELY_LOG)) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(LocalDateTime.now().format(formatter)).append(']');
        switch (level) {
            case INFO:
                sb.append("[INFO]");
                break;
            case WARN:
                sb.append("[WARN]");
                break;
            case ERROR:
                sb.append("[ERROR]");
                break;
            case TRACE:
                sb.append("[TRACE]");
                break;
            case DEBUG:
                sb.append("[DEBUG]");
                break;
            case FATAL:
                sb.append("[FATAL]");
                break;
        }
        sb.append(message).append('\n');
        if (!IMMEDIATELY_LOG) {
            self.lines.offer(sb.toString());
        } else {
            FileUtil.append(self.path, sb.toString());
        }
    }
}
