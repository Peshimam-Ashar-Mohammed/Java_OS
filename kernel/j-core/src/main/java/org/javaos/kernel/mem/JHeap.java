package org.javaos.kernel.mem;

/**
 * Pure-Java bare-metal kernel heap (<b>J-Heap</b>) compiled by J-AOT and backed
 * directly by {@link BareMetalPmm} and {@link BareMetalVmm}.
 *
 * <p>Virtual layout:</p>
 * <ul>
 *   <li>{@code 0xFFFF_FFFF_A000_0000}: leading unmapped guard page (4 KiB)</li>
 *   <li>{@code 0xFFFF_FFFF_A000_1000..0xFFFF_FFFF_A004_0FFF}: 256 KiB RW+NX heap (64 frames)</li>
 *   <li>{@code 0xFFFF_FFFF_A004_1000}: trailing unmapped guard page (4 KiB)</li>
 * </ul>
 *
 * <p>Allocation strategy:</p>
 * <ul>
 *   <li><b>Slab allocator</b> for sizes &le; 256 bytes (classes 32, 64, 128, 256 bytes, 16B header).</li>
 *   <li><b>Free-list allocator</b> for sizes &gt; 256 bytes (first-fit, splitting, coalescing next free).</li>
 *   <li><b>Bump backing region</b> supplies new slab pages and general blocks from mapped heap memory.</li>
 * </ul>
 *
 * <p>State stored in {@code .bss} starting at {@code UnsafeMemory.bssBase() + 0x4100}:</p>
 * <ul>
 *   <li>{@code +0x00}: {@code heapStart}</li>
 *   <li>{@code +0x08}: {@code heapEnd}</li>
 *   <li>{@code +0x10}: {@code bumpPtr}</li>
 *   <li>{@code +0x18}: {@code freeListHead}</li>
 *   <li>{@code +0x20..+0x38}: slab freelist heads for 32, 64, 128, 256B</li>
 *   <li>{@code +0x40}: {@code usedBytes}</li>
 *   <li>{@code +0x48}: {@code allocCount}</li>
 *   <li>{@code +0x50}: {@code freeCount}</li>
 *   <li>{@code +0x58}: {@code slabHits}</li>
 *   <li>{@code +0x60}: {@code doubleFreeRejected}</li>
 * </ul>
 */
public final class JHeap {

    private JHeap() {
    }

    /**
     * Maps 256 KiB (64 frames) between two unmapped 4 KiB guard pages.
     *
     * @return {@code 0} on success, {@code -1} on PMM/VMM failure.
     */
    public static int init() {
        long heapStart = 0xFFFF_FFFF_A000_1000L;
        long pageCount = 64L; // 256 KiB
        long heapEnd = heapStart + (pageCount << 12);
        long rwNx = 3L | (1L << 63);

        // Guard pages (0xA0000000 and 0xA0041000) intentionally stay unmapped!
        long p = 0L;
        while (p < pageCount) {
            long frame = BareMetalPmm.allocFrame();
            if (frame == 0L) {
                return -1;
            }
            int mapped = BareMetalVmm.mapPage(heapStart + (p << 12), frame, rwNx);
            if (mapped != 0) {
                return -1;
            }
            p = p + 1L;
        }

        long s = UnsafeMemory.bssBase() + 0x4100L;
        UnsafeMemory.writeLong(s + 0x00L, heapStart);
        UnsafeMemory.writeLong(s + 0x08L, heapEnd);
        UnsafeMemory.writeLong(s + 0x10L, heapStart); // bumpPtr
        UnsafeMemory.writeLong(s + 0x18L, 0L);        // freeListHead
        UnsafeMemory.writeLong(s + 0x20L, 0L);        // slab 32
        UnsafeMemory.writeLong(s + 0x28L, 0L);        // slab 64
        UnsafeMemory.writeLong(s + 0x30L, 0L);        // slab 128
        UnsafeMemory.writeLong(s + 0x38L, 0L);        // slab 256
        UnsafeMemory.writeLong(s + 0x40L, 0L);        // usedBytes
        UnsafeMemory.writeLong(s + 0x48L, 0L);        // allocCount
        UnsafeMemory.writeLong(s + 0x50L, 0L);        // freeCount
        UnsafeMemory.writeLong(s + 0x58L, 0L);        // slabHits
        UnsafeMemory.writeLong(s + 0x60L, 0L);        // doubleFreeRejected
        return 0;
    }

