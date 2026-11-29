package com.winlator.cmod.execution;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Lightweight, read-only Windows PE inspection used to create per-game execution plans.
 *
 * This is deliberately a planner, not a binary translator. Windows executables still require
 * the Windows compatibility backend. Import-table inspection is advisory because games can
 * load graphics APIs dynamically or delegate them to other modules.
 */
public final class GameExecutionRouter {
    private static final long MAX_IMPORT_DESCRIPTORS = 4096;
    private static final int IMAGE_FILE_MACHINE_I386 = 0x014c;
    private static final int IMAGE_FILE_MACHINE_AMD64 = 0x8664;
    private static final int IMAGE_FILE_MACHINE_ARM64 = 0xaa64;
    private static final int IMAGE_FILE_MACHINE_ARM64EC = 0xa641;
    private static final int IMAGE_FILE_MACHINE_ARM64X = 0xa64e;

    private GameExecutionRouter() {}

    public enum Architecture {
        X86, X86_64, ARM64, ARM64EC, ARM64X, UNKNOWN
    }

    public static final class Inspection {
        public final boolean validPe;
        public final Architecture architecture;
        public final int machine;
        public final Set<String> graphicsApis;
        public final String diagnostic;

        private Inspection(boolean validPe, Architecture architecture, int machine,
                           Set<String> graphicsApis, String diagnostic) {
            this.validPe = validPe;
            this.architecture = architecture;
            this.machine = machine;
            this.graphicsApis = Collections.unmodifiableSet(new LinkedHashSet<>(graphicsApis));
            this.diagnostic = diagnostic == null ? "" : diagnostic;
        }
    }

    public static final class Plan {
        public final String routeId;
        public final String architecture;
        public final boolean windowsCompatibilityRequired;
        public final boolean cpuTranslationRequired;
        public final String cpuPath;
        public final String graphicsPath;
        public final String confidence;
        public final String explanation;

        private Plan(String routeId, String architecture, boolean windowsCompatibilityRequired,
                     boolean cpuTranslationRequired, String cpuPath, String graphicsPath,
                     String confidence, String explanation) {
            this.routeId = routeId;
            this.architecture = architecture;
            this.windowsCompatibilityRequired = windowsCompatibilityRequired;
            this.cpuTranslationRequired = cpuTranslationRequired;
            this.cpuPath = cpuPath;
            this.graphicsPath = graphicsPath;
            this.confidence = confidence;
            this.explanation = explanation;
        }

        public String toDesktopMetadata() {
            return "nxforgeExecutionRoute=" + routeId + "\n"
                    + "nxforgeArchitecture=" + architecture + "\n"
                    + "nxforgeWindowsCompatibility=" + windowsCompatibilityRequired + "\n"
                    + "nxforgeCpuTranslation=" + cpuTranslationRequired + "\n"
                    + "nxforgeCpuPath=" + cpuPath + "\n"
                    + "nxforgeGraphicsPath=" + graphicsPath + "\n"
                    + "nxforgeRouteConfidence=" + confidence + "\n";
        }

        public String toUserSummary() {
            return "Execution route: " + routeId
                    + "\nExecutable: " + architecture
                    + "\nCPU path: " + cpuPath
                    + "\nGraphics path: " + graphicsPath
                    + "\nWindows API compatibility: required"
                    + "\nDetection: " + confidence
                    + "\n\n" + explanation;
        }
    }

    public static Plan inspectAndPlan(File executable, String[] supportedAbis) {
        Inspection inspection = inspect(executable);
        boolean arm64Host = containsAbi(supportedAbis, "arm64-v8a") || containsAbi(supportedAbis, "aarch64");
        if (!inspection.validPe) {
            return new Plan("windows-compatibility-unclassified", "Unknown", true, true,
                    "runtime default (architecture not detected)", "runtime default",
                    "low", "The file could not be positively identified as a supported Windows PE executable. "
                    + "The compatibility runtime may still attempt to launch it, but no automatic CPU or graphics recommendation is safe.");
        }

        boolean translation = arm64Host && (inspection.architecture == Architecture.X86
                || inspection.architecture == Architecture.X86_64
                || inspection.architecture == Architecture.ARM64EC
                || inspection.architecture == Architecture.ARM64X);
        String cpuPath;
        switch (inspection.architecture) {
            case X86: cpuPath = arm64Host ? "32-bit x86 translation + Windows API compatibility" : "host-dependent x86 compatibility"; break;
            case X86_64: cpuPath = arm64Host ? "64-bit x86 translation + Windows API compatibility" : "host-dependent x64 compatibility"; break;
            case ARM64: cpuPath = "ARM64 instruction path + Windows API compatibility"; break;
            case ARM64EC: cpuPath = "ARM64EC mixed-ABI compatibility path"; break;
            case ARM64X: cpuPath = "ARM64X hybrid-ABI compatibility path"; break;
            default: cpuPath = "runtime default";
        }

        String graphicsPath = chooseGraphicsPath(inspection.graphicsApis);
        String route = "windows-" + inspection.architecture.name().toLowerCase(Locale.ROOT) + "-compat";
        String detail = "This executable is still a Windows program. Wine/Windows API compatibility remains required; "
                + (translation ? "the ARM64 Android host also needs a compatible x86 CPU translation path. " :
                "the detected instruction set does not require x86 translation on an ARM64 host. ")
                + "Graphics DLL imports are clues only; dynamically loaded APIs and engine plug-ins may change the actual requirements.";
        return new Plan(route, inspection.architecture.name(), true, translation, cpuPath,
                graphicsPath, inspection.graphicsApis.isEmpty() ? "architecture-only" : "PE-import-hints", detail);
    }

