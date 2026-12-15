package net.minecraft.lessiertranscen;


import javax.management.*;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public final class ProcReader {

    private static final Map<String, Map<String, ElfSymbolInfo>> cache = new HashMap<>();

    static final boolean isElf(String path) {
        try (InputStream is = Files.newInputStream(Paths.get(path))) {
            byte[] head = new byte[4];
            int ret = is.read(head);
            return ret == 4 && 0x7f == head[0] && 'E' == head[1] && 'L' == head[2] && 'F' == head[3];
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    static final Map<String, ElfSymbolInfo> readElf(String path) {
        if (cache.containsKey(path)) {
            return cache.get(path);
        }
        Map<String, ElfSymbolInfo> map = new HashMap<>();
        try {
            byte[] data = Files.readAllBytes(Paths.get(path));
            if (data.length >= 64 && data[0] == 0x7f && data[1] == 'E' && data[2] == 'L' && data[3] == 'F' && data[4] == 2) {
                ByteBuffer buf = ByteBuffer.wrap(data).order(data[5] == 2 ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
                long shoff = buf.getLong(40);
                int shentsize = buf.getShort(58) & 0xFFFF;
                int shnum = buf.getShort(60) & 0xFFFF;
                for (int i = 0; i < shnum; i++) {
                    int secOff = (int) (shoff + (long) i * shentsize);
                    if (secOff < 0 || secOff + 64 > data.length) continue;
                    int shType = buf.getInt(secOff + 4);
                    if (shType != 2 && shType != 11) continue; // SHT_SYMTAB or SHT_DYNSYM
                    long symOff = buf.getLong(secOff + 24);
                    long symSize = buf.getLong(secOff + 32);
                    int shLink = buf.getInt(secOff + 40);
                    long symEntSize = buf.getLong(secOff + 56);
                    if (symEntSize <= 0 || shLink < 0 || shLink >= shnum) continue;
                    int strSecOff = (int) (shoff + (long) shLink * shentsize);
                    long strOff = buf.getLong(strSecOff + 24);
                    long strSize = buf.getLong(strSecOff + 32);
                    long count = symSize / symEntSize;
                    for (long j = 0; j < count; j++) {
                        int entryOff = (int) (symOff + j * symEntSize);
                        if (entryOff < 0 || entryOff + 24 > data.length) break;
                        int stName = buf.getInt(entryOff);
                        int stInfo = buf.get(entryOff + 4) & 0xFF;
                        int stShndx = buf.getShort(entryOff + 6) & 0xFFFF;
                        long stValue = buf.getLong(entryOff + 8);
                        long stSize = buf.getLong(entryOff + 16);
                        if (stShndx == 0 || stName <= 0 || stName >= strSize) continue;
                        int nameStart = (int) (strOff + stName);
                        int nameEnd = nameStart;
                        while (nameEnd < data.length && data[nameEnd] != 0) nameEnd++;
                        if (nameEnd > nameStart) {
                            String symName = new String(data, nameStart, nameEnd - nameStart, StandardCharsets.UTF_8);
                            map.put(symName, new ElfSymbolInfo(stValue, stSize, stInfo & 0xF, symName));
                        }
                    }
                }
            }
            cache.put(path, map);
            return map;
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    public static final class MemoryMapping {
        public String addressRangeStart;
        public String addressRangeEnd;
        public String permissions;
        public long offset;
        public String device;
        public long inode;
        public String pathname;

        @Override
        public final String toString() {
            return "MemoryMapping{" + "addressRange='" + addressRangeStart + "-" + addressRangeEnd + '\'' + ", permissions='" + permissions + '\'' + ", offset='" + Long.toHexString(offset) + '\'' + ", device='" + device + '\'' + ", inode='" + inode + '\'' + ", pathname='" + pathname + '\'' + '}';
        }
    }

    private static final Map<String, ArrayList<MemoryMapping>> parseProcMapsBSD() {
        Map<String, ArrayList<MemoryMapping>> mappings = new HashMap<>();
        try {
            int pid = ProcessUtil.getPID();
            Process process = new ProcessBuilder("procstat", "-v", String.valueOf(pid)).redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                reader.readLine();
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    String[] parts = line.split("\\s+");
                    if (parts.length < 10) {
                        continue;
                    }
                    MemoryMapping mapping = new MemoryMapping();
                    mapping.addressRangeStart = trimHexPrefix(parts[1]);
                    mapping.addressRangeEnd = trimHexPrefix(parts[2]);
                    mapping.permissions = parts[3];
                    mapping.offset = -1;
                    mapping.device = null;
                    mapping.inode = -1;
                    mapping.pathname = parts.length > 10 ? join(parts, 10) : "";

                    ArrayList<MemoryMapping> list = mappings.get(mapping.pathname);
                    if (list == null) {
                        list = new ArrayList<>();
                        mappings.put(mapping.pathname, list);
                    }
                    list.add(mapping);
                }
            }
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IOException("procstat -v exited with code " + exitCode);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return mappings;
    }

    private static final String trimHexPrefix(String value) {
        return value.startsWith("0x") || value.startsWith("0X") ? value.substring(2) : value;
    }

    private static final String join(String[] parts, int start) {
        StringBuilder builder = new StringBuilder();
        for (int i = start; i < parts.length; i++) {
            if (i > start) {
                builder.append(' ');
            }
            builder.append(parts[i]);
        }
        return builder.toString();
    }

    private static final Map<String, ArrayList<MemoryMapping>> parseProcMapsMXBean() {
        Map<String, ArrayList<MemoryMapping>> mappings = new HashMap<>();
        try {
            MBeanServer server = ManagementFactory.getPlatformMBeanServer();
            ObjectName name = new ObjectName("com.sun.management:type=DiagnosticCommand");
            String result = (String) server.invoke(name, "vmDynlibs", new Object[]{null}, new String[]{"[Ljava.lang.String;"});
            String[] lines = result.split("\n");
            int i = Platform.win32 ? 1 : 0;
            for (; i < lines.length; i++) {
                String line = lines[i].replace("\r", "");
                if (line.isEmpty() || line.startsWith("Total number of mappings:")) {
                    continue;
                }
                MemoryMapping mapping = parseMapping(line);
                if (mapping != null) {
                    ArrayList<MemoryMapping> list = mappings.get(mapping.pathname);
                    if (list == null) {
                        list = new ArrayList<>();
                        mappings.put(mapping.pathname, list);
                    }
                    list.add(mapping);
                }
            }
            return mappings;
        } catch (InstanceNotFoundException | MBeanException | ReflectionException | MalformedObjectNameException e) { net.minecraft.lessiertranscen.boot_TranscenLog.swallowed("ProcReader.java:181", e); 
            return null;
        }
    }

    static final Map<String, ArrayList<MemoryMapping>> parseProcMaps() {
        if (Platform.bsd) {
            return parseProcMapsBSD();
        }
        Map<String, ArrayList<MemoryMapping>> ret = parseProcMapsMXBean();
        if (ret != null && !ret.isEmpty()) {
            return ret;
        }
        if (Platform.win32) {
            return parseProcMapsWin32(ProcessUtil.getPID());
        }
        return parseProcMaps(ProcessUtil.getPID());
    }

    private static final MemoryMapping parseMapping(String line) {
        if (line.startsWith("Total number of mappings:")) {
            return null;
        }
        MemoryMapping map = new MemoryMapping();
        if (Platform.win32) {
            int dashIdx = line.indexOf(" - ");
            int tabIdx = line.indexOf('\t');
            if (dashIdx < 2 || tabIdx < dashIdx + 5 || !line.startsWith("0x")) {
                return null;
            }
            map.addressRangeStart = line.substring(2, dashIdx).trim();
            map.addressRangeEnd = line.substring(dashIdx + 5, tabIdx).trim();
            map.pathname = line.substring(tabIdx + 1).trim();
            map.offset = -1;
            map.inode = -1;
            map.device = null;
            map.permissions = null;
        } else {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 5) {
                String[] tmp = parts[0].split("-");
                if (tmp.length < 2) {
                    return null;
                }
                map.addressRangeStart = tmp[0];
                map.addressRangeEnd = tmp[1];
                map.permissions = parts[1];
                map.offset = Long.parseLong(parts[2], 16);
                map.device = parts[3];
                map.inode = Long.parseLong(parts[4]);
                if (parts.length > 5) {
                    StringBuilder builder = new StringBuilder();
                    for (int i = 5; i < parts.length; i++) {
                        builder.append(parts[i]).append(' ');
                    }
                    map.pathname = builder.toString().trim();
                } else {
                    map.pathname = "";
                }
                return map;
            }
            return null;
        }
        return map;
    }

    private static final Map<String, ArrayList<MemoryMapping>> parseProcMapsWin32(int pid) {
        Map<String, ArrayList<MemoryMapping>> mappings = new HashMap<>();
        Path jcmd = FileUtil.search(FileUtil.JAVA_HOME, "jcmd.exe");
        if (jcmd == null) {
            return mappings;
        }
        ProcessBuilder processBuilder = new ProcessBuilder(jcmd.toString(), String.valueOf(pid), "VM.dynlibs");
        Process process;
        try {
            process = processBuilder.start();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("0x")) {
                    MemoryMapping map = parseMapping(line);
                    if (map != null) {
                        ArrayList<MemoryMapping> list = mappings.get(map.pathname);
                        if (list == null) {
                            list = new ArrayList<>();
                            mappings.put(map.pathname, list);
                        }
                        list.add(map);
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return mappings;
    }

    private static final Map<String, ArrayList<MemoryMapping>> parseProcMaps(int pid) {
        Map<String, ArrayList<MemoryMapping>> mappings = new HashMap<>();
        String filePath = "/proc/" + pid + "/maps";
        try (FileInputStream fis = new FileInputStream(filePath); InputStreamReader isr = new InputStreamReader(fis, StandardCharsets.UTF_8); BufferedReader br = new BufferedReader(isr)) {
            String line;
            while ((line = br.readLine()) != null) {
                MemoryMapping map = parseMapping(line);
                if (map != null) {
                    ArrayList<MemoryMapping> list = mappings.get(map.pathname);
                    if (list == null) {
                        list = new ArrayList<>();
                        mappings.put(map.pathname, list);
                    }
                    list.add(map);
                }
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return mappings;
    }

    public static final class ElfSymbolInfo {
        public final long offset;
        public final long size;
        public final int type;
        public final String name;

        public ElfSymbolInfo(long offset, long size, int type, String name) {
            this.offset = offset;
            this.type = type;
            this.name = name;
            this.size = size;
        }

        @Override
        public final int hashCode() {
            return name.hashCode();
        }

        @Override
        public final boolean equals(Object obj) {
            return obj instanceof ElfSymbolInfo && name.equals(((ElfSymbolInfo) obj).name);
        }

        @Override
        public final String toString() {
            return (offset != 0 ? (Long.toHexString(offset) + " ") : "") + type + " " + name;
        }
    }
}