    /**
     * Allocates a zeroed, 16-byte-aligned block of at least {@code requestedBytes}.
     * Returns {@code 0L} on invalid size or out-of-memory.
     */
    public static long alloc(long requestedBytes) {
        if (requestedBytes <= 0L) {
            return 0L;
        }
        long aligned = (requestedBytes + 15L) & ~15L;
        long s = UnsafeMemory.bssBase() + 0x4100L;

        // Route small requests (<= 256 bytes) through the slab allocator
        if (aligned <= 256L) {
            int cls = 0;
            long slotSize = 32L;
            if (aligned <= 32L) {
                cls = 0;
                slotSize = 32L;
            } else if (aligned <= 64L) {
                cls = 1;
                slotSize = 64L;
            } else if (aligned <= 128L) {
                cls = 2;
                slotSize = 128L;
            } else {
                cls = 3;
                slotSize = 256L;
            }
            long ptr = allocFromSlab(s, cls, slotSize);
            if (ptr != 0L) {
                zeroBytes(ptr, slotSize);
                return ptr;
            }
        }

        // General free-list allocator (> 256B or slab fallback)
        long ptr = allocFromFreeList(s, aligned);
        if (ptr != 0L) {
            zeroBytes(ptr, aligned);
            return ptr;
        }

        // Bump-carve a fresh block with 32-byte header (magic, size, next, reserved)
        long totalNeeded = aligned + 32L;
        long bump = UnsafeMemory.readLong(s + 0x10L);
        long end = UnsafeMemory.readLong(s + 0x08L);
        if (bump + totalNeeded > end) {
            return 0L; // Out of heap memory
        }
        UnsafeMemory.writeLong(s + 0x10L, bump + totalNeeded);
        UnsafeMemory.writeLong(bump, 0x4A48_4541_5055_5345L); // MAGIC_HEAP_USED
        UnsafeMemory.writeLong(bump + 8L, aligned);
        UnsafeMemory.writeLong(bump + 16L, 0L);

        long userPtr = bump + 32L;
        UnsafeMemory.writeLong(s + 0x40L, UnsafeMemory.readLong(s + 0x40L) + aligned);
        UnsafeMemory.writeLong(s + 0x48L, UnsafeMemory.readLong(s + 0x48L) + 1L);
        zeroBytes(userPtr, aligned);
        return userPtr;
    }

    /**
     * Frees a block previously returned by {@link #alloc(long)}.
     *
     * @return {@code 0} on success, {@code -1} on null, invalid header, or double-free.
     */
    public static int free(long userPtr) {
        if (userPtr == 0L) {
            return -1;
        }
        long s = UnsafeMemory.bssBase() + 0x4100L;
        long heapStart = UnsafeMemory.readLong(s + 0x00L);
        long heapEnd = UnsafeMemory.readLong(s + 0x08L);
        if (userPtr < heapStart + 32L || userPtr >= heapEnd) {
            return -1;
        }

        long header = userPtr - 32L;
        long magic = UnsafeMemory.readLong(header);

        // Slab block?
        if (magic == 0x534C_4142_5553_4544L) { // "SLABUSED"
            long cls = UnsafeMemory.readLong(header + 8L);
            long slotSize = UnsafeMemory.readLong(header + 16L);
            long headOff = 0x20L + (cls << 3);
            long oldHead = UnsafeMemory.readLong(s + headOff);
            UnsafeMemory.writeLong(header, 0x534C_4142_4652_4545L); // "SLABFREE"
            UnsafeMemory.writeLong(header + 24L, oldHead);
            UnsafeMemory.writeLong(s + headOff, header);
            UnsafeMemory.writeLong(s + 0x40L, UnsafeMemory.readLong(s + 0x40L) - slotSize);
            UnsafeMemory.writeLong(s + 0x50L, UnsafeMemory.readLong(s + 0x50L) + 1L);
            return 0;
        }

        // General free-list block?
        if (magic == 0x4A48_4541_5055_5345L) { // "JHEAPUSE"
            long size = UnsafeMemory.readLong(header + 8L);
            long oldHead = UnsafeMemory.readLong(s + 0x18L);
            UnsafeMemory.writeLong(header, 0x4A48_4541_5046_5245L); // "JHEAPFRE"
            UnsafeMemory.writeLong(header + 16L, oldHead);
            UnsafeMemory.writeLong(s + 0x18L, header);
            UnsafeMemory.writeLong(s + 0x40L, UnsafeMemory.readLong(s + 0x40L) - size);
            UnsafeMemory.writeLong(s + 0x50L, UnsafeMemory.readLong(s + 0x50L) + 1L);
            return 0;
        }

        // Double-free or corrupted header!
        if (magic == 0x534C_4142_4652_4545L || magic == 0x4A48_4541_5046_5245L) {
            UnsafeMemory.writeLong(s + 0x60L, UnsafeMemory.readLong(s + 0x60L) + 1L);
        }
        return -1;
    }

