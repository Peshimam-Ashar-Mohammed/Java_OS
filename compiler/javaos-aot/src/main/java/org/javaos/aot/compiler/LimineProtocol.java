package org.javaos.aot.compiler;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Constants and request-block builder for the Limine boot protocol (v12 compatible).
 *
 * <p>Values are taken directly from the official {@code limine.h} header.</p>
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

    // LIMINE_REQUESTS_END_MARKER (2 x uint64)
    private static final long END_0 = 0xadc0e0531bb10d03L;
    private static final long END_1 = 0x9572709f31764c62L;

    private LimineProtocol() {
    }

    /**
     * Emits a minimal {@code .limine_requests} section containing start marker,
     * base revision descriptor, and end marker.
     */
    public static byte[] buildMinimalRequestsSection(long baseRevision) {
        ByteBuffer buf = ByteBuffer.allocate(9 * Long.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buf.putLong(START_0);
        buf.putLong(START_1);
        buf.putLong(START_2);
        buf.putLong(START_3);
        buf.putLong(BASE_REV_0);
        buf.putLong(BASE_REV_1);
        buf.putLong(baseRevision);
        buf.putLong(END_0);
        buf.putLong(END_1);
        return buf.array();
    }
}
