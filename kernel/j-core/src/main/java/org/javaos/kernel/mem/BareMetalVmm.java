package org.javaos.kernel.mem;

import org.javaos.kernel.boot.LimineBoot;
import org.javaos.kernel.cpu.Cpu;

/**
 * Pure-Java bare-metal x86_64 4-level page-table manager (VMM) compiled by J-AOT.
 *
 * <p>Operates directly on the active {@code CR3} PML4 hierarchy through Limine's
 * Higher-Half Direct Map (HHDM). Allocates missing intermediate page tables from
 * {@link BareMetalPmm} and refuses to overwrite already-present leaf mappings.</p>
 */
public final class BareMetalVmm {

    private BareMetalVmm() {
    }

    /**
     * Maps a 4 KiB virtual page to a 4 KiB physical frame with the specified page-table flags.
     *
     * @return {@code 0} on success, {@code -1} on alignment error, OOM, huge-page collision,
     *         or if a present leaf mapping already exists.
     */
    public static int mapPage(long virtualAddress, long physicalAddress, long flags) {
        if (((virtualAddress | physicalAddress) & 0xFFFL) != 0L) {
            return -1;
        }
        long hhdm = LimineBoot.getHhdmOffset();
        long pml4Phys = Cpu.readCr3() & 0x000F_FFFF_FFFF_F000L;

        int pml4Idx = (int) ((virtualAddress >>> 39) & 0x1FFL);
        int pdptIdx = (int) ((virtualAddress >>> 30) & 0x1FFL);
        int pdIdx = (int) ((virtualAddress >>> 21) & 0x1FFL);
        int ptIdx = (int) ((virtualAddress >>> 12) & 0x1FFL);

        long pdptPhys = ensureNextTable(pml4Phys, pml4Idx, hhdm);
        if (pdptPhys == 0L) {
            return -1;
        }
        long pdPhys = ensureNextTable(pdptPhys, pdptIdx, hhdm);
        if (pdPhys == 0L) {
            return -1;
        }
        long ptPhys = ensureNextTable(pdPhys, pdIdx, hhdm);
        if (ptPhys == 0L) {
            return -1;
        }

        long ptEntryAddr = (ptPhys + hhdm) + ((long) ptIdx << 3);
        long existing = UnsafeMemory.readLong(ptEntryAddr);
        if ((existing & 1L) != 0L) {
            return -1; // Never silently overwrite an existing kernel mapping!
        }

        long newEntry = (physicalAddress & 0x000F_FFFF_FFFF_F000L) | flags | 1L;
        UnsafeMemory.writeLong(ptEntryAddr, newEntry);
        Cpu.invlpg(virtualAddress);
        return 0;
    }

    /**
     * Unmaps a present 4 KiB leaf page and invalidates its TLB entry.
     *
     * @return the previously mapped physical address, or {@code 0L} if unmapped.
     */
    public static long unmapPage(long virtualAddress) {
        long hhdm = LimineBoot.getHhdmOffset();
        long pml4Phys = Cpu.readCr3() & 0x000F_FFFF_FFFF_F000L;

        long pdptPhys = nextTablePhys(pml4Phys, (int) ((virtualAddress >>> 39) & 0x1FFL), hhdm);
        if (pdptPhys == 0L) {
            return 0L;
        }
        long pdPhys = nextTablePhys(pdptPhys, (int) ((virtualAddress >>> 30) & 0x1FFL), hhdm);
        if (pdPhys == 0L) {
            return 0L;
        }
        long ptPhys = nextTablePhys(pdPhys, (int) ((virtualAddress >>> 21) & 0x1FFL), hhdm);
        if (ptPhys == 0L) {
            return 0L;
        }

        long ptEntryAddr = (ptPhys + hhdm) + (((virtualAddress >>> 12) & 0x1FFL) << 3);
        long existing = UnsafeMemory.readLong(ptEntryAddr);
        if ((existing & 1L) == 0L) {
            return 0L;
        }
        UnsafeMemory.writeLong(ptEntryAddr, 0L);
        Cpu.invlpg(virtualAddress);
        return existing & 0x000F_FFFF_FFFF_F000L;
    }

    /**
     * Walks the active 4-level page tables to translate {@code virtualAddress} to a physical address.
     *
     * @return physical address including page offset, or {@code 0L} if not present.
     */
    public static long translate(long virtualAddress) {
        long hhdm = LimineBoot.getHhdmOffset();
        long pml4Phys = Cpu.readCr3() & 0x000F_FFFF_FFFF_F000L;

        long pdptPhys = nextTablePhys(pml4Phys, (int) ((virtualAddress >>> 39) & 0x1FFL), hhdm);
        if (pdptPhys == 0L) {
            return 0L;
        }
        long pdPhys = nextTablePhys(pdptPhys, (int) ((virtualAddress >>> 30) & 0x1FFL), hhdm);
        if (pdPhys == 0L) {
            return 0L;
        }
        long ptPhys = nextTablePhys(pdPhys, (int) ((virtualAddress >>> 21) & 0x1FFL), hhdm);
        if (ptPhys == 0L) {
            return 0L;
        }

        long ptEntry = UnsafeMemory.readLong((ptPhys + hhdm) + (((virtualAddress >>> 12) & 0x1FFL) << 3));
        if ((ptEntry & 1L) == 0L) {
            return 0L;
        }
        return (ptEntry & 0x000F_FFFF_FFFF_F000L) | (virtualAddress & 0xFFFL);
    }

    /**
     * Demand-paging callback invoked directly by the x86_64 {@code #PF} IDT handler
     * exclusively for the dedicated self-test page ({@code 0xFFFF_FFFF_9000_1000}).
     */
    public static void handleTestPageFault(long faultAddress) {
        long pageBase = faultAddress & ~0xFFFL;
        long frame = BareMetalPmm.allocFrame();
        if (frame != 0L) {
            // PRESENT | WRITABLE | NO_EXECUTE (1 | 2 | (1L << 63))
            long flags = 3L | (1L << 63);
            mapPage(pageBase, frame, flags);
        }
    }

    private static long ensureNextTable(long tablePhys, int index, long hhdm) {
        long entryAddr = (tablePhys + hhdm) + ((long) index << 3);
        long entry = UnsafeMemory.readLong(entryAddr);
        if ((entry & 1L) != 0L) {
            if ((entry & 0x80L) != 0L) {
                return 0L; // Huge page encountered; do not descend
            }
            return entry & 0x000F_FFFF_FFFF_F000L;
        }
        long newTablePhys = BareMetalPmm.allocFrame();
        if (newTablePhys == 0L) {
            return 0L;
        }
        long newTableVirt = newTablePhys + hhdm;
        long i = 0L;
        while (i < 512L) {
            UnsafeMemory.writeLong(newTableVirt + (i << 3), 0L);
            i = i + 1L;
        }
        // Intermediate table: PRESENT | WRITABLE (0x03)
        UnsafeMemory.writeLong(entryAddr, (newTablePhys & 0x000F_FFFF_FFFF_F000L) | 3L);
        return newTablePhys;
    }

    private static long nextTablePhys(long tablePhys, int index, long hhdm) {
        long entry = UnsafeMemory.readLong((tablePhys + hhdm) + ((long) index << 3));
        if ((entry & 1L) == 0L || (entry & 0x80L) != 0L) {
            return 0L;
        }
        return entry & 0x000F_FFFF_FFFF_F000L;
    }
}