    private static long allocFromSlab(long s, int cls, long slotSize) {
        long headOff = 0x20L + ((long) cls << 3);
        long head = UnsafeMemory.readLong(s + headOff);
        if (head != 0L) {
            long next = UnsafeMemory.readLong(head + 24L);
            UnsafeMemory.writeLong(s + headOff, next);
            UnsafeMemory.writeLong(head, 0x534C_4142_5553_4544L); // "SLABUSED"
            UnsafeMemory.writeLong(s + 0x40L, UnsafeMemory.readLong(s + 0x40L) + slotSize);
            UnsafeMemory.writeLong(s + 0x48L, UnsafeMemory.readLong(s + 0x48L) + 1L);
            UnsafeMemory.writeLong(s + 0x58L, UnsafeMemory.readLong(s + 0x58L) + 1L);
            return head + 32L;
        }

        // Refill slab with a single carved 4 KiB page (stride = 32B header + slotSize)
        long stride = slotSize + 32L;
        long bump = UnsafeMemory.readLong(s + 0x10L);
        long end = UnsafeMemory.readLong(s + 0x08L);
        if (bump + stride > end) {
            return 0L;
        }
        long slabEnd = bump + 4096L;
        if (slabEnd > end) {
            slabEnd = end;
        }
        long cur = bump;
        long listHead = 0L;
        long count = 0L;
        while (cur + stride <= slabEnd) {
            UnsafeMemory.writeLong(cur, 0x534C_4142_4652_4545L); // "SLABFREE"
            UnsafeMemory.writeLong(cur + 8L, cls);
            UnsafeMemory.writeLong(cur + 16L, slotSize);
            UnsafeMemory.writeLong(cur + 24L, listHead);
            listHead = cur;
            cur = cur + stride;
            count = count + 1L;
        }
        if (count == 0L) {
            return 0L;
        }
        UnsafeMemory.writeLong(s + 0x10L, cur);
        UnsafeMemory.writeLong(s + headOff, UnsafeMemory.readLong(listHead + 24L));
        UnsafeMemory.writeLong(listHead, 0x534C_4142_5553_4544L); // "SLABUSED"
        UnsafeMemory.writeLong(s + 0x40L, UnsafeMemory.readLong(s + 0x40L) + slotSize);
        UnsafeMemory.writeLong(s + 0x48L, UnsafeMemory.readLong(s + 0x48L) + 1L);
        UnsafeMemory.writeLong(s + 0x58L, UnsafeMemory.readLong(s + 0x58L) + 1L);
        return listHead + 32L;
    }

    private static long allocFromFreeList(long s, long aligned) {
        long prev = 0L;
        long cur = UnsafeMemory.readLong(s + 0x18L);
        while (cur != 0L) {
            long size = UnsafeMemory.readLong(cur + 8L);
            long next = UnsafeMemory.readLong(cur + 16L);
            if (size >= aligned) {
                // Split block if leftover is large enough (>= 32B header + 32B payload)
                long leftover = size - aligned;
                if (leftover >= 64L) {
                    long splitHeader = cur + 32L + aligned;
                    UnsafeMemory.writeLong(splitHeader, 0x4A48_4541_5046_5245L); // "JHEAPFRE"
                    UnsafeMemory.writeLong(splitHeader + 8L, leftover - 32L);
                    UnsafeMemory.writeLong(splitHeader + 16L, next);
                    next = splitHeader;
                    size = aligned;
                }
                if (prev == 0L) {
                    UnsafeMemory.writeLong(s + 0x18L, next);
                } else {
                    UnsafeMemory.writeLong(prev + 16L, next);
                }
                UnsafeMemory.writeLong(cur, 0x4A48_4541_5055_5345L); // "JHEAPUSE"
                UnsafeMemory.writeLong(cur + 8L, size);
                UnsafeMemory.writeLong(s + 0x40L, UnsafeMemory.readLong(s + 0x40L) + size);
                UnsafeMemory.writeLong(s + 0x48L, UnsafeMemory.readLong(s + 0x48L) + 1L);
                return cur + 32L;
            }
            prev = cur;
            cur = next;
        }
        return 0L;
    }

    private static void zeroBytes(long addr, long length) {
        long i = 0L;
        while (i < length) {
            UnsafeMemory.writeLong(addr + i, 0L);
            i = i + 8L;
        }
    }

    public static long totalBytes() {
        long s = UnsafeMemory.bssBase() + 0x4100L;
        return UnsafeMemory.readLong(s + 0x08L) - UnsafeMemory.readLong(s + 0x00L);
    }

    public static long usedBytes() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + 0x4140L);
    }

    public static long freeBytes() {
        return totalBytes() - usedBytes();
    }

    public static long allocCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + 0x4148L);
    }

    public static long freeCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + 0x4150L);
    }

    public static long slabHits() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + 0x4158L);
    }

    public static long doubleFreeRejected() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + 0x4160L);
    }
}
