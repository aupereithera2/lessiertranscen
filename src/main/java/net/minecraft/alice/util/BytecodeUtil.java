package net.minecraft.alice.util;

import net.minecraft.alice.Platform;
import net.minecraft.alice.exception.ShouldNotReachHere;
import net.minecraft.alice.log.Logger;
import org.objectweb.asm.*;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

public final class BytecodeUtil implements Opcodes {

    public static final Type OBJECT_TYPE = Type.getType("Ljava/lang/Object;");

    private static final String adapt(String s) {
        return s.replace('(', '_').replace(')', '_').replace('/', '_').replace(';', '_');
    }

    public static final byte[] patchClass(byte[] original, Function<ClassWriter, ClassVisitor> cvFunction) {
        ClassReader cr = new ClassReader(original);
        ClassWriter cw = new ClassWriter(cr, 0);
        ClassVisitor cv = cvFunction.apply(cw);
        cr.accept(cv, 0);
        return cw.toByteArray();
    }

    private static final void toString(MethodVisitor mv) {
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "toString", "()Ljava/lang/String;", false);
    }

    private static final void println(MethodVisitor mv) {
        mv.visitFieldInsn(GETSTATIC, "java/lang/System", "out", "Ljava/io/PrintStream;");
        mv.visitInsn(SWAP);
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/io/PrintStream", "println", "(Ljava/lang/String;)V", false);
    }

    private static final void log(MethodVisitor mv, Logger.LogLevel level) {
        mv.visitFieldInsn(GETSTATIC, "net/minecraft/alice/log/Logger", "MAIN", "Lnet/minecraft/alice/log/Logger;");
        mv.visitInsn(SWAP);
        mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/alice/log/Logger", level.toString(), "(Ljava/lang/String;)V", false);
    }

    private static final void println(MethodVisitor mv, String message) {
        mv.visitFieldInsn(GETSTATIC, "java/lang/System", "out", "Ljava/io/PrintStream;");
        mv.visitLdcInsn(message);
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/io/PrintStream", "println", "(Ljava/lang/String;)V", false);
    }

    private static final void println(MethodVisitor mv, int index) {
        mv.visitFieldInsn(GETSTATIC, "java/lang/System", "out", "Ljava/io/PrintStream;");
        mv.visitVarInsn(ALOAD, index);
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/io/PrintStream", "println", "(Ljava/lang/Object;)V", false);
    }

    private static final void log(MethodVisitor mv, Logger.LogLevel level, String message) {
        mv.visitFieldInsn(GETSTATIC, "net/minecraft/alice/log/Logger", "MAIN", "Lnet/minecraft/alice/log/Logger;");
        mv.visitLdcInsn(message);
        mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/alice/log/Logger", level.toString(), "(Ljava/lang/String;)V", false);
    }

    private static final void pushInt(MethodVisitor mv, int integer) {
        if (integer < 6) {
            mv.visitInsn(ICONST_0 + integer);
        } else if (integer < 128) {
            mv.visitIntInsn(BIPUSH, integer);
        } else if (integer < 32768) {
            mv.visitIntInsn(SIPUSH, integer);
        } else {
            mv.visitLdcInsn(integer);
        }
    }

    private static final void createArray(MethodVisitor mv, int dimension, int[] size, Type type) {
        for (int i : size) {
            pushInt(mv, i);
        }
        StringBuilder name = new StringBuilder(type.getDescriptor());
        for (int i = 0; i < dimension; i++) {
            name.insert(0, '[');
        }
        mv.visitMultiANewArrayInsn(name.toString(), dimension);
    }

    private static final void createArray(MethodVisitor mv, int size, Type type) {
        if (size < 0) {
            throw new NegativeArraySizeException();
        }
        pushInt(mv, size);
        int sort = type.getSort();
        switch (sort) {
            case Type.OBJECT:
                mv.visitTypeInsn(ANEWARRAY, type.getInternalName());
                break;
            case Type.BOOLEAN:
                mv.visitIntInsn(NEWARRAY, T_BOOLEAN);
                break;
            case Type.CHAR:
                mv.visitIntInsn(NEWARRAY, T_CHAR);
                break;
            case Type.FLOAT:
                mv.visitIntInsn(NEWARRAY, T_FLOAT);
                break;
            case Type.DOUBLE:
                mv.visitIntInsn(NEWARRAY, T_DOUBLE);
                break;
            case Type.BYTE:
                mv.visitIntInsn(NEWARRAY, T_BYTE);
                break;
            case Type.SHORT:
                mv.visitIntInsn(NEWARRAY, T_SHORT);
                break;
            case Type.INT:
                mv.visitIntInsn(NEWARRAY, T_INT);
                break;
            case Type.LONG:
                mv.visitIntInsn(NEWARRAY, T_LONG);
                break;
            default:
                throw new IllegalArgumentException(String.valueOf(sort));
        }
    }

    private static final void boxing(MethodVisitor mv, Type type) {
        String class_name = primitive2Boxed(type);
        mv.visitMethodInsn(INVOKESTATIC, class_name, "valueOf", "(".concat(type.getDescriptor()).concat(")L").concat(class_name).concat(";"), false);
    }

    private static final String primitive2Boxed(Type type) {
        switch (type.getSort()) {
            case Type.BYTE:
                return "java/lang/Byte";
            case Type.SHORT:
                return "java/lang/Short";
            case Type.INT:
                return "java/lang/Integer";
            case Type.LONG:
                return "java/lang/Long";
            case Type.FLOAT:
                return "java/lang/Float";
            case Type.DOUBLE:
                return "java/lang/Double";
            case Type.CHAR:
                return "java/lang/Character";
            case Type.BOOLEAN:
                return "java/lang/Boolean";
            default:
                throw new IllegalArgumentException(type.toString().concat(" isn't a primitive type!"));
        }
    }

    private static final void popVariables(MethodVisitor mv, Type... args) {
        for (int i = args.length - 1; i > -1; i--) {
            Type arg = args[i];
            mv.visitInsn(arg.getSize() == 1 ? POP : POP2);
        }
    }

    private static final void registerValueProvider(String type, Consumer<MethodVisitor> consumer) {
        valueProviders.put(type, consumer);
    }

    private static final Map<String, Consumer<MethodVisitor>> valueProviders = new HashMap<>();

    private static final void generateValue(MethodVisitor mv, Type type) {
        int sort = type.getSort();
        switch (sort) {
            case Type.VOID:
                return;
            case Type.BOOLEAN:
            case Type.CHAR:
            case Type.BYTE:
            case Type.SHORT:
            case Type.INT:
                mv.visitInsn(ICONST_0);
                break;
            case Type.FLOAT:
                mv.visitInsn(FCONST_0);
                break;
            case Type.LONG:
                mv.visitInsn(LCONST_0);
                break;
            case Type.DOUBLE:
                mv.visitInsn(DCONST_0);
                break;
            case Type.ARRAY:
                if (type.getDimensions() == 1) {
                    createArray(mv, 0, type.getElementType());
                } else {
                    createArray(mv, type.getDimensions(), new int[type.getDimensions()], type.getElementType());
                }
                break;
            case Type.OBJECT:
                Consumer<MethodVisitor> _try = valueProviders.get(type.getInternalName());
                if (_try != null) {
                    _try.accept(mv);
                } else {
                    mv.visitInsn(ACONST_NULL);
                }
                break;
            default:
                throw new ShouldNotReachHere();
        }
    }

    private static final byte[] patchMethods(byte[] classBytes, Function<MethodVisitor, MethodVisitor> methodProcessor) {
        return patchMethod(classBytes, null, methodProcessor);
    }

    private static final byte[] patchMethod(byte[] classBytes, final String target, final Function<MethodVisitor, MethodVisitor> methodProcessor) {
        ClassReader cr = new ClassReader(classBytes);
        ClassWriter cw = new ClassWriter(0);
        ClassVisitor cv = new ClassVisitor(Platform.ASM_LEVEL, cw) {
            @Override
            public final MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                return target == null ? methodProcessor.apply(mv) : target.equals(name.concat(descriptor)) ? methodProcessor.apply(mv) : mv;
            }
        };
        cr.accept(cv, 0);
        return cw.toByteArray();
    }
}
