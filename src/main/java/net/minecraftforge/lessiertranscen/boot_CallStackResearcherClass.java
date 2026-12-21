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
        Class<?> cls = frame.getDeclaringClass();
        if (cls == null)
        {
            return;
        }
        if (out[0] == null && !boot_TerminateProcessInterceptorClass.isJdkFrame(cls))
        {
            out[0] = cls;
        }
        if (out.length > 1 && out[1] == null && boot_TerminateProcessInterceptorClass.isForeignFrame(cls))
        {
            out[1] = cls;
        }
    }
}
