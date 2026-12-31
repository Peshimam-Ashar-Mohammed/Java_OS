package org.javaos.kernel.boot;

/**
 * Accessor intrinsics for boot metadata populated by Limine v12.
 */
public final class LimineBoot {

    private LimineBoot() {
    }

    /** Prints active CR3, Limine HHDM offset, memmap entry count, and total usable MiB over COM1. */
    public static void printInfo() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
