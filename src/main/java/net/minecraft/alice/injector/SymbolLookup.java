package net.minecraft.alice.injector;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.alice.Platform;
import net.minecraft.alice.log.Logger;
import net.minecraft.alice.util.FileUtil;
import net.minecraft.alice.util.ProcReader;
import net.minecraft.alice.util.SymbolInfo;
import org.apache.commons.lang3.StringUtils;
import sun.jvm.hotspot.debugger.win32.coff.COFFFileParser;
import sun.jvm.hotspot.debugger.win32.coff.ExportDirectoryTable;

import java.io.File;
import java.nio.file.Paths;
import java.util.*;

import static net.minecraft.alice.util.ProcReader.isElf;
import static net.minecraft.alice.util.ProcReader.parseProcMaps;

/**
 * Lookup symbols in dynamic libraries.
 */
public final class SymbolLookup {
    private static final Object2LongOpenHashMap<String> bases = new Object2LongOpenHashMap<>();
    private static final Map<String, Map<String, SymbolInfo>> cache = new HashMap<>();
    private static final Long2ObjectMap<String> reverseCache = new Long2ObjectOpenHashMap<>();
    private static final Object2ObjectOpenHashMap<String, ExportDirectoryTable> exports = new Object2ObjectOpenHashMap<>();

    private static final SymbolInfo cacheSymbol(String lib, String name, long address) {
        SymbolInfo ret = new SymbolInfo(lib, name, address);
        Map<String, SymbolInfo> libMap = cache.get(lib);
        if (libMap == null) {
            libMap = new HashMap<>();
            cache.put(lib, libMap);
        }
        libMap.put(name, ret);
        reverseCache.put(address, name);
        return ret;
    }

    private static final SymbolInfo lookupInCache(String lib, String name) {
        if (lib != null) {
            Map<String, SymbolInfo> libMap = cache.get(lib);
            return libMap != null ? libMap.get(name) : null;
        } else {
            for (Map<String, SymbolInfo> value : cache.values()) {
                SymbolInfo ret = value.get(name);
                if (ret != null) {
                    return ret;
                }
            }
        }
        return null;
    }

    private static final ExportDirectoryTable getExport(String lib) {
        ExportDirectoryTable table;
        if (!exports.containsKey(lib)) {
            Logger.info(Logger.MAIN, "Parsing library: ".concat(lib).concat("."));
            try {
                table = COFFFileParser.getParser().parse(lib).getHeader().getOptionalHeader().getDataDirectories().getExportDirectoryTable();
            } catch (Exception e) {
                Logger.error(Logger.MAIN, "Failed to parse library: ".concat(lib).concat("."));
                return null;
            }
            if (table == null) {
                return null;
            }
            exports.put(lib, table);
        } else {
            table = exports.get(lib);
        }
        return table;
    }

    public static final long lookupValue(String symbol) {
        SymbolInfo info = lookup(symbol);
        return info != null ? info.address : 0;
    }

