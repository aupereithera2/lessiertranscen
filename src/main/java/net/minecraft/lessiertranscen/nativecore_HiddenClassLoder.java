package net.minecraft.lessiertranscen;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.security.ProtectionDomain;

/**
 * Defines JVM hidden classes directly from our manual-mapped pure-C DLL via {@code jvm.dll!JVM_LookupDefineClass}
 * (zero Java Lookup/MethodHandle/JNA exposure), with tiered fallbacks to {@code ClassLoader.defineClass0},
 * {@code MethodHandles.Lookup.defineHiddenClass}, and {@code ClassLoader.defineClass1}.
 */
public final class nativecore_HiddenClassLoder
{
    private static final int FLAG_NESTMATE = 0x00000001;
    private static final int FLAG_HIDDEN   = 0x00000002;
    private static final int FLAG_STRONG   = 0x00000004;
    private static final int HIDDEN_FLAGS  = FLAG_HIDDEN | FLAG_STRONG | FLAG_NESTMATE;
    private static final int UNUSED_CP_TRAP_SENTINEL = 0x11451477;
    private static final String LIVE_SLOT_TOKEN = "__LT_LIVE_OBJ_SLOT__";
    private static final ThreadLocal<String> DEFINING_OWN_HIDDEN = new ThreadLocal<String>();

    static final boolean isDefiningOwnHidden(String internalName) {
        String active = DEFINING_OWN_HIDDEN.get();
        return active != null && active.equals(internalName);
    }

    private nativecore_HiddenClassLoder()
    {}

