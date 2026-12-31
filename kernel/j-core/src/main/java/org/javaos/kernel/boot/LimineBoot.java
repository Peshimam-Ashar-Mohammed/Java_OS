package org.javaos.kernel.boot;

/**
 * Accessor intrinsics for boot metadata populated by Limine v12.
 */
public final class LimineBoot {

    private LimineBoot() {
    }

    /** Returns Limine Higher-Half Direct Map (HHDM) virtual offset, or 0 if unavailable. */
    public static long getHhdmOffset() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Returns pointer to {@code struct limine_memmap_response}, or 0 if unavailable. */
    public static long getMemmapResponse() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Returns pointer to {@code struct limine_rsdp_response}, or 0 if unavailable. */
    public static long getRsdpResponse() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Returns pointer to {@code struct limine_framebuffer_response}, or 0 if unavailable. */
    public static long getFramebufferResponse() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
