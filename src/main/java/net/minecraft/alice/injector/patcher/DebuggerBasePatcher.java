package net.minecraft.alice.injector.patcher;

import net.minecraft.alice.Platform;
import net.minecraft.alice.util.BytecodeUtil;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.function.Function;

public final class DebuggerBasePatcher implements Opcodes {
    public static final byte[] transform(byte[] classBytes) {
        return BytecodeUtil.patchClass(classBytes, new Function<ClassWriter, ClassVisitor>() {
            @Override
            public final ClassVisitor apply(ClassWriter cw) {
                return new ClassVisitor(Platform.ASM_LEVEL, cw) {
                    @Override
                    public final MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                        MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                        if ("initCache".equals(name)) {
                            mv.visitCode();
                            mv.visitInsn(RETURN);
                            mv.visitMaxs(0, 5);
                            mv.visitEnd();
                            return null;
                        }
                        return mv;
                    }
                };
            }
        });
    }
}
