package org.javaos.kernel.interrupt;

import org.javaos.kernel.boot.LimineBoot;
import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Pure-Java ACPI RSDP / RSDT / XSDT / MADT parser compiled by J-AOT.
 *
 * <p>Consumes Limine's RSDP response, locates the MADT ({@code "APIC"}) table, and extracts
 * the primary I/O APIC physical address, ID, GSI base, and Interrupt Source Overrides (ISOs)
 * for legacy IRQs (such as PS/2 keyboard IRQ1 and COM1 serial IRQ4).</p>
 *
 * <p>State stored in {@code .bss} starting at {@code bssBase() + 0x6000}:</p>
 * <ul>
 *   <li>{@code +0x00}: {@code discovered} (1 if MADT &amp; IOAPIC found)</li>
 *   <li>{@code +0x08}: {@code ioapicPhys} (long)</li>
 *   <li>{@code +0x10}: {@code ioapicId} (long)</li>
 *   <li>{@code +0x18}: {@code ioapicGsiBase} (long)</li>
 *   <li>{@code +0x20}: {@code irq1Gsi} (default 1)</li>
 *   <li>{@code +0x28}: {@code irq1Flags} (MADT MPS INTI flags)</li>
 *   <li>{@code +0x30}: {@code irq4Gsi} (default 4)</li>
 *   <li>{@code +0x38}: {@code irq4Flags}</li>
 *   <li>{@code +0x40}: {@code isoCount}</li>
 *   <li>{@code +0x48}: {@code acpiRevision}</li>
 *   <li>{@code +0x50}: {@code irq12Gsi} (default 12)</li>
 *   <li>{@code +0x58}: {@code irq12Flags}</li>
 * </ul>
 */
public final class AcpiMadt {

    public static final long STATE_OFFSET = 0x6000L;
    public static final long IOAPIC_STATE_OFFSET = 0x6060L;
    private static final long MAP_CURSOR_OFFSET = 0x6050L;

    /** Dedicated virtual window for mapping ACPI tables (RSDP/XSDT/RSDT/MADT). */
    public static final long ACPI_VIRT_BASE = 0xFFFF_FFFF_B010_0000L;
    private static final long ACPI_SLOT_STRIDE = 0x2000L; // 8 KiB per mapping (handles page-crossing tables)

    /** {@code "RSD PTR "} in little-endian 64-bit integer form. */
    public static final long RSDP_SIGNATURE = 0x2052_5450_2044_5352L;

    /** {@code "APIC"} (MADT) in little-endian 32-bit integer form. */
    public static final int MADT_SIGNATURE = 0x4349_5041;

    private AcpiMadt() {
    }

