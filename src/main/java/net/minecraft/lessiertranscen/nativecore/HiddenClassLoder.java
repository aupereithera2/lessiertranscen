package net.minecraft.lessiertranscen.nativecore;

import net.minecraft.lessiertranscen.boot.AliceHotSpot;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.security.ProtectionDomain;

/**
 * Defines JVM hidden classes directly from our manual-mapped pure-C DLL via {@code jvm.dll!JVM_LookupDefineClass}
 * (zero Java Lookup/MethodHandle/JNA exposure), with tiered fallbacks to {@code ClassLoader.defineClass0},
 * {@code MethodHandles.Lookup.defineHiddenClass}, and {@code ClassLoader.defineClass1}.
 */
public final class HiddenClassLoder
{
    private static final int FLAG_NESTMATE = 0x00000001;
    private static final int FLAG_HIDDEN   = 0x00000002;
    private static final int FLAG_STRONG   = 0x00000004;
    private static final int HIDDEN_FLAGS  = FLAG_HIDDEN | FLAG_STRONG | FLAG_NESTMATE;

    private static final byte[] PAYLOAD_MAGIC = { 0x4C, 0x54, 0x48, 0x43 }; // "LTHC"
    private static final byte[] PAYLOAD_MASK  = {
        (byte) 0x5A, (byte) 0xA7, (byte) 0x3C, (byte) 0x91,
        (byte) 0xE4, (byte) 0x2B, (byte) 0x7D, (byte) 0x18,
        (byte) 0xC6, (byte) 0x4F, (byte) 0x82, (byte) 0x6E,
        (byte) 0xB3, (byte) 0x09, (byte) 0xD5, (byte) 0x51
    };

    private HiddenClassLoder()
    {}

    /**
     * Loads sealed hidden-entity bytecode from {@code /META-INF/transcen-hidden/<simpleName>.bin}
     * (or dev-classpath fallback) and defines it as a true JVM hidden class without JNA.
     */
    public static final Class<?> loadHiddenEntity(Class<?> lookupHost, String simpleName)
    {
        String internalName = lookupHost.getPackageName().replace('.', '/') + "/" + simpleName;
        byte[] classBytes = readPayload(lookupHost, simpleName, internalName);
        String[] via = new String[1];
        Class<?> defined = defineHidden(lookupHost, internalName, classBytes, via);
        AvatarDefense1.transcenEvent("HIDDEN_ENTITY_DEFINED",
                "simple=" + simpleName + " via=" + via[0] + " runtime=" + defined.getName()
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

        // Primary: direct pure-C call into jvm.dll!JVM_LookupDefineClass from our manual-mapped DLL (0 Java/JNA hooks).
        try
        {
            Class<?> defined = TranscenNative.defineHiddenClass(lookupHost, internalName, classBytes, pd, HIDDEN_FLAGS);
            if (defined != null && defined.isHidden())
            {
                viaOut[0] = "native_c";
                return defined;
            }
        } catch (Throwable ignored)
        {
        }

        // Fallback 1: pure-JDK ClassLoader.defineClass0 via trusted MethodHandle.
        try
        {
            Class<?> defined = AliceHotSpot.defineClass0(
                    loader, lookupHost, dottedName, classBytes, 0, classBytes.length, pd, true, HIDDEN_FLAGS, null);
            if (defined != null && defined.isHidden())
            {
                viaOut[0] = "defineClass0";
                return defined;
            }
        } catch (Throwable ignored)
        {
        }

        // Fallback 2: trusted Lookup.defineHiddenClass.
        try
        {
            MethodHandles.Lookup hostLookup = MethodHandles.privateLookupIn(lookupHost, AliceHotSpot.trustedLookup());
            Class<?> defined = hostLookup.defineHiddenClass(
                    classBytes,
                    true,
                    MethodHandles.Lookup.ClassOption.NESTMATE,
                    MethodHandles.Lookup.ClassOption.STRONG).lookupClass();
            if (defined != null && defined.isHidden())
            {
                viaOut[0] = "lookup";
                return defined;
            }
        } catch (Throwable ignored)
        {
        }

        // Fallback 3: Unsafe/trusted ClassLoader.defineClass1.
        try
        {
            Class<?> defined = AliceHotSpot.defineClass1(loader, dottedName, classBytes, 0, classBytes.length, pd, null);
            if (defined != null)
            {
                viaOut[0] = "defineClass1";
                return defined;
            }
        } catch (Throwable failure)
        {
            throw new IllegalStateException("Cannot define hidden entity class: " + internalName, failure);
        }
        throw new IllegalStateException("All hidden-class definition paths failed for " + internalName);
    }

    private static final byte[] readPayload(Class<?> lookupHost, String simpleName, String internalName)
    {
        ClassLoader loader = lookupHost.getClassLoader();
        String sealedPath = "META-INF/transcen-hidden/" + simpleName + ".bin";
        try (InputStream in = loader.getResourceAsStream(sealedPath))
        {
            if (in != null)
            {
                return unseal(in.readAllBytes(), sealedPath);
            }
        } catch (IOException failure)
        {
            throw new IllegalStateException("Cannot read sealed hidden entity payload: " + sealedPath, failure);
        }
        String classPath = internalName + ".class";
        try (InputStream in = loader.getResourceAsStream(classPath))
        {
            if (in != null)
            {
                return in.readAllBytes();
            }
        } catch (IOException failure)
        {
            throw new IllegalStateException("Cannot read dev hidden entity class: " + classPath, failure);
        }
        throw new IllegalStateException("Hidden entity payload missing: " + sealedPath);
    }

    private static final byte[] unseal(byte[] sealed, String source)
    {
        if (sealed.length <= 4
                || sealed[0] != PAYLOAD_MAGIC[0]
                || sealed[1] != PAYLOAD_MAGIC[1]
                || sealed[2] != PAYLOAD_MAGIC[2]
                || sealed[3] != PAYLOAD_MAGIC[3])
                {
            throw new IllegalStateException("Corrupt hidden entity payload header: " + source);
        }
        byte[] decoded = new byte[sealed.length - 4];
        for (int i = 0; i < decoded.length; i++)
        {
            int mask = PAYLOAD_MASK[i & 15] ^ ((i * 31) & 0xFF);
            decoded[i] = (byte) (sealed[i + 4] ^ mask);
        }
        return decoded;
    }
}