    private static final byte[] injectHiddenTrapSlots(byte[] raw)
    {
        if (raw == null || raw.length < 16)
        {
            return raw;
        }
        org.objectweb.asm.ClassReader cr = new org.objectweb.asm.ClassReader(raw);
        final org.objectweb.asm.ClassWriter cw = new org.objectweb.asm.ClassWriter(cr, 0);
        org.objectweb.asm.ClassVisitor cv = new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9, cw)
        {
            boolean hasGuard;

            @Override
            public final org.objectweb.asm.FieldVisitor visitField(int access, String name, String desc, String sig, Object val)
            {
                if ("__guard".equals(name))
                {
                    hasGuard = true;
                }
                return super.visitField(access, name, desc, sig, val);
            }

            @Override
            public final void visitEnd()
            {
                if (!hasGuard)
                {
                    org.objectweb.asm.FieldVisitor fv = super.visitField(
                            org.objectweb.asm.Opcodes.ACC_PRIVATE | org.objectweb.asm.Opcodes.ACC_STATIC,
                            "__guard",
                            "I",
                            null,
                            null);
                    if (fv != null)
                    {
                        fv.visitEnd();
                    }
                }
                cw.newConst(Integer.valueOf(UNUSED_CP_TRAP_SENTINEL));
                super.visitEnd();
            }
        };
        cr.accept(cv, 0);
        return cw.toByteArray();
    }

    private static final String readHotSpotSymbol(long rawSym)
    {
        long sym = rawSym & ~1L;
        if (!boot_AliceHotSpot.isPlausibleMetadataPtr(sym))
        {
            return "";
        }
        int len = boot_AliceHotSpot.UNSAFE.getShort(null, sym + boot_AliceHotSpot.Symbol_length_offset) & 0xFFFF;
        if (len <= 0 || len > 4096)
        {
            return "";
        }
        byte[] utf = boot_AliceHotSpot.readBytes(sym + boot_AliceHotSpot.Symbol_body_offset, len);
        return new String(utf, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static final int armHiddenClassTraps(Class<?> defined)
    {
        if (defined == null)
        {
            return 0;
        }
        int mask = 0;
        try
        {
            jdk.internal.misc.Unsafe u = boot_AliceHotSpot.UNSAFE;
            u.ensureClassInitialized(defined);
            long ik = boot_AliceHotSpot.getKlass(defined);
            if (!boot_AliceHotSpot.isPlausibleMetadataPtr(ik))
            {
                return 0;
            }
            long cp = u.getLong(null, ik + boot_AliceHotSpot.InstanceKlass_constants_offset);
            if (!boot_AliceHotSpot.isPlausibleMetadataPtr(cp))
            {
                return 0;
            }

            // Layer 1: ConstantPoolCache::_resolved_references live Object[] patch (G1/ZGC write-barrier safe).
            long cpCache = u.getLong(null, cp + boot_AliceHotSpot.ConstantPool_cache_offset);
            if (boot_AliceHotSpot.isPlausibleMetadataPtr(cpCache))
            {
                long rrHandle = u.getLong(null, cpCache + boot_AliceHotSpot.ConstantPoolCache_resolved_references_offset);
                if (rrHandle != 0L)
                {
                    Object rrObj = u.getUncompressedObject(rrHandle);
                    if (rrObj instanceof Object[])
                    {
                        Object[] refs = (Object[]) rrObj;
                        Object[] livePayload = new Object[]{ defined };
                        for (int i = 0; i < refs.length; i++)
                        {
                            Object cur = refs[i];
                            if (cur == LIVE_SLOT_TOKEN || LIVE_SLOT_TOKEN.equals(cur))
                            {
                                refs[i] = livePayload;
                                mask |= 1;
                            }
                        }
                    }
                }
            }

            // Layer 2: Poison unreferenced CONSTANT_Integer tag in ConstantPool::_tags (blocks RetransformClasses).
            long tags = u.getLong(null, cp + boot_AliceHotSpot.ConstantPool_tags_offset);
            int cpLen = u.getInt(null, cp + boot_AliceHotSpot.ConstantPool_length_offset);
            if (boot_AliceHotSpot.isPlausibleMetadataPtr(tags) && cpLen > 1 && cpLen < 65536)
            {
                for (int idx = cpLen - 1; idx >= 1; idx--)
                {
                    byte tag = u.getByte(null, tags + 4L + (long) idx);
                    if (tag == 3)
                    {
                        int val = u.getInt(null, cp + boot_AliceHotSpot.ConstantPool_SIZE + (long) idx * 8L);
                        if (val == UNUSED_CP_TRAP_SENTINEL)
                        {
                            u.putByte(null, tags + 4L + (long) idx, (byte) 99);
                            mask |= 2;
                            break;
                        }
                    }
                }
            }

            // Layer 3: Flip ACC_VOLATILE on __guard in InstanceKlass::_fields (blocks RedefineClasses schema match).
            long fieldsArr = u.getLong(null, ik + boot_AliceHotSpot.InstanceKlass_fields_offset);
            int fCount = u.getShort(null, ik + boot_AliceHotSpot.InstanceKlass_java_fields_count_offset) & 0xFFFF;
            if (boot_AliceHotSpot.isPlausibleMetadataPtr(fieldsArr) && fCount > 0 && fCount < 8192 && cpLen > 1)
            {
                for (int i = 0; i < fCount; i++)
                {
                    long base = fieldsArr + 4L + (long) i * 12L;
                    int acc = u.getShort(null, base) & 0xFFFF;
                    int nameIdx = u.getShort(null, base + 2L) & 0xFFFF;
                    if (nameIdx > 0 && nameIdx < cpLen)
                    {
                        long rawSym = u.getLong(null, cp + boot_AliceHotSpot.ConstantPool_SIZE + (long) nameIdx * 8L);
                        if ("__guard".equals(readHotSpotSymbol(rawSym)))
                        {
                            u.putShort(null, base, (short) (acc ^ 0x0040));
                            mask |= 4;
                            break;
                        }
                    }
                }
            }
            u.fullFence();
        } catch (Throwable ignored)
        { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_HiddenClassLoder.java:184", ignored); 
        }
        return mask;
    }

    /**
     * Loads sealed hidden-entity bytecode from {@code /META-INF/transcen-hidden/<simpleName>.bin}
     * (or dev-classpath fallback) and defines it as a true JVM hidden class without JNA.
     */
    static final Class<?> loadHiddenEntity(Class<?> lookupHost, String simpleName)
    {
        String internalName = lookupHost.getPackageName().replace('.', '/') + "/" + simpleName;
        byte[] classBytes = injectHiddenTrapSlots(readPayload(lookupHost, simpleName, internalName));
        String[] via = new String[1];
        Class<?> defined = defineHidden(lookupHost, internalName, classBytes, via);
        int traps = armHiddenClassTraps(defined);
        nativecore_AvatarDefense1.transcenEvent("HIDDEN_ENTITY_DEFINED",
                "simple=" + simpleName + " via=" + via[0] + " traps=" + traps + " runtime=" + defined.getName()
                        + " isHidden=" + defined.isHidden() + " super=" + defined.getSuperclass().getName());
        return defined;
    }

    private static final Class<?> defineHidden(Class<?> lookupHost, String internalName, byte[] classBytes, String[] viaOut)
    {
        if (lookupHost == null || internalName == null || classBytes == null || classBytes.length < 8)
        {
            throw new IllegalArgumentException("Invalid hidden class definition arguments for " + internalName);
        }
        String dottedName = internalName.replace('/', '.');
        ClassLoader loader = lookupHost.getClassLoader();
        ProtectionDomain pd = lookupHost.getProtectionDomain();
        Object classData = new Object[]{ lookupHost };
        String prevDefining = DEFINING_OWN_HIDDEN.get();
        DEFINING_OWN_HIDDEN.set(internalName);
        try {
            // Primary: pure-C direct call into jvm.dll!JVM_LookupDefineClass from our manual-mapped DLL (zero Java/JNA hooks).
            try {
                Class<?> defined = nativecore_TranscenNative.defineHiddenClass(
                        lookupHost, internalName, classBytes, pd, HIDDEN_FLAGS, classData);
                if (defined != null && defined.isHidden()) {
                    viaOut[0] = "native_c";
                    return defined;
                }
            } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_HiddenClassLoder.java:228", ignored); 
            }

            // Fallback 1: pure-JDK ClassLoader.defineClass0 with classData via trusted MethodHandle.
            try {
                Class<?> defined = boot_AliceHotSpot.defineClass0(
                        loader, lookupHost, dottedName, classBytes, 0, classBytes.length, pd, true, HIDDEN_FLAGS, classData);
                if (defined != null && defined.isHidden()) {
                    viaOut[0] = "defineClass0";
                    return defined;
                }
            } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_HiddenClassLoder.java:239", ignored); 
            }

            // Fallback 1: trusted Lookup.defineHiddenClassWithClassData.
            try {
                MethodHandles.Lookup hostLookup = MethodHandles.privateLookupIn(lookupHost, boot_AliceHotSpot.TRUSTED_LOOKUP);
                Class<?> defined = hostLookup.defineHiddenClassWithClassData(
                        classBytes,
                        classData,
                        true,
                        MethodHandles.Lookup.ClassOption.NESTMATE,
                        MethodHandles.Lookup.ClassOption.STRONG).lookupClass();
                if (defined != null && defined.isHidden()) {
                    viaOut[0] = "lookup";
                    return defined;
                }
            } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("nativecore_HiddenClassLoder.java:255", ignored); 
            }

            // Fallback 2: Unsafe/trusted ClassLoader.defineClass1.
            try {
                Class<?> defined = boot_AliceHotSpot.defineClass1(loader, dottedName, classBytes, 0, classBytes.length, pd, null);
                if (defined != null) {
                    viaOut[0] = "defineClass1";
                    return defined;
                }
            } catch (Throwable failure) {
                throw new IllegalStateException("Cannot define hidden entity class: " + internalName, failure);
            }
            throw new IllegalStateException("All hidden-class definition paths failed for " + internalName);
        } finally {
            if (prevDefining == null) {
                DEFINING_OWN_HIDDEN.remove();
            } else {
                DEFINING_OWN_HIDDEN.set(prevDefining);
            }
        }
    }

    private static final byte[] readPayload(Class<?> lookupHost, String simpleName, String internalName) {
        String sealedPath = boot_TranscenEarlyWindowProvider_aafj.ATLAS_PREFIX + "h_" + simpleName + ".png";
        byte[] directSealed = boot_Boot2.readCleanOwnEntryBytes(sealedPath);
        if (directSealed != null) {
            return unseal(directSealed, internalName, sealedPath);
        }
        String classPath = internalName + ".class";
        byte[] directClass = boot_Boot2.readCleanOwnEntryBytes(classPath);
        if (directClass != null) {
            return directClass;
        }
        ClassLoader loader = lookupHost.getClassLoader();
        try (InputStream in = loader.getResourceAsStream(sealedPath)) {
            if (in != null) {
                return unseal(in.readAllBytes(), internalName, sealedPath);
            }
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read sealed hidden entity payload: " + sealedPath, failure);
        }
        try (InputStream in = loader.getResourceAsStream(classPath)) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read dev hidden entity class: " + classPath, failure);
        }
        throw new IllegalStateException("Hidden entity payload missing: " + sealedPath);
    }

    private static final byte[] unseal(byte[] sealed, String aadLabel, String source) {
        try {
            return boot_TranscenEarlyWindowProvider_aafj.unsealSuperPngPayload(sealed, aadLabel);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot unseal hidden entity payload: " + source, failure);
        }
    }
}