    public static Inspection inspect(File executable) {
        if (executable == null || !executable.isFile() || !executable.canRead()) {
            return invalid("Executable is missing or unreadable.");
        }
        try (RandomAccessFile file = new RandomAccessFile(executable, "r")) {
            if (file.length() < 0x40 || readU16(file, 0) != 0x5a4d) return invalid("Missing DOS MZ header.");
            long peOffset = readU32(file, 0x3c);
            if (!isRangeValid(peOffset, 24, file.length()) || readU32(file, peOffset) != 0x00004550L) {
                return invalid("Missing or invalid PE signature.");
            }

            int machine = readU16(file, peOffset + 4);
            int sectionCount = readU16(file, peOffset + 6);
            int optionalSize = readU16(file, peOffset + 20);
            long optionalOffset = peOffset + 24;
            if (sectionCount > 96 || !isRangeValid(optionalOffset, optionalSize, file.length())) {
                return invalid("Invalid PE section or optional-header bounds.");
            }

            Architecture architecture = architectureFor(machine);
            if (architecture == Architecture.UNKNOWN) return invalid("Unsupported PE machine type: 0x" + Integer.toHexString(machine));

            int optionalMagic = readU16(file, optionalOffset);
            boolean pe32Plus = optionalMagic == 0x20b;
            if (!pe32Plus && optionalMagic != 0x10b) return invalid("Unsupported PE optional-header format.");

            long sizeOfHeaders = optionalSize >= 64 ? readU32(file, optionalOffset + 60) : 0;
            long directoryOffset = optionalOffset + (pe32Plus ? 112 : 96);
            long importRva = optionalSize >= (pe32Plus ? 128 : 112)
                    ? readU32(file, directoryOffset + 8) : 0;

            long sectionTableOffset = optionalOffset + optionalSize;
            long requiredSectionsBytes = (long) sectionCount * 40L;
            if (!isRangeValid(sectionTableOffset, requiredSectionsBytes, file.length())) {
                return invalid("Invalid PE section table.");
            }
            long[] virtualAddress = new long[sectionCount];
            long[] virtualSize = new long[sectionCount];
            long[] rawOffset = new long[sectionCount];
            long[] rawSize = new long[sectionCount];
            for (int i = 0; i < sectionCount; i++) {
                long section = sectionTableOffset + (long) i * 40L;
                virtualSize[i] = readU32(file, section + 8);
                virtualAddress[i] = readU32(file, section + 12);
                rawSize[i] = readU32(file, section + 16);
                rawOffset[i] = readU32(file, section + 20);
            }

            Set<String> graphics = new LinkedHashSet<>();
            if (importRva > 0) {
                long importOffset = rvaToOffset(importRva, sizeOfHeaders, virtualAddress,
                        virtualSize, rawOffset, rawSize);
                if (importOffset >= 0) readGraphicsImports(file, importOffset, sizeOfHeaders,
                        virtualAddress, virtualSize, rawOffset, rawSize, graphics);
            }
            return new Inspection(true, architecture, machine, graphics, "");
        } catch (IOException | RuntimeException error) {
            return invalid("PE inspection failed: " + error.getClass().getSimpleName());
        }
    }

