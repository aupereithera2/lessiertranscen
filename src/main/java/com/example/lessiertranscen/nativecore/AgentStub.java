package com.example.lessiertranscen.nativecore;

import java.lang.instrument.Instrumentation;

/** The only class in the generated agent jar: the system loader sees neither the mod nor ASM. */
public final class AgentStub {
   private static final String TARGET = "com.example.lessiertranscen.nativecore.HealthClampAgent";

   private AgentStub() {
   }

   public static void premain(String arguments, Instrumentation instrumentation) {
      handOver(instrumentation);
   }

   public static void agentmain(String arguments, Instrumentation instrumentation) {
      handOver(instrumentation);
   }

   private static void handOver(Instrumentation instrumentation) {
      if (instrumentation == null) {
         return;
      }
      for (Class<?> type : instrumentation.getAllLoadedClasses()) {
         if (!TARGET.equals(type.getName())) {
            continue;
         }
         try {
            type.getMethod("agentCall", String.class, Instrumentation.class)
                  .invoke(null, "", instrumentation);
         } catch (Throwable ignored) {
            // no agent: the mixin and the call-site plugin still apply
         }
         return;
      }
   }
}