    /** Discovers MADT/IOAPIC from Limine's RSDP. Returns {@code 0} on success, negative on error. */
    public static int discover() {
        long s = UnsafeMemory.bssBase() + STATE_OFFSET;
        UnsafeMemory.writeLong(s + 0x00L, 0L);
        UnsafeMemory.writeLong(s + 0x08L, 0L);
        UnsafeMemory.writeLong(s + 0x10L, 0L);
        UnsafeMemory.writeLong(s + 0x18L, 0L);
        UnsafeMemory.writeLong(s + 0x20L, 1L); // default GSI for IRQ1
        UnsafeMemory.writeLong(s + 0x28L, 0L);
        UnsafeMemory.writeLong(s + 0x30L, 4L); // default GSI for IRQ4
        UnsafeMemory.writeLong(s + 0x38L, 0L);
        UnsafeMemory.writeLong(s + 0x40L, 0L);
        UnsafeMemory.writeLong(s + 0x48L, 0L);
        UnsafeMemory.writeLong(s + 0x50L, 12L);
        UnsafeMemory.writeLong(s + 0x58L, 0L);
        UnsafeMemory.writeLong(UnsafeMemory.bssBase() + MAP_CURSOR_OFFSET, 0L);

        long resp = LimineBoot.getRsdpResponse();
        if (resp == 0L) {
            return -1;
        }
        long rsdpAddr = UnsafeMemory.readLong(resp + 8L);
        if (rsdpAddr == 0L) {
            return -2;
        }
        long hhdm = LimineBoot.getHhdmOffset();
        long rsdpVirt = mapAcpiTable(rsdpAddr, hhdm);
        if (rsdpVirt == 0L) {
            return -7;
        }

        long sig = UnsafeMemory.readLong(rsdpVirt);
        if (sig != RSDP_SIGNATURE) {
            return -3;
        }
        int revision = UnsafeMemory.readByte(rsdpVirt + 15L);
        UnsafeMemory.writeLong(s + 0x48L, revision);

        long madtVirt = 0L;
        if (revision >= 2) {
            long xsdtPhys = UnsafeMemory.readLong(rsdpVirt + 24L);
            if (xsdtPhys != 0L) {
                long xsdtVirt = mapAcpiTable(xsdtPhys, hhdm);
                if (xsdtVirt != 0L) {
                    madtVirt = findMadtInXsdt(xsdtVirt, hhdm);
                }
            }
        }
        if (madtVirt == 0L) {
            long rsdtPhys = ((long) UnsafeMemory.readInt(rsdpVirt + 16L)) & 0xFFFF_FFFFL;
            if (rsdtPhys != 0L) {
                long rsdtVirt = mapAcpiTable(rsdtPhys, hhdm);
                if (rsdtVirt != 0L) {
                    madtVirt = findMadtInRsdt(rsdtVirt, hhdm);
                }
            }
        }
        if (madtVirt == 0L) {
            return -4;
        }

        int madtLength = UnsafeMemory.readInt(madtVirt + 4L);
        if (madtLength < 44) {
            return -5;
        }

        int foundIoapic = 0;
        long isoCount = 0L;
        int offset = 44;
        while (offset + 2 <= madtLength) {
            int entryType = UnsafeMemory.readByte(madtVirt + offset);
            int entryLen = UnsafeMemory.readByte(madtVirt + offset + 1);
            if (entryLen < 2 || offset + entryLen > madtLength) {
                break;
            }
            if (entryType == 1 && entryLen >= 12 && foundIoapic == 0) {
                // I/O APIC entry
                int ioapicId = UnsafeMemory.readByte(madtVirt + offset + 2);
                long ioapicPhys = ((long) UnsafeMemory.readInt(madtVirt + offset + 4)) & 0xFFFF_FFFFL;
                long gsiBase = ((long) UnsafeMemory.readInt(madtVirt + offset + 8)) & 0xFFFF_FFFFL;
                UnsafeMemory.writeLong(s + 0x08L, ioapicPhys);
                UnsafeMemory.writeLong(s + 0x10L, ioapicId);
                UnsafeMemory.writeLong(s + 0x18L, gsiBase);
                foundIoapic = 1;
            } else if (entryType == 2 && entryLen >= 10) {
                // Interrupt Source Override (ISO)
                int bus = UnsafeMemory.readByte(madtVirt + offset + 2);
                int sourceIrq = UnsafeMemory.readByte(madtVirt + offset + 3);
                long gsi = ((long) UnsafeMemory.readInt(madtVirt + offset + 4)) & 0xFFFF_FFFFL;
                int flagsLo = UnsafeMemory.readByte(madtVirt + offset + 8);
                int flagsHi = UnsafeMemory.readByte(madtVirt + offset + 9);
                int flags = flagsLo | (flagsHi << 8);
                if (bus == 0) {
                    if (sourceIrq == 1) {
                        UnsafeMemory.writeLong(s + 0x20L, gsi);
                        UnsafeMemory.writeLong(s + 0x28L, flags);
                    } else if (sourceIrq == 4) {
                        UnsafeMemory.writeLong(s + 0x30L, gsi);
                        UnsafeMemory.writeLong(s + 0x38L, flags);
                    } else if (sourceIrq == 12) {
                        UnsafeMemory.writeLong(s + 0x50L, gsi);
                        UnsafeMemory.writeLong(s + 0x58L, flags);
                    }
                }
                isoCount = isoCount + 1L;
            }
            offset = offset + entryLen;
        }

        UnsafeMemory.writeLong(s + 0x40L, isoCount);
        if (foundIoapic == 0) {
            return -6;
        }
        UnsafeMemory.writeLong(s + 0x00L, 1L);
        return 0;
    }

