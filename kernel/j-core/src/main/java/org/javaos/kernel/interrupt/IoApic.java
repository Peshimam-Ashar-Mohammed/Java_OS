package org.javaos.kernel.interrupt;

import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Pure-Java x86_64 I/O APIC driver (<b>J-IOAPIC</b>) compiled by J-AOT.
 *
 * <p>Uses the physical address discovered from ACPI MADT ({@link AcpiMadt}), maps its 4 KiB
 * register page uncacheable at {@link #IOAPIC_VIRT_BASE}, masks all redirection entries, and
 * programs explicit hardware IRQ routes (PS/2 keyboard IRQ1 -> vector 33, COM1 IRQ4 -> vector 36,
 * PS/2 auxiliary IRQ12 -> vector 44).</p>
 */
public final class IoApic {

    /** Dedicated virtual address for I/O APIC MMIO registers (4 KiB UC page). */
    public static final long IOAPIC_VIRT_BASE = 0xFFFF_FFFF_B000_1000L;

    public static final int IOREGSEL_OFFSET = 0x00;
    public static final int IOWIN_OFFSET = 0x10;

    public static final int REG_ID = 0x00;
    public static final int REG_VER = 0x01;
    public static final int REG_REDIR_BASE = 0x10;

    public static final int MASK_BIT = 1 << 16;
    public static final int ACTIVE_LOW_BIT = 1 << 13;
    public static final int LEVEL_TRIGGER_BIT = 1 << 15;

    public static final int KEYBOARD_VECTOR = 33;
    public static final int SERIAL_COM1_VECTOR = 36;
    public static final int PS2_MOUSE_VECTOR = 44;

    private IoApic() {
    }

    /** Initializes I/O APIC from ACPI MADT discovery, masking all pins initially. */
    public static int init() {
        long s = UnsafeMemory.bssBase() + AcpiMadt.IOAPIC_STATE_OFFSET;
        UnsafeMemory.writeLong(s + 0x00L, 0L); // enabled
        UnsafeMemory.writeLong(s + 0x08L, 0L); // maxRedir
        UnsafeMemory.writeLong(s + 0x10L, 0L); // version

        if (AcpiMadt.isDiscovered() == 0) {
            return -1;
        }
        long phys = AcpiMadt.ioapicPhys() & ~0xFFFL;
        if (phys == 0L) {
            return -2;
        }
        // PRESENT | WRITABLE | PWT | PCD | NO_EXECUTE
        long mmioFlags = 0x1BL | (1L << 63);
        int mapped = BareMetalVmm.mapPage(IOAPIC_VIRT_BASE, phys, mmioFlags);
        if (mapped != 0) {
            return -3;
        }

        int verReg = readReg(REG_VER);
        int version = verReg & 0xFF;
        int maxRedir = ((verReg >>> 16) & 0xFF) + 1;
        UnsafeMemory.writeLong(s + 0x08L, maxRedir);
        UnsafeMemory.writeLong(s + 0x10L, version);

        // Mask all redirection entries safely before routing selected IRQs
        int pin = 0;
        while (pin < maxRedir) {
            maskPin(pin);
            pin = pin + 1;
        }

        UnsafeMemory.writeLong(s + 0x00L, 1L);
        return 0;
    }

    /**
     * Routes a Global System Interrupt (GSI) to an IDT vector on the specified destination Local APIC ID.
     *
     * @param gsi       global system interrupt number
     * @param vector    target IDT vector ({@code 32..254})
     * @param isoFlags  MADT MPS INTI flags (bits 0..1 polarity, bits 2..3 trigger)
     * @param apicId    destination Local APIC ID
     */
    public static int routeGsi(long gsi, int vector, int isoFlags, int apicId) {
        if (isEnabled() == 0) {
            return -1;
        }
        long base = AcpiMadt.ioapicGsiBase();
        long pinLong = gsi - base;
        if (pinLong < 0L || pinLong >= maxRedirEntries()) {
            return -2;
        }
        int pin = (int) pinLong;
        int low = vector & 0xFF;
        int polarity = isoFlags & 0x03;
        if (polarity == 3) {
            low = low | ACTIVE_LOW_BIT;
        }
        int trigger = (isoFlags >>> 2) & 0x03;
        if (trigger == 3) {
            low = low | LEVEL_TRIGGER_BIT;
        }
        int high = (apicId & 0xFF) << 24;

        writeReg(REG_REDIR_BASE + pin * 2 + 1, high);
        writeReg(REG_REDIR_BASE + pin * 2, low);
        return 0;
    }

    public static void maskPin(int pin) {
        int reg = REG_REDIR_BASE + pin * 2;
        int low = readReg(reg);
        writeReg(reg, low | MASK_BIT);
    }

    public static int readReg(int reg) {
        UnsafeMemory.writeInt(IOAPIC_VIRT_BASE + IOREGSEL_OFFSET, reg);
        return UnsafeMemory.readInt(IOAPIC_VIRT_BASE + IOWIN_OFFSET);
    }

    public static void writeReg(int reg, int value) {
        UnsafeMemory.writeInt(IOAPIC_VIRT_BASE + IOREGSEL_OFFSET, reg);
        UnsafeMemory.writeInt(IOAPIC_VIRT_BASE + IOWIN_OFFSET, value);
    }

    public static int isEnabled() {
        if (UnsafeMemory.readLong(UnsafeMemory.bssBase() + AcpiMadt.IOAPIC_STATE_OFFSET) != 0L) {
            return 1;
        }
        return 0;
    }

    public static long maxRedirEntries() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + AcpiMadt.IOAPIC_STATE_OFFSET + 0x08L);
    }

    public static long version() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + AcpiMadt.IOAPIC_STATE_OFFSET + 0x10L);
    }
}