    private static void readGraphicsImports(RandomAccessFile file, long importOffset, long sizeOfHeaders,
                                            long[] va, long[] vs, long[] raw, long[] rawSize,
                                            Set<String> graphics) throws IOException {
        long length = file.length();
        for (int i = 0; i < MAX_IMPORT_DESCRIPTORS; i++) {
            long descriptor = importOffset + i * 20L;
            if (!isRangeValid(descriptor, 20, length)) return;
            long originalThunk = readU32(file, descriptor);
            long timeDateStamp = readU32(file, descriptor + 4);
            long forwarderChain = readU32(file, descriptor + 8);
            long nameRva = readU32(file, descriptor + 12);
            long firstThunk = readU32(file, descriptor + 16);
            if ((originalThunk | timeDateStamp | forwarderChain | nameRva | firstThunk) == 0) return;
            long nameOffset = rvaToOffset(nameRva, sizeOfHeaders, va, vs, raw, rawSize);
            if (nameOffset < 0) continue;
            String library = readAsciiZ(file, nameOffset, 260).toLowerCase(Locale.ROOT);
            if (library.equals("d3d12.dll") || library.equals("d3d12core.dll")) graphics.add("Direct3D 12");
            else if (library.equals("d3d11.dll") || library.equals("d3d10.dll")
                    || library.equals("d3d10_1.dll") || library.equals("d3d10core.dll")
                    || library.equals("d3d9.dll")) graphics.add("Direct3D 9/10/11");
            else if (library.equals("d3d8.dll") || library.equals("ddraw.dll")) graphics.add("Legacy Direct3D");
            else if (library.equals("opengl32.dll")) graphics.add("OpenGL");
            else if (library.equals("vulkan-1.dll")) graphics.add("Vulkan");
        }
    }

    private static String chooseGraphicsPath(Set<String> graphics) {
        boolean dx12 = graphics.contains("Direct3D 12");
        boolean dxLegacy = graphics.contains("Direct3D 9/10/11");
        boolean old = graphics.contains("Legacy Direct3D");
        if (dx12 && dxLegacy) return "VKD3D + DXVK candidates (per-API; verify game modules)";
        if (dx12) return "VKD3D candidate (Direct3D 12)";
        if (dxLegacy) return "DXVK candidate (Direct3D 9/10/11)";
        if (old) return "legacy Direct3D compatibility path";
        if (graphics.contains("Vulkan")) return "Vulkan path";
        if (graphics.contains("OpenGL")) return "OpenGL path";
        return "runtime default (no graphics API identified in static imports)";
    }

    private static Architecture architectureFor(int machine) {
        switch (machine) {
            case IMAGE_FILE_MACHINE_I386: return Architecture.X86;
            case IMAGE_FILE_MACHINE_AMD64: return Architecture.X86_64;
            case IMAGE_FILE_MACHINE_ARM64: return Architecture.ARM64;
            case IMAGE_FILE_MACHINE_ARM64EC: return Architecture.ARM64EC;
            case IMAGE_FILE_MACHINE_ARM64X: return Architecture.ARM64X;
            default: return Architecture.UNKNOWN;
        }
    }

    private static long rvaToOffset(long rva, long sizeOfHeaders, long[] va,
                                    long[] vs, long[] raw, long[] rawSize) {
        if (rva < 0) return -1;
        if (rva < sizeOfHeaders) return rva;
        for (int i = 0; i < va.length; i++) {
            long span = Math.max(vs[i], rawSize[i]);
            if (rva >= va[i] && rva - va[i] < span) {
                long delta = rva - va[i];
                if (delta >= rawSize[i]) return -1;
                return raw[i] + delta;
            }
        }
        return -1;
    }

    private static String readAsciiZ(RandomAccessFile file, long offset, int max) throws IOException {
        StringBuilder value = new StringBuilder();
        long length = file.length();
        for (int i = 0; i < max && offset + i < length; i++) {
            int b = (readByteAt(file, offset + i));
            if (b == 0) break;
            if (b < 0x20 || b > 0x7e) return "";
            value.append((char) b);
        }
        return value.toString();
    }

    private static int readByteAt(RandomAccessFile file, long offset) throws IOException {
        file.seek(offset);
        return file.readUnsignedByte();
    }

    private static int readU16(RandomAccessFile file, long offset) throws IOException {
        file.seek(offset);
        return file.readUnsignedByte() | (file.readUnsignedByte() << 8);
    }

    private static long readU32(RandomAccessFile file, long offset) throws IOException {
        file.seek(offset);
        return (file.readUnsignedByte() & 0xffL)
                | ((file.readUnsignedByte() & 0xffL) << 8)
                | ((file.readUnsignedByte() & 0xffL) << 16)
                | ((file.readUnsignedByte() & 0xffL) << 24);
    }

    private static boolean isRangeValid(long offset, long size, long fileLength) {
        return offset >= 0 && size >= 0 && offset <= fileLength && size <= fileLength - offset;
    }

    private static boolean containsAbi(String[] abis, String wanted) {
        if (abis == null) return false;
        for (String abi : abis) if (wanted.equalsIgnoreCase(abi)) return true;
        return false;
    }

    private static Inspection invalid(String reason) {
        return new Inspection(false, Architecture.UNKNOWN, 0, Collections.emptySet(), reason);
    }
}