    private static final SymbolInfo lookup(String symbol) {
        SymbolInfo _try = lookupInCache(null, symbol);
        if (_try != null) {
            return _try;
        }
        SymbolInfo ret = null;
        for (String lib : bases.keySet()) {
            long base = bases.getLong(lib);
            if (!Platform.win32) {
                if (isElf(lib)) {
                    Map<String, ProcReader.ElfSymbolInfo> symbols = ProcReader.readElf(lib);
                    if (symbols.containsKey(symbol)) {
                        ret = cacheSymbol(lib, symbol, base + symbols.get(symbol).offset);
                    }
                }
            } else {
                ExportDirectoryTable table = getExport(lib);
                if (table != null) {
                    for (int i = 0; i < table.getNumberOfNamePointers(); i++) {
                        short ordinal = table.getExportOrdinal(i);
                        String name = table.getExportName(i);
                        long address = table.getExportAddress(ordinal);
                        SymbolInfo current = cacheSymbol(lib, name, base + address);
                        if (name.equals(symbol)) {
                            ret = current;
                        }
                    }
                }
            }
        }

        if (ret != null) {
            return ret;
        }

        Map<String, ArrayList<ProcReader.MemoryMapping>> maps = ProcReader.parseProcMaps();
        for (Map.Entry<String, ArrayList<ProcReader.MemoryMapping>> entry : maps.entrySet()) {
            String path = entry.getKey();
            ArrayList<ProcReader.MemoryMapping> mappings = entry.getValue();
            if (path != null && !path.isEmpty() && FileUtil.exists(path) && !FileUtil.isDirectory(path)) {
                if (!bases.containsKey(path)) {
                    long base = getBase(mappings);
                    if (base != 0L) {
                        bases.put(path, base);
                        if (!Platform.win32) {
                            if (isElf(path)) {
                                Map<String, ProcReader.ElfSymbolInfo> symbols = ProcReader.readElf(path);
                                if (symbols.containsKey(symbol)) {
                                    ret = cacheSymbol(path, symbol, base + symbols.get(symbol).offset);
                                }
                            }
                        } else {
                            ExportDirectoryTable table = getExport(path);
                            if (table != null) {
                                for (int i = 0; i < table.getNumberOfNamePointers(); i++) {
                                    short ordinal = table.getExportOrdinal(i);
                                    String name = table.getExportName(i);
                                    long address = table.getExportAddress(ordinal);
                                    SymbolInfo current = cacheSymbol(path, name, base + address);
                                    if (name.equals(symbol)) {
                                        ret = current;
                                    }
                                }
                            }
                        }
                    } else {
                        Logger.error(Logger.MAIN, "Failed to get base of " + path + '.');
                    }
                }
            }
        }
        return ret;
    }

    private static final String lookup(long address) {
        if (reverseCache.containsKey(address)) {
            return reverseCache.get(address);
        }
        String ret = null;
        for (String lib : bases.keySet()) {
            if (ret == null) {
                ret = lookup(lib, address);
            }
        }
        if (ret != null) {
            return ret;
        }
        Map<String, ArrayList<ProcReader.MemoryMapping>> maps = ProcReader.parseProcMaps();
        for (Map.Entry<String, ArrayList<ProcReader.MemoryMapping>> entry : maps.entrySet()) {
            String path = entry.getKey();
            ArrayList<ProcReader.MemoryMapping> mappings = entry.getValue();
            if (ret == null && path != null && !path.isEmpty() && FileUtil.exists(path) && !FileUtil.isDirectory(path)) {
                if (!bases.containsKey(path)) {
                    long base = getBase(mappings);
                    if (base != 0L) {
                        bases.put(path, base);
                    } else {
                        Logger.error(Logger.MAIN, "Failed to get base of " + path + '.');
                        continue;
                    }
                }
                ret = lookup(path, address);
            }
        }
        return ret;
    }

    private static final String toAbsoluteLibPath(String lib) {
        if (!Platform.win32) {
            lib = File.separator + lib;
        }
        for (String p : bases.keySet()) {
            if (Platform.win32 ? StringUtils.endsWithIgnoreCase(p, lib) : p.endsWith(lib)) {
                return p;
            }
        }
        for (String path : ProcReader.parseProcMaps().keySet()) {
            if (Platform.win32 ? StringUtils.endsWithIgnoreCase(path, lib) : path.endsWith(lib)) {
                return path;
            }
        }
        throw new RuntimeException("Can't find absolute lib path for " + lib);
    }

    public static final long lookupValue(String lib, String symbol) {
        SymbolInfo info = lookup(lib, symbol);
        return info != null ? info.address : 0;
    }

