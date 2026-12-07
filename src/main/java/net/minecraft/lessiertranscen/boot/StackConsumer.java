package net.minecraft.lessiertranscen.boot;

import java.util.function.Consumer;

/** Separate flat consumer class (zero lambdas/inner classes) for bootstrap-safe StackWalker scans. */
public final class StackConsumer implements Consumer<StackWalker.StackFrame> {
    private final Class<?>[] out;

    public StackConsumer(Class<?>[] out) {
        this.out = out;
    }

    @Override
    public final void accept(StackWalker.StackFrame frame) {
        if (out[0] != null) {
            return;
        }
        Class<?> cls = frame.getDeclaringClass();
        if (cls != null && !TranscenJvmGate.isJdkFrame(cls.getName())) {
            out[0] = cls;
        }
    }
}
