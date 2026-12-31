package org.javaos.aot.compiler;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Constants and request-block builder for the Limine boot protocol (v12 compatible).
 *
 * <p>All magic IDs and struct field offsets are taken verbatim from the official {@code limine.h}.</p>
 *
 * <p>Layout of {@code .limine_requests} at {@code baseVaddr}:</p>
 * <pre>
 *   0x00 (32B): LIMINE_REQUESTS_START_MARKER
 *   0x20 (24B): LIMINE_BASE_REVISION(N)
 *   0x38 (48B): limine_hhdm_request   (response pointer at offset 0x60)
 *   0x68 (48B): limine_memmap_request (response pointer at offset 0x90)
 *   0x98 (48B): limine_rsdp_request   (response pointer at offset 0xC0)
 *   0xC8 (48B): limine_framebuffer_request (response pointer at offset 0xF0)
 *   0xF8 (16B): LIMINE_REQUESTS_END_MARKER
 * </pre>
 */
public final class LimineProtocol {

    // LIMINE_REQUESTS_START_MARKER (4 x uint64)
    private static final long START_0 = 0xf6b8f4b39de7d1aeL;
    private static final long START_1 = 0xfab91a6940fcb9cfL;
    private static final long START_2 = 0x785c6ed015d3e316L;
    private static final long START_3 = 0x181e920a7852b9d9L;

    // LIMINE_BASE_REVISION(N) (3 x uint64)
    private static final long BASE_REV_0 = 0xf9562b2d5c95a6c8L;
    private static final long BASE_REV_1 = 0x6a7b384944536bdcL;

    // LIMINE_COMMON_MAGIC (2 x uint64)
    private static final long COMMON_0 = 0xc7b1dd30df4c8b88L;
    private static final long COMMON_1 = 0x0a82e883a194f07bL;

    // LIMINE_HHDM_REQUEST_ID
    private static final long HHDM_2 = 0x48dcf1cb8ad2b852L;
    private static final long HHDM_3 = 0x63984e959a98244bL;

    // LIMINE_MEMMAP_REQUEST_ID
    private static final long MEMMAP_2 = 0x67cf3d9d378a806fL;
    private static final long MEMMAP_3 = 0xe304acdfc50c3c62L;

    // LIMINE_RSDP_REQUEST_ID
    private static final long RSDP_2 = 0xc5e77b6b397e7b43L;
    private static final long RSDP_3 = 0x27637845accdcf3cL;

    // LIMINE_FRAMEBUFFER_REQUEST_ID
    private static final long FRAMEBUFFER_2 = 0x9d5827dcd881dd75L;
    private static final long FRAMEBUFFER_3 = 0xa3148604f6fab11bL;

    // LIMINE_REQUESTS_END_MARKER (2 x uint64)
    private static final long END_0 = 0xadc0e0531bb10d03L;
    private static final long END_1 = 0x9572709f31764c62L;

    /** Byte offset of {@code limine_hhdm_request.response} within {@code .limine_requests}. */
    public static final int HHDM_RESPONSE_PTR_OFFSET = 0x60;

    /** Byte offset of {@code limine_memmap_request.response} within {@code .limine_requests}. */
    public static final int MEMMAP_RESPONSE_PTR_OFFSET = 0x90;

    /** Byte offset of {@code limine_rsdp_request.response} within {@code .limine_requests}. */
    public static final int RSDP_RESPONSE_PTR_OFFSET = 0xC0;

    /** Byte offset of {@code limine_framebuffer_request.response} in {@code .limine_requests}. */
    public static final int FRAMEBUFFER_RESPONSE_PTR_OFFSET = 0xF0;

    /** Byte offset of {@code LIMINE_REQUESTS_START_MARKER}. */
    public static final int START_MARKER_OFFSET = 0x00;

    /** Byte offset of {@code LIMINE_BASE_REVISION(N).revision}. */
    public static final int BASE_REVISION_VALUE_OFFSET = 0x30;

    /** Total serialized size in bytes of the requests section. */
    public static final int SECTION_SIZE = 0x108;

    private LimineProtocol() {
    }

    /**
     * Emits the {@code .limine_requests} section containing start marker, base revision,
     * HHDM, memory map, RSDP and framebuffer requests, and end marker.
     */
    public static byte[] buildMinimalRequestsSection(long baseRevision) {
        ByteBuffer buf = ByteBuffer.allocate(SECTION_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        // 0x00: Start marker
        buf.putLong(START_0);
        buf.putLong(START_1);
        buf.putLong(START_2);
        buf.putLong(START_3);

        // 0x20: Base revision
        buf.putLong(BASE_REV_0);
        buf.putLong(BASE_REV_1);
        buf.putLong(baseRevision);

        // 0x38: HHDM request (revision = 0, response = NULL)
        buf.putLong(COMMON_0);
        buf.putLong(COMMON_1);
        buf.putLong(HHDM_2);
        buf.putLong(HHDM_3);
        buf.putLong(0L);
        buf.putLong(0L);

        // 0x68: Memmap request (revision = 0, response = NULL)
        buf.putLong(COMMON_0);
        buf.putLong(COMMON_1);
        buf.putLong(MEMMAP_2);
        buf.putLong(MEMMAP_3);
        buf.putLong(0L);
        buf.putLong(0L);

        // 0x98: RSDP request (revision = 0, response = NULL)
        buf.putLong(COMMON_0);
        buf.putLong(COMMON_1);
        buf.putLong(RSDP_2);
        buf.putLong(RSDP_3);
        buf.putLong(0L);
        buf.putLong(0L);

        // 0xC8: Framebuffer request (revision = 0, response = NULL)
        buf.putLong(COMMON_0);
        buf.putLong(COMMON_1);
        buf.putLong(FRAMEBUFFER_2);
        buf.putLong(FRAMEBUFFER_3);
        buf.putLong(0L);
        buf.putLong(0L);

        // 0xF8: End marker
        buf.putLong(END_0);
        buf.putLong(END_1);

        return buf.array();
    }
}
