package net.minecraft.lessiertranscen;

import javax.swing.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.util.Scanner;

public final class ProcessUtil {
    private static final void pause() {
        Scanner scanner = new Scanner(System.in);
        System.out.println("pause");
        while (scanner.hasNextLine()) {
            scanner.nextLine();
        }
        scanner.close();
    }

    private static final void guiPause() {
        JOptionPane.showMessageDialog(null, "Test paused. Click OK to continue.");
    }

    static final int getPID() {
        String name = ManagementFactory.getRuntimeMXBean().getName();
        String pid = name.split("@")[0];
        return Integer.parseInt(pid);
    }

    private static final MethodHandle halt0;
    private static final MethodHandle beforeHalt;
    private static final MethodHandle runHooks;

    static {
        try {
            Class<?> shutdown = Class.forName("java.lang.Shutdown");
            halt0 = ReflectionUtil.findStatic(shutdown, "halt0", MethodType.methodType(void.class, int.class));
            beforeHalt = ReflectionUtil.findStatic(shutdown, "beforeHalt", MethodType.methodType(void.class));
            runHooks = ReflectionUtil.findStatic(shutdown, "runHooks", MethodType.methodType(void.class));
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(e);
        }
    }

    private static final void exit(int status) {
        try {
            if (status == 0) {
                beforeHalt.invoke();
                runHooks.invoke();
            }
            halt0.invoke(status);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
}
