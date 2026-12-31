package org.javaos.kernel.mem;

import org.javaos.kernel.boot.LimineBoot;

/**
 * Pure-Java bare-metal 4 KiB physical page-frame allocator (PMM) compiled by J-AOT.
 *
 * <p>Uses a 16 KiB bitmap in kernel {@code .bss} (1 bit per 4 KiB frame, covering up to 512 MiB
 * of physical RAM). Bit {@code 1} = reserved/allocated, bit {@code 0} = free. All frames start
 * reserved; only strictly page-aligned frames inside Limine {@code USABLE} (type 0) regions
 * are unlocked. Frame {@code 0} ({@code 0x0}) is permanently reserved.</p>
 *
 * <p>{@code .bss} layout relative to {@code UnsafeMemory.bssBase()}:</p>
 * <ul>
 *   <li>{@code +0x0000..+0x3FFF} (16 KiB): frame bitmap (131,072 frames = 512 MiB)</li>
 *   <li>{@code +0x4000}: {@code usableFrames} (long)</li>
 *   <li>{@code +0x4008}: {@code freeFrames} (long)</li>
 *   <li>{@code +0x4010}: {@code maxFrames} (long)</li>
 *   <li>{@code +0x4018}: {@code hintFrame} (long)</li>
 * </ul>
 */
public final class BareMetalPmm {

    private BareMetalPmm() {
    }

    /** Initializes bitmap from Limine's live memory map; returns total memmap entry count. */
    public static long initFromLimine() {
        long bss = UnsafeMemory.bssBase();
        long maxFrames = 131072L; // 16 KiB * 8 bits = 512 MiB
        long bitmapWords = 2048L; // 16 KiB / 8 bytes

        // Mark all frames reserved (0xFFFF_FFFF_FFFF_FFFF)
        long w = 0L;
        while (w < bitmapWords) {
            UnsafeMemory.writeLong(bss + (w << 3), -1L);
            w = w + 1L;
        }

        UnsafeMemory.writeLong(bss + 0x4000L, 0L);        // usableFrames
        UnsafeMemory.writeLong(bss + 0x4008L, 0L);        // freeFrames
        UnsafeMemory.writeLong(bss + 0x4010L, maxFrames); // maxFrames
        UnsafeMemory.writeLong(bss + 0x4018L, 1L);        // hintFrame (skip frame 0)

        long response = LimineBoot.getMemmapResponse();
        if (response == 0L) {
            return 0L;
        }

        long entryCount = UnsafeMemory.readLong(response + 8L);
        long entriesPtr = UnsafeMemory.readLong(response + 16L);
        long usableFrames = 0L;

        long i = 0L;
        while (i < entryCount) {
            long entryPtr = UnsafeMemory.readLong(entriesPtr + (i << 3));
            long base = UnsafeMemory.readLong(entryPtr);
            long length = UnsafeMemory.readLong(entryPtr + 8L);
            long type = UnsafeMemory.readLong(entryPtr + 16L);

            if (type == 0L) { // LIMINE_MEMMAP_USABLE only
                long alignedBase = (base + 0xFFFL) & ~0xFFFL;
                long end = (base + length) & ~0xFFFL;
                if (end > alignedBase) {
                    long firstFrame = alignedBase >>> 12;
                    long lastFrame = end >>> 12;
                    if (lastFrame > maxFrames) {
                        lastFrame = maxFrames;
                    }
                    long frame = firstFrame;
                    while (frame < lastFrame) {
                        if (frame != 0L) {
                            if (isBitSet(bss, frame)) {
                                clearBit(bss, frame);
                                usableFrames = usableFrames + 1L;
                            }
                        }
                        frame = frame + 1L;
                    }
                }
            }
            i = i + 1L;
        }

        UnsafeMemory.writeLong(bss + 0x4000L, usableFrames);
        UnsafeMemory.writeLong(bss + 0x4008L, usableFrames);
        return entryCount;
    }

    /** Allocates a single free 4 KiB physical frame; returns {@code 0L} on exhaustion. */
    public static long allocFrame() {
        long bss = UnsafeMemory.bssBase();
        long free = UnsafeMemory.readLong(bss + 0x4008L);
        if (free <= 0L) {
            return 0L;
        }

        long maxFrames = UnsafeMemory.readLong(bss + 0x4010L);
        long hint = UnsafeMemory.readLong(bss + 0x4018L);
        long frame = hint;
        while (frame < maxFrames) {
            if (!isBitSet(bss, frame)) {
                setBit(bss, frame);
                UnsafeMemory.writeLong(bss + 0x4008L, free - 1L);
                UnsafeMemory.writeLong(bss + 0x4018L, frame + 1L);
                return frame << 12;
            }
            frame = frame + 1L;
        }

        frame = 1L;
        while (frame < hint) {
            if (!isBitSet(bss, frame)) {
                setBit(bss, frame);
                UnsafeMemory.writeLong(bss + 0x4008L, free - 1L);
                UnsafeMemory.writeLong(bss + 0x4018L, frame + 1L);
                return frame << 12;
            }
            frame = frame + 1L;
        }

        return 0L;
    }

    /**
     * Frees a previously allocated 4 KiB frame.
     *
     * @return {@code 0} on success, {@code -1} on misaligned/out-of-range/frame-0/double-free.
     */
    public static int freeFrame(long physicalAddress) {
        if ((physicalAddress & 0xFFFL) != 0L) {
            return -1;
        }
        long bss = UnsafeMemory.bssBase();
        long frame = physicalAddress >>> 12;
        long maxFrames = UnsafeMemory.readLong(bss + 0x4010L);
        if (frame <= 0L || frame >= maxFrames) {
            return -1;
        }
        if (!isBitSet(bss, frame)) {
            return -1; // Double free rejected!
        }
        clearBit(bss, frame);
        long free = UnsafeMemory.readLong(bss + 0x4008L);
        UnsafeMemory.writeLong(bss + 0x4008L, free + 1L);
        long hint = UnsafeMemory.readLong(bss + 0x4018L);
        if (frame < hint) {
            UnsafeMemory.writeLong(bss + 0x4018L, frame);
        }
        return 0;
    }

    public static long usableFrames() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + 0x4000L);
    }

    public static long freeFrames() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + 0x4008L);
    }

    public static long allocatedFrames() {
        long usable = usableFrames();
        long free = freeFrames();
        return usable - free;
    }

    private static boolean isBitSet(long bss, long frame) {
        long byteAddr = bss + (frame >>> 3);
        int b = UnsafeMemory.readByte(byteAddr);
        int mask = 1 << ((int) (frame & 7L));
        return (b & mask) != 0;
    }

    private static void setBit(long bss, long frame) {
        long byteAddr = bss + (frame >>> 3);
        int b = UnsafeMemory.readByte(byteAddr);
        int mask = 1 << ((int) (frame & 7L));
        UnsafeMemory.writeByte(byteAddr, b | mask);
    }

    private static void clearBit(long bss, long frame) {
        long byteAddr = bss + (frame >>> 3);
        int b = UnsafeMemory.readByte(byteAddr);
        int mask = 1 << ((int) (frame & 7L));
        UnsafeMemory.writeByte(byteAddr, b & ~mask);
    }
}
