package net.minecraft.lessiertranscen;

import jdk.internal.jimage.ImageReader;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class FileUtil {

    public static final String ALICE_PATH = getJarPath(Meow.class);

    private static final void createFile(String path, FileAttribute<?>... attrs) {
        createFile(Paths.get(path), attrs);
    }

    static final void createFile(Path path, FileAttribute<?>... attrs) {
        try {
            if (path.getParent() != null) {
                createDirectory(path.getParent());
            }
            Files.createFile(path, attrs);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final void write(String path, byte[] data, StandardOpenOption... options) {
        write(Paths.get(path), data, options);
    }

    static final void write(Path path, byte[] data, StandardOpenOption... options) {
        try {
            if (path.getParent() != null) {
                createDirectory(path.getParent());
            }
            if (!exists(path)) {
                createFile(path);
            }
            Files.write(path, data, options);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final void createDirectory(String path, FileAttribute<?>... attrs) {
        createDirectory(Paths.get(path), attrs);
    }

    private static final void createDirectory(Path path, FileAttribute<?>... attrs) {
        if (isDirectory(path)) {
            return;
        }
        if (exists(path)) {
            throw new IllegalStateException("File already exists!");
        }
        try {
            Files.createDirectories(path, attrs);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final Path[] list(String path) {
        return list(Paths.get(path));
    }

    private static final Path[] list(Path path) {
        try (Stream<Path> files = Files.list(path)) {
            List<Path> out = new ArrayList<>();
            for (Iterator<Path> it = files.iterator(); it.hasNext(); ) {
                out.add(it.next());
            }
            return out.toArray(new Path[0]);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final Path[] walk(String path, FileVisitOption... options) {
        return walk(Paths.get(path), options);
    }

    private static final Path[] walk(Path path, FileVisitOption... options) {
        try (Stream<Path> stream = Files.walk(path, options)) {
            List<Path> out = new ArrayList<>();
            for (Iterator<Path> it = stream.iterator(); it.hasNext(); ) {
                out.add(it.next());
            }
            return out.toArray(new Path[0]);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final byte[] read(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final byte[] read(String path) {
        return read(Paths.get(path));
    }

    private static final String toString(Path path) {
        try {
            return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static final String toString(String path) {
        return toString(Paths.get(path));
    }

    static final Path search(Path dir, String name) {
        Path ret = null;
        if (!isDirectory(dir)) {
            throw new IllegalArgumentException("dir is not a directory!");
        }
        try (Stream<Path> stream = Files.list(dir)) {
            Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                Path p = iterator.next();
                if (isDirectory(p)) {
                    ret = search(p, name);
                    if (ret != null) {
                        break;
                    }
                } else {
                    if (name.equals(p.getFileName().toString())) {
                        ret = p;
                        break;
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return ret;
    }

    private static final Path search(String dir, String name) {
        return search(Paths.get(dir), name);
    }

    public static final Path JAVA_HOME = Paths.get(System.getProperty("java.home").endsWith("jre") ? System.getProperty("java.home").substring(0, System.getProperty("java.home").length() - 3) : System.getProperty("java.home"));
    public static final Path TEMP_DIR = Paths.get(System.getProperty("java.io.tmpdir"));
    public static final Path SYSTEM_IMAGE = JAVA_HOME.resolve("lib").resolve("modules");
    public static final Path WORKING_DIR = Paths.get(System.getProperty("user.dir"));

    static final Path getHSDB() {
        if (!Platform.jigsaw) {
            return search(JAVA_HOME, "sa-jdi.jar");
        } else {
            Path path = FileUtil.TEMP_DIR.resolve("jdk.hotspot.agent.jar");
            if (FileUtil.exists(path)) {
                try {
                    FileUtil.delete(path);
                } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("FileUtil.java:177", ignored); 
                    path = FileUtil.TEMP_DIR.resolve("jdk.hotspot.agent." + ProcessUtil.getPID() + ".jar");
                }
            }
            Manifest manifest = new Manifest();
            try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(path), manifest)) {
                Path jmod = FileUtil.JAVA_HOME.resolve("jmods").resolve("jdk.hotspot.agent.jmod");
                if (exists(jmod)) {
                    try (ZipFile zip = new ZipFile(jmod.toFile())) {
                        Enumeration<? extends ZipEntry> entries = zip.entries();
                        while (entries.hasMoreElements()) {
                            ZipEntry entry = entries.nextElement();
                            String name = entry.getName();
                            if (name.startsWith("classes/") && name.endsWith(".class")) {
                                name = name.substring(8);
                                JarEntry je = new JarEntry(name);
                                jos.putNextEntry(je);
                                jos.write(IOUtil.getByteArray(zip.getInputStream(entry)));
                                jos.closeEntry();
                            }
                        }
                    }
                } else if (exists(SYSTEM_IMAGE)) {
                    try (ImageReader reader = ImageReader.open(SYSTEM_IMAGE)) {
                        ImageReader.Node node = reader.findNode("/modules/jdk.hotspot.agent");
                        if (node == null || !node.isDirectory()) {
                            throw new IllegalStateException("jdk.hotspot.agent module not present in runtime image");
                        }
                        writeImageNode(jos, reader, node);
                    }
                } else {
                    throw new IllegalStateException("Cannot read system classes!");
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return path;
        }
    }

    private static final void writeImageNode(JarOutputStream jos, ImageReader reader, ImageReader.Node node) throws IOException {
        if (node.isDirectory()) {
            for (ImageReader.Node child : node.getChildren()) {
                if (child != null) {
                    writeImageNode(jos, reader, child);
                }
            }
        } else {
            String fullName = node.getName();
            if (fullName.length() > 27) {
                String name = fullName.substring(27);
                byte[] data = reader.getResource(node);
                JarEntry je = new JarEntry(name);
                jos.putNextEntry(je);
                jos.write(data);
                jos.closeEntry();
            }
        }
    }

    static final boolean exists(String path) {
        return exists(Paths.get(path));
    }

    static final boolean exists(Path path) {
        return Files.exists(path);
    }

    static final boolean isDirectory(Path path) {
        return Files.isDirectory(path);
    }

    static final boolean isDirectory(String path) {
        return isDirectory(Paths.get(path));
    }

    private static final String getJarPath(Class<?> cls) {
        try {
            if (cls.getProtectionDomain() == null || cls.getProtectionDomain().getCodeSource() == null || cls.getProtectionDomain().getCodeSource().getLocation() == null) {
                return "";
            }
            String tmp = cls.getProtectionDomain().getCodeSource().getLocation().getPath().replace("!/" + cls.getName().replace('.', '/'), "").replace("file:", "");
            if (Platform.win32 && tmp.startsWith("/")) {
                tmp = tmp.substring(1);
            }
            try {
                tmp = URLDecoder.decode(tmp, StandardCharsets.UTF_8.name());
            } catch (UnsupportedEncodingException ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("FileUtil.java:264", ignored); 
            }
            return tmp;
        } catch (Throwable ignored) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("FileUtil.java:267", ignored); 
            return "";
        }
    }

    private static final void delete(String path) {
        delete(Paths.get(path));
    }

    private static final void delete(Path path) {
        try {
            Files.delete(path);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    static final void append(Path path, String string) {
        try {
            Files.write(path, string.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
