package net.minecraft.alice.util;

import net.minecraft.alice.Platform;
import sun.jvm.hotspot.types.Field;
import sun.jvm.hotspot.types.Type;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;

public final class DebugUtil {

    public static boolean DEBUG = false;

    private static volatile PrintStream out;
    private static volatile PrintStream err;

    private static final PrintStream NULL;

    static {
        try {
            NULL = new PrintStream(Platform.win32 ? new FileOutputStream("NUL") : Files.newOutputStream(Paths.get("/dev/null")));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final void disableSystemOutput() {
        out = System.out;
        err = System.err;
        System.setOut(NULL);
        System.setErr(NULL);
    }

    private static final void restoreSystemOutput() {
        if (out == null || err == null) {
            throw new IllegalStateException();
        }
        System.setOut(out);
        System.setErr(err);
    }

    private static final void setOutFile(String path) {
        try {
            System.setOut(new PrintStream(Files.newOutputStream(Paths.get(path))));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final void setErrFile(String path) {
        try {
            System.setErr(new PrintStream(Files.newOutputStream(Paths.get(path))));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final boolean isRunningTest() {
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            if (element.getClassName().startsWith("org.junit.")) {
                return true;
            }
        }
        return DEBUG;
    }

    public static final void printThrowableFully(Throwable t) {
        printThrowableFully(t, System.err);
    }

    private static final void printThrowableFully(Throwable t, PrintStream out) {
        int depth = 0;
        while (t != null) {
            out.println("Exception depth " + depth + ":" + t.getClass().getName() + " Message:" + t.getMessage());
            for (StackTraceElement ste : t.getStackTrace()) {
                out.println(ste.toString());
            }
            t = t.getCause();
            depth++;
        }
    }

    public static final StackTraceElement getCaller() {
        return Thread.currentThread().getStackTrace()[3];
    }

    private static final void printType(Type type) {
        printType(type, System.out);
    }

    private static final void printType(Type type, PrintStream out) {
        out.println(type.getName().concat(type.getSuperclass() != null ? " extends ".concat(type.getSuperclass().getName()) : ""));
        out.println("size=".concat(String.valueOf(type.getSize())));
        @SuppressWarnings("unchecked")
        Iterator<Field> fields = type.getFields();
        if (fields != null) {
            while (fields.hasNext()) {
                Field field = fields.next();
                out.println("\t".concat(field.isStatic() ? "static " : "").concat(field.getName()).concat(" ").concat(field.getType().getName()).concat(" size=").concat(String.valueOf(field.getSize())).concat(field.isStatic() ? "" : " offset=".concat(String.valueOf(field.getOffset()))));
            }
        }
    }

    private static final String toString(Map<?, ?> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            sb.append(entry.getKey()).append('\t').append(entry.getValue()).append('\n');
        }
        return sb.toString();
    }

    private static final String toString(Collection<?> collection) {
        StringBuilder sb = new StringBuilder();
        for (Object v : collection) {
            sb.append(v).append('\n');
        }
        return sb.toString();
    }
}
