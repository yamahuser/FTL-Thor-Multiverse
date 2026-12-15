package ftl.android;

import android.os.Build;
import android.os.SharedMemory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Buffers outside the Java heap (Claude, 2026-12-01). ART puts ByteBuffer.allocateDirect in the Java heap as a
 * non-movable array, so decoded sounds counted against the 512 MB the device gives one app, and the main menu already
 * sat at about 420 MB of it: New Game and Continue then ran out of memory. A mapping of an anonymous shared memory
 * region lives outside that limit. The region's descriptor is closed at once (the mapping keeps the memory), and the
 * buffer's cleaner unmaps it when the buffer, or the last view of it, is collected; the mapping is registered with the
 * runtime as a native allocation, so collections still come when many are dropped.
 */
public final class OffHeap {
    private OffHeap() {
    }

    /** A zeroed buffer of [bytes] in [order]; an ordinary direct buffer before Android 8.1 or when the mapping fails. */
    public static ByteBuffer allocate(int bytes, ByteOrder order) {
        if (bytes > 0 && Build.VERSION.SDK_INT >= 27) {
            try {
                SharedMemory region = SharedMemory.create("ftl", bytes);
                try {
                    return region.mapReadWrite().order(order);
                } finally {
                    region.close();
                }
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("FTL-Memory", "Off-heap buffer of " + bytes + " bytes refused, using the heap: " + e);
            }
        }
        return ByteBuffer.allocateDirect(bytes).order(order);
    }
}
