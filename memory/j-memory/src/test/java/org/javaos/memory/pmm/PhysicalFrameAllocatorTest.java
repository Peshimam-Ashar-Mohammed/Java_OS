package org.javaos.memory.pmm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class PhysicalFrameAllocatorTest {

    @Test
    void allocatesOnlyFromUsableRegionsAndKeepsFrameZeroReserved() {
        List<LimineMemmapEntry> map = List.of(
                new LimineMemmapEntry(0x0000L, 0x4000L, LimineMemmapType.USABLE),      // frames 0..3 (0 reserved -> 3 free)
                new LimineMemmapEntry(0x4000L, 0x4000L, LimineMemmapType.RESERVED),    // frames 4..7 reserved
                new LimineMemmapEntry(0x8100L, 0x2F00L, LimineMemmapType.USABLE)       // rounds to 0x9000..0xB000 -> 2 free
        );

        PhysicalFrameAllocator pmm = new PhysicalFrameAllocator(0xC000L, map);
        assertEquals(12, pmm.totalFrames());
        assertEquals(5, pmm.freeFrames());

        OptionalLong f1 = pmm.allocateFrame();
        OptionalLong f2 = pmm.allocateFrame();
        OptionalLong f3 = pmm.allocateFrame();
        OptionalLong f4 = pmm.allocateFrame();
        OptionalLong f5 = pmm.allocateFrame();
        assertEquals(0x1000L, f1.orElseThrow());
        assertEquals(0x2000L, f2.orElseThrow());
        assertEquals(0x3000L, f3.orElseThrow());
        assertEquals(0x9000L, f4.orElseThrow());
        assertEquals(0xA000L, f5.orElseThrow());
        assertTrue(pmm.allocateFrame().isEmpty());

        pmm.freeFrame(0x2000L);
        assertEquals(1, pmm.freeFrames());
        assertEquals(0x2000L, pmm.allocateFrame().orElseThrow());
    }

    @Test
    void rejectsDoubleFreeFrameZeroMisalignedAndOutOfRange() {
        PhysicalFrameAllocator pmm = new PhysicalFrameAllocator(
                0x4000L,
                List.of(new LimineMemmapEntry(0x1000L, 0x2000L, LimineMemmapType.USABLE)));

        assertThrows(IllegalStateException.class, () -> pmm.freeFrame(0x1000L)); // already free
        assertThrows(IllegalArgumentException.class, () -> pmm.freeFrame(0x0L)); // reserved frame 0
        assertThrows(IllegalArgumentException.class, () -> pmm.freeFrame(0x1080L)); // unaligned
        assertThrows(IllegalArgumentException.class, () -> pmm.freeFrame(0x10000L)); // out of range
    }
}
