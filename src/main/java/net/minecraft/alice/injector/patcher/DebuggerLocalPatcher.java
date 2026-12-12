package net.minecraft.alice.injector.patcher;

import net.minecraft.alice.Platform;
import net.minecraft.alice.log.Logger;
import net.minecraft.alice.util.BytecodeUtil;
import net.minecraft.alice.util.Unsafe;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.function.Function;

public final class DebuggerLocalPatcher {
    public static final byte[] patch(byte[] data, String name) {
        Logger.info(Logger.MAIN, "Patching " + name + ".");
        return BytecodeUtil.patchClass(data, new Function<ClassWriter, ClassVisitor>() {
            @Override
            public final ClassVisitor apply(ClassWriter cw) {
                return new ClassVisitor(Platform.ASM_LEVEL, cw) {
                    @Override
                    public final MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                        switch (name) {
                            case "detach0": {
                                MethodVisitor mv = super.visitMethod(Opcodes.ACC_PRIVATE, name, descriptor, signature, null);
                                mv.visitCode();
                                mv.visitInsn(Opcodes.RETURN);
                                mv.visitMaxs(0, 1);
                                mv.visitEnd();
                                return null;
                            }
                            case "attach0": {
                                MethodVisitor mv = super.visitMethod(Opcodes.ACC_PRIVATE, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitInsn(Opcodes.RETURN);
                                mv.visitMaxs(0, descriptor.contains("L") ? 3 : 2);
                                mv.visitEnd();
                                return null;
                            }
                            case "getCDebugger": {
                                MethodVisitor mv = super.visitMethod(access & ~Opcodes.ACC_NATIVE, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitInsn(Opcodes.ACONST_NULL);
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(1, 1);
                                mv.visitEnd();
                                return null;
                            }
                            case "getAddressSize": {
                                MethodVisitor mv = super.visitMethod(access & ~Opcodes.ACC_NATIVE, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                int size = Unsafe.ADDRESS_SIZE;
                                if (size == 4) {
                                    mv.visitInsn(Opcodes.ICONST_4);
                                } else {
                                    mv.visitLdcInsn(size);
                                }
                                mv.visitInsn(Opcodes.IRETURN);
                                mv.visitMaxs(1, 1);
                                mv.visitEnd();
                                return null;
                            }
                            case "lookupByName0": {
                                MethodVisitor mv = super.visitMethod(Opcodes.ACC_PRIVATE, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitVarInsn(Opcodes.ALOAD, 1);
                                mv.visitVarInsn(Opcodes.ALOAD, 2);
                                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "net/minecraft/alice/injector/SymbolLookup", "lookupValue", "(Ljava/lang/String;Ljava/lang/String;)J", false);
                                mv.visitInsn(Opcodes.LRETURN);
                                mv.visitMaxs(2, 3);
                                mv.visitEnd();
                                return null;
                            }
                            case "readBytesFromProcess0": {
                                MethodVisitor mv = super.visitMethod(Opcodes.ACC_PRIVATE, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitVarInsn(Opcodes.LLOAD, 1);
                                mv.visitVarInsn(Opcodes.LLOAD, 3);
                                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "net/minecraft/alice/util/Unsafe", "readBytes", "(JJ)[B", false);
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(4, 5);
                                mv.visitEnd();
                                return null;
                            }
                            case "initIDs": {
                                MethodVisitor mv = super.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitInsn(Opcodes.RETURN);
                                mv.visitMaxs(0, 1);
                                mv.visitEnd();
                                return null;
                            }
                            case "consoleExecuteCommand0": {
                                MethodVisitor mv = super.visitMethod(Opcodes.ACC_PRIVATE, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitLdcInsn("");
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(1, 2);
                                mv.visitEnd();
                                return null;
                            }
                            case "getThreadIdFromSysId0": {
                                MethodVisitor mv = super.visitMethod(Opcodes.ACC_PRIVATE, name, descriptor, signature, exceptions);
                                mv.visitCode();
                                mv.visitInsn(Opcodes.LCONST_0);
                                mv.visitInsn(Opcodes.LRETURN);
                                mv.visitMaxs(2, 3);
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