    private static long findMadtInXsdt(long xsdtVirt, long hhdm) {
        int len = UnsafeMemory.readInt(xsdtVirt + 4L);
        if (len < 36) {
            return 0L;
        }
        int entries = (len - 36) / 8;
        int i = 0;
        while (i < entries) {
            long tablePhys = UnsafeMemory.readLong(xsdtVirt + 36L + (long) i * 8L);
            if (tablePhys != 0L) {
                long tableVirt = mapAcpiTable(tablePhys, hhdm);
                if (tableVirt != 0L && UnsafeMemory.readInt(tableVirt) == MADT_SIGNATURE) {
                    return tableVirt;
                }
            }
            i = i + 1;
        }
        return 0L;
    }

    private static long findMadtInRsdt(long rsdtVirt, long hhdm) {
        int len = UnsafeMemory.readInt(rsdtVirt + 4L);
        if (len < 36) {
            return 0L;
        }
        int entries = (len - 36) / 4;
        int i = 0;
        while (i < entries) {
            long tablePhys = ((long) UnsafeMemory.readInt(rsdtVirt + 36L + (long) i * 4L)) & 0xFFFF_FFFFL;
            if (tablePhys != 0L) {
                long tableVirt = mapAcpiTable(tablePhys, hhdm);
                if (tableVirt != 0L && UnsafeMemory.readInt(tableVirt) == MADT_SIGNATURE) {
                    return tableVirt;
                }
            }
            i = i + 1;
        }
        return 0L;
    }

    /**
     * Maps 8 KiB covering {@code addr} (converting from HHDM virtual address to physical if needed)
     * into the dedicated read-only ACPI window so tables work even when omitted from HHDM.
     */
    private static long mapAcpiTable(long addr, long hhdm) {
        long phys = addr;
        if ((phys & 0xFFFF_0000_0000_0000L) != 0L) {
            phys = phys - hhdm;
        }
        long pageBase = phys & ~0xFFFL;
        long pageOff = phys & 0xFFFL;

        long cursorAddr = UnsafeMemory.bssBase() + MAP_CURSOR_OFFSET;
        long slot = UnsafeMemory.readLong(cursorAddr);
        if (slot >= 64L) {
            return 0L;
        }
        UnsafeMemory.writeLong(cursorAddr, slot + 1L);

        long virtBase = ACPI_VIRT_BASE + slot * ACPI_SLOT_STRIDE;
        long roNx = 1L | (1L << 63); // PRESENT | NO_EXECUTE (read-only)
        if (BareMetalVmm.mapPage(virtBase, pageBase, roNx) != 0) {
            return 0L;
        }
        if (BareMetalVmm.mapPage(virtBase + 0x1000L, pageBase + 0x1000L, roNx) != 0) {
            return 0L;
        }
        return virtBase + pageOff;
    }

    public static int isDiscovered() {
        if (UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET) != 0L) {
            return 1;
        }
        return 0;
    }

    public static long ioapicPhys() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x08L);
    }

    public static long ioapicId() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x10L);
    }

    public static long ioapicGsiBase() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x18L);
    }

    public static long irq1Gsi() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x20L);
    }

    public static int irq1Flags() {
        return (int) UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x28L);
    }

    public static long irq4Gsi() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x30L);
    }

    public static int irq4Flags() {
        return (int) UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x38L);
    }

    public static long irq12Gsi() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x50L);
    }

    public static int irq12Flags() {
        return (int) UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x58L);
    }

    public static long isoCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x40L);
    }

    public static long acpiRevision() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFFSET + 0x48L);
    }
}
