package net.minecraft.alice.injector.patcher;

import net.minecraft.alice.Platform;
import net.minecraft.alice.log.Logger;
import net.minecraft.alice.util.BytecodeUtil;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.function.Function;

public final class LinuxDebuggerLocalWorkerThreadPatcher {

    public static final byte[] patch(byte[] data, String name) {
        Logger.info(Logger.MAIN, "Patching " + name + ".");
        return BytecodeUtil.patchClass(data, new Function<ClassWriter, ClassVisitor>() {
            @Override
            public final ClassVisitor apply(ClassWriter cw) {
                return new ClassVisitor(Platform.ASM_LEVEL, cw) {
                    @Override
                    public final MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                        switch (name) {
                            case "run": {
                                MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitInsn(Opcodes.RETURN);
                                mv.visitMaxs(0, 1);
                                mv.visitEnd();
                                return null;
                            }
                            case "execute": {
                                MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitVarInsn(Opcodes.ALOAD, 1);
                                mv.visitInsn(Opcodes.DUP);
                                mv.visitVarInsn(Opcodes.ALOAD, 0);
                                mv.visitFieldInsn(Opcodes.GETFIELD, "sun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal$LinuxDebuggerLocalWorkerThread", "debugger", "Lsun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal;");
                                mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "sun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal$WorkerThreadTask", "doit", "(Lsun/jvm/hotspot/debugger/linux/LinuxDebuggerLocal;)V", true);
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(3, 2);
                                mv.visitEnd();
                                return null;
                            }
                        }
                        return super.visitMethod(access, name, descriptor, signature, exceptions);
                    }
                };
            }
        });
    }
}
