package org.javaos.memory.vmm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VirtualMemoryTest {

    @Test
    void extractsFourLevelPagingIndicesForHigherHalfAddress() {
        VirtualAddress va = new VirtualAddress(0xFFFF_FFFF_8000_1234L);
        assertEquals(511, va.pml4Index());
        assertEquals(510, va.pdptIndex());
        assertEquals(0, va.pdIndex());
        assertEquals(1, va.ptIndex());
        assertEquals(0x234, va.pageOffset());
    }

    @Test
    void rejectsNonCanonicalVirtualAddress() {
        assertFalse(VirtualAddress.isCanonical(0x0001_0000_0000_0000L));
        assertThrows(IllegalArgumentException.class, () -> new VirtualAddress(0x0001_0000_0000_0000L));
    }

    @Test
    void pageTableEntryEncodesAddressAndFlagsCleanly() {
        long flags = PageTableFlags.combine(
                PageTableFlags.PRESENT,
                PageTableFlags.WRITABLE,
                PageTableFlags.NO_EXECUTE);
        PageTableEntry entry = PageTableEntry.of(0x0020_3000L, flags);

        assertTrue(entry.isPresent());
        assertTrue(entry.isWritable());
        assertFalse(entry.isUserAccessible());
        assertTrue(entry.isNoExecute());
        assertEquals(0x0020_3000L, entry.physicalAddress());

        PageTable table = new PageTable();
        table.set(42, entry);
        assertEquals(entry.raw(), table.get(42).raw());
        table.clear();
        assertFalse(table.get(42).isPresent());
    }

    @Test
    void rejectsMisalignedPageTablePhysicalAddress() {
        assertThrows(IllegalArgumentException.class,
                () -> PageTableEntry.of(0x1234L, PageTableFlags.PRESENT));
    }
}