    private static final SymbolInfo lookup(String lib, String symbol) {
        if (lib == null) {
            return lookup(symbol);
        }
        if (!Paths.get(lib).isAbsolute()) {
            lib = toAbsoluteLibPath(lib);
        }
        SymbolInfo _try = lookupInCache(lib, symbol);
        if (_try != null) {
            return _try;
        }
        if (!Platform.win32 && !isElf(lib)) {
            return null;
        }
        long base = lookupLibBase(lib);
        if (base == 0) {
            return null;
        }
        if (!Platform.win32) {
            Map<String, ProcReader.ElfSymbolInfo> symbols = ProcReader.readElf(lib);
            if (symbols.containsKey(symbol)) {
                long ret = symbols.get(symbol).offset + base;
                return cacheSymbol(lib, symbol, ret);
            }
        } else {
            ExportDirectoryTable table = getExport(lib);
            if (table == null) {
                return null;
            }
            SymbolInfo ret = null;
            for (int i = 0; i < table.getNumberOfNamePointers(); i++) {
                short ordinal = table.getExportOrdinal(i);
                String name = table.getExportName(i);
                long address = table.getExportAddress(ordinal);
                SymbolInfo current = cacheSymbol(lib, name, base + address);
                if (name.equals(symbol)) {
                    ret = current;
                }
            }
            return ret;
        }
        return null;
    }

    private static final String lookup(String lib, long address) {
        if (lib == null) {
            return lookup(address);
        }
        if (!Paths.get(lib).isAbsolute()) {
            lib = toAbsoluteLibPath(lib);
        }
        if (!Platform.win32 && !isElf(lib)) {
            return null;
        }
        long base = lookupLibBase(lib);
        if (base == 0) {
            return null;
        }
        if (!Platform.win32) {
            Map<String, ProcReader.ElfSymbolInfo> symbols = ProcReader.readElf(lib);
            for (Map.Entry<String, ProcReader.ElfSymbolInfo> entry : symbols.entrySet()) {
                long symbolAddress = entry.getValue().offset + base;
                cacheSymbol(lib, entry.getKey(), symbolAddress);
                if (symbolAddress == address) {
                    return entry.getKey();
                }
            }
        } else {
            ExportDirectoryTable table = getExport(lib);
            if (table == null) {
                return null;
            }
            for (int i = 0; i < table.getNumberOfNamePointers(); i++) {
                short ordinal = table.getExportOrdinal(i);
                String name = table.getExportName(i);
                long symbolAddress = base + table.getExportAddress(ordinal);
                cacheSymbol(lib, name, symbolAddress);
                if (symbolAddress == address) {
                    return name;
                }
            }
        }
        return null;
    }

    private static final Map<String, Long> getAllBases() {
        Object2LongOpenHashMap<String> rebuiltBases = new Object2LongOpenHashMap<>();
        Map<String, ArrayList<ProcReader.MemoryMapping>> maps = parseProcMaps();
        for (Map.Entry<String, ArrayList<ProcReader.MemoryMapping>> entry : maps.entrySet()) {
            long base = getBase(entry.getValue());
            if (base != 0) {
                rebuiltBases.put(entry.getKey(), base);
            }
        }
        bases.clear();
        bases.putAll(rebuiltBases);
        return Collections.unmodifiableMap(new HashMap<>(bases));
    }

    private static final long lookupLibBase(String lib) {
        if (lib == null) {
            return 0;
        }
        if (!Paths.get(lib).isAbsolute()) {
            lib = toAbsoluteLibPath(lib);
        }
        long _try = bases.getLong(lib);
        if (_try != 0) {
            return _try;
        }
        Map<String, ArrayList<ProcReader.MemoryMapping>> maps = parseProcMaps();
        ArrayList<ProcReader.MemoryMapping> mappings = maps.get(lib);
        if (mappings == null) {
            return 0;
        }
        _try = getBase(mappings);
        if (_try != 0) {
            bases.put(lib, _try);
            return _try;
        }
        Logger.error(Logger.MAIN, "Cannot find base of ".concat(lib).concat("!"));
        return 0;
    }

    private static final long getBase(ArrayList<ProcReader.MemoryMapping> mappings) {
        if (mappings == null) {
            return 0;
        }
        long base = Long.MAX_VALUE;
        for (ProcReader.MemoryMapping mapping : mappings) {
            String start = mapping.addressRangeStart;
            if (start.startsWith("0x") || start.startsWith("0X")) {
                start = start.substring(2);
            }
            base = Math.min(Long.parseLong(start, 16), base);
        }
        return base == Long.MAX_VALUE ? 0 : base;
    }
}
