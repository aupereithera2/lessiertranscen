package net.minecraftforge.lessiertranscen;

import java.util.function.Consumer;

/** Separate flat consumer class (zero lambdas/inner classes) for bootstrap-safe StackWalker scans. */
public final class boot_CallStackResearcherClass implements Consumer<StackWalker.StackFrame>
{
    private final Class<?>[] out;

    public boot_CallStackResearcherClass(Class<?>[] out)
    {
        this.out = out;
    }

    @Override
    public final void accept(StackWalker.StackFrame frame)
    {
        if (out[0] != null)
        {
            return;
        }
        Class<?> cls = frame.getDeclaringClass();
        if (cls != null && !boot_TerminateProcessInterceptorClass.isJdkFrame(cls.getName()))
        {
            out[0] = cls;
        }
    }
}
