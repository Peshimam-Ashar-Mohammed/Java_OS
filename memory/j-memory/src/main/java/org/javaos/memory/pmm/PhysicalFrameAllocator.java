package org.javaos.memory.pmm;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;

/**
 * Bitmap-backed 4 KiB physical page-frame allocator (PMM) initialized from a Limine memory map.
 *
 * <p>All frames start marked as <b>used/reserved</b>. Only completely contained, page-aligned
 * 4 KiB frames inside {@link LimineMemmapType#USABLE} regions are freed for allocation.
 * Physical frame {@code 0} ({@code 0x0}) is permanently reserved to guard against null pointers.</p>
 */
public final class PhysicalFrameAllocator {

    public static final long FRAME_SIZE = 0x1000L;

    private final long[] bitmap; // 1 = used/reserved, 0 = free
    private final long totalFrames;
    private long freeFrames;
    private long nextHintFrame;

    public PhysicalFrameAllocator(long maxPhysicalBytes, List<LimineMemmapEntry> memoryMap) {
        Objects.requireNonNull(memoryMap, "memoryMap must not be null");
        if (maxPhysicalBytes <= 0) {
            throw new IllegalArgumentException("maxPhysicalBytes must be > 0");
        }
        this.totalFrames = maxPhysicalBytes / FRAME_SIZE;
        if (totalFrames == 0) {
            throw new IllegalArgumentException("maxPhysicalBytes must cover at least one 4 KiB frame");
        }
        int words = (int) ((totalFrames + 63L) / 64L);
        this.bitmap = new long[words];
        Arrays.fill(bitmap, -1L); // Mark every frame reserved by default
        this.freeFrames = 0L;

        for (LimineMemmapEntry entry : memoryMap) {
            if (!entry.isUsable() || entry.length() == 0L) {
                continue;
            }
            long startAddr = alignUp(entry.base(), FRAME_SIZE);
            long endAddr = alignDown(entry.endExclusive(), FRAME_SIZE);
            if (Long.compareUnsigned(endAddr, startAddr) <= 0) {
                continue;
            }
            long firstFrame = Long.divideUnsigned(startAddr, FRAME_SIZE);
            long lastFrameExclusive = Math.min(totalFrames, Long.divideUnsigned(endAddr, FRAME_SIZE));
            for (long frame = firstFrame; frame < lastFrameExclusive; frame++) {
                if (frame == 0L) {
                    continue; // Always keep physical address 0 reserved
                }
                if (isBitSet(frame)) {
                    clearBit(frame);
                    freeFrames++;
                }
            }
        }
    }

    /**
     * Allocates a single free 4 KiB physical frame and returns its physical base address.
     */
    public OptionalLong allocateFrame() {
        if (freeFrames == 0L) {
            return OptionalLong.empty();
        }
        for (long i = 0; i < totalFrames; i++) {
            long frame = (nextHintFrame + i) % totalFrames;
            if (!isBitSet(frame)) {
                setBit(frame);
                freeFrames--;
                nextHintFrame = (frame + 1L) % totalFrames;
                return OptionalLong.of(frame * FRAME_SIZE);
            }
        }
        return OptionalLong.empty();
    }

    /**
     * Frees a previously allocated 4 KiB physical frame. Rejects misaligned, out-of-range,
     * frame-0, and double-free attempts.
     */
    public void freeFrame(long physicalAddress) {
        if ((physicalAddress & (FRAME_SIZE - 1L)) != 0L) {
            throw new IllegalArgumentException(
                    "Physical address is not 4 KiB aligned: 0x" + Long.toHexString(physicalAddress));
        }
        long frame = Long.divideUnsigned(physicalAddress, FRAME_SIZE);
        if (frame == 0L) {
            throw new IllegalArgumentException("Physical frame 0 (0x0) is permanently reserved");
        }
        if (frame >= totalFrames) {
            throw new IllegalArgumentException(
                    "Physical frame out of range: 0x" + Long.toHexString(physicalAddress));
        }
        if (!isBitSet(frame)) {
            throw new IllegalStateException(
                    "Double free detected for physical frame 0x" + Long.toHexString(physicalAddress));
        }
        clearBit(frame);
        freeFrames++;
        if (frame < nextHintFrame) {
            nextHintFrame = frame;
        }
    }

    public long totalFrames() {
        return totalFrames;
    }

    public long freeFrames() {
        return freeFrames;
    }

    public long usedFrames() {
        return totalFrames - freeFrames;
    }

    private boolean isBitSet(long frame) {
        int word = (int) (frame >>> 6);
        long mask = 1L << (frame & 63L);
        return (bitmap[word] & mask) != 0L;
    }

    private void setBit(long frame) {
        int word = (int) (frame >>> 6);
        bitmap[word] |= (1L << (frame & 63L));
    }

    private void clearBit(long frame) {
        int word = (int) (frame >>> 6);
        bitmap[word] &= ~(1L << (frame & 63L));
    }

    private static long alignUp(long value, long alignment) {
        long mask = alignment - 1L;
        return (value + mask) & ~mask;
    }

    private static long alignDown(long value, long alignment) {
        return value & ~(alignment - 1L);
    }
}
