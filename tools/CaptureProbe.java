// Standalone check for the capture-exclusion path used by StreamProof and the
// HUD overlay. Answers one question: does SetWindowDisplayAffinity actually take
// on a plain window, and on a layered (UpdateLayeredWindow) window like the one
// HudOverlay creates?
//
// Run: java --enable-native-access=ALL-UNNAMED tools/CaptureProbe.java
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

public final class CaptureProbe {

    private static final int WS_EX_LAYERED = 0x00080000;
    private static final int WS_EX_TOPMOST = 0x00000008;
    private static final int WS_EX_TOOLWINDOW = 0x00000080;
    private static final int WS_EX_NOACTIVATE = 0x08000000;
    private static final int WS_POPUP = 0x80000000;

    private static final int ULW_ALPHA = 0x00000002;
    private static final int WDA_EXCLUDEFROMCAPTURE = 0x11;
    private static final int WDA_NONE = 0x0;

    private static MemorySegment wide(Arena arena, String text) {
        MemorySegment segment = arena.allocate((text.length() + 1) * 2L);
        for (int i = 0; i < text.length(); i++) {
            segment.setAtIndex(JAVA_SHORT, i, (short) text.charAt(i));
        }
        return segment;
    }

    public static void main(String[] args) throws Throwable {
        Linker linker = Linker.nativeLinker();
        try (Arena arena = Arena.ofConfined()) {
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", arena);
            SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32", arena);
            SymbolLookup gdi32 = SymbolLookup.libraryLookup("gdi32", arena);

            MethodHandle getModule = linker.downcallHandle(
                    kernel32.find("GetModuleHandleW").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, ADDRESS));
            MethodHandle createWindow = linker.downcallHandle(
                    user32.find("CreateWindowExW").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT,
                            JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT,
                            ADDRESS, ADDRESS, ADDRESS, ADDRESS));
            MethodHandle setAffinity = linker.downcallHandle(
                    user32.find("SetWindowDisplayAffinity").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
            MethodHandle getDc = linker.downcallHandle(
                    user32.find("GetDC").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, ADDRESS));
            MethodHandle releaseDc = linker.downcallHandle(
                    user32.find("ReleaseDC").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
            MethodHandle createCompatibleDc = linker.downcallHandle(
                    gdi32.find("CreateCompatibleDC").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, ADDRESS));
            MethodHandle selectObject = linker.downcallHandle(
                    gdi32.find("SelectObject").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
            MethodHandle createDib = linker.downcallHandle(
                    gdi32.find("CreateDIBSection").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_INT, ADDRESS,
                            ADDRESS, JAVA_INT));
            MethodHandle updateLayered = linker.downcallHandle(
                    user32.find("UpdateLayeredWindow").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS,
                            ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT));
            MethodHandle showWindow = linker.downcallHandle(
                    user32.find("ShowWindow").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
            MethodHandle getLastError = linker.downcallHandle(
                    kernel32.find("GetLastError").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT));

            MemorySegment hInstance = (MemorySegment) getModule.invokeWithArguments(MemorySegment.NULL);
            MemorySegment cls = wide(arena, "STATIC");

            // --- plain window ---
            long plain = hwnd(createWindow, cls, wide(arena, "plain probe"), 0, hInstance);
            report("plain  ", plain, setAffinity, getLastError);

            // --- layered window, exactly the style HudOverlay uses ---
            int ex = WS_EX_LAYERED | WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE;
            long layered = hwnd(createWindow, cls, wide(arena, "layered probe"), ex, hInstance);
            if (layered != 0L) {
                paintLayered(arena, layered, getDc, releaseDc, createCompatibleDc,
                        selectObject, createDib, updateLayered);
                showWindow.invokeWithArguments(MemorySegment.ofAddress(layered), 4);
                report("layered", layered, setAffinity, getLastError);
            } else {
                System.out.println("layered: window creation failed");
            }
        }
    }

    private static long hwnd(MethodHandle createWindow, MemorySegment cls,
                             MemorySegment title, int exStyle, MemorySegment hInstance)
            throws Throwable {
        Object created = createWindow.invokeWithArguments(
                exStyle, cls, title,
                // STATIC needs WS_POPUP or it will not show over a game.
                exStyle == 0 ? 0 : WS_POPUP | 0x10000000,
                40, 40, 320, 140,
                MemorySegment.NULL, MemorySegment.NULL, hInstance, MemorySegment.NULL);
        return ((MemorySegment) created).address();
    }

    /** One opaque-ish ARGB frame through UpdateLayeredWindow, like the HUD overlay. */
    private static void paintLayered(Arena arena, long hwnd,
                                     MethodHandle getDc, MethodHandle releaseDc,
                                     MethodHandle createCompatibleDc, MethodHandle selectObject,
                                     MethodHandle createDib, MethodHandle updateLayered)
            throws Throwable {
        int width = 320;
        int height = 140;
        int stride = width * 4;

        MemorySegment header = arena.allocate(40);
        header.set(JAVA_INT, 0, 40);          // biSize
        header.set(JAVA_INT, 4, width);       // biWidth
        header.set(JAVA_INT, 8, -height);     // biHeight, top-down
        header.set(JAVA_SHORT, 12, (short) 1);   // biPlanes
        header.set(JAVA_SHORT, 14, (short) 32);  // biBitCount
        header.set(JAVA_INT, 16, 0);          // BI_RGB
        header.set(JAVA_INT, 20, stride * height);

        MemorySegment bitsOut = arena.allocate(ADDRESS);
        MemorySegment screen = (MemorySegment) getDc.invokeWithArguments(MemorySegment.NULL);
        MemorySegment memDc = (MemorySegment) createCompatibleDc.invokeWithArguments(screen);
        MemorySegment dib = (MemorySegment) createDib.invokeWithArguments(
                memDc, header, 0, bitsOut, MemorySegment.NULL, 0);
        selectObject.invokeWithArguments(memDc, dib);

        MemorySegment bits = bitsOut.get(ADDRESS, 0).reinterpret(stride * height);
        for (int i = 0; i < stride * height; i += 4) {
            bits.set(JAVA_BYTE, i, (byte) 0x80);      // B
            bits.set(JAVA_BYTE, i + 1, (byte) 0x20);  // G
            bits.set(JAVA_BYTE, i + 2, (byte) 0x20);  // R
            bits.set(JAVA_BYTE, i + 3, (byte) 0x80);  // A
        }

        MemorySegment destination = arena.allocate(8);
        destination.set(JAVA_INT, 0, 60);
        destination.set(JAVA_INT, 4, 60);
        MemorySegment size = arena.allocate(8);
        size.set(JAVA_INT, 0, width);
        size.set(JAVA_INT, 4, height);
        MemorySegment source = arena.allocate(8);
        MemorySegment blend = arena.allocate(4);
        blend.set(JAVA_BYTE, 0, (byte) 0);   // AC_SRC_OVER
        blend.set(JAVA_BYTE, 1, (byte) 0);
        blend.set(JAVA_BYTE, 2, (byte) 255);
        blend.set(JAVA_BYTE, 3, (byte) 1);   // AC_SRC_ALPHA

        Object ok = updateLayered.invokeWithArguments(
                MemorySegment.ofAddress(hwnd), screen, destination, size, memDc, source,
                0, blend, ULW_ALPHA);
        System.out.println("  UpdateLayeredWindow=" + (((Number) ok).intValue() != 0));
        releaseDc.invokeWithArguments(MemorySegment.NULL, screen);
    }

    private static void report(String label, long hwnd, MethodHandle setAffinity,
                               MethodHandle getLastError) throws Throwable {
        if (hwnd == 0L) {
            System.out.println(label + ": window creation failed");
            return;
        }
        MemorySegment h = MemorySegment.ofAddress(hwnd);
        int excluded = ((Number) setAffinity.invokeWithArguments(h, WDA_EXCLUDEFROMCAPTURE)).intValue();
        int error = excluded != 0 ? 0
                : ((Number) getLastError.invokeWithArguments()).intValue();
        int restored = ((Number) setAffinity.invokeWithArguments(h, WDA_NONE)).intValue();
        System.out.println(label + ": hwnd=" + Long.toHexString(hwnd)
                + " exclude=" + (excluded != 0)
                + (excluded != 0 ? "" : " error=" + error)
                + " restore=" + (restored != 0));
    }
}
