package org.javaos.memory.pmm;

/**
 * Memory region types defined by the Limine boot protocol ({@code limine.h}).
 */
public enum LimineMemmapType {
    USABLE(0),
    RESERVED(1),
    ACPI_RECLAIMABLE(2),
    ACPI_NVS(3),
    BAD_MEMORY(4),
    BOOTLOADER_RECLAIMABLE(5),
    EXECUTABLE_AND_MODULES(6),
    FRAMEBUFFER(7),
    RESERVED_MAPPED(8);

    private final long value;

    LimineMemmapType(long value) {
        this.value = value;
    }

    public long value() {
        return value;
    }

    public static LimineMemmapType fromValue(long value) {
        for (LimineMemmapType type : values()) {
            if (type.value == value) {
                return type;
            }
        }
        return RESERVED;
    }
}
