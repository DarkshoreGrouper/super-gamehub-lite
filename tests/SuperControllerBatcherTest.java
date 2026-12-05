import com.xj.winemu.sidebar.SuperControllerBatcher;
import com.xj.winemu.sidebar.SuperMouseBatcher;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class SuperControllerBatcherTest {
    private static final class Timer implements SuperMouseBatcher.Scheduler {
        private long nanos = 1_000_000_000;
        private Runnable task;
        private long due;
        private boolean accept = true;

        @Override public long nowNanos() { return nanos; }

        @Override public boolean postDelayed(Runnable callback, long millis) {
            equal(null, task, "one timer per gamepad");
            if (!accept) return false;
            task = callback;
            due = nanos + millis * 1_000_000;
            return true;
        }

        @Override public void removeCallbacks(Runnable callback) {
            if (task == callback) task = null;
        }

        void advance(int millis) {
            nanos += millis * 1_000_000L;
            if (task != null && nanos >= due) task.run();
        }
    }

    private static void equal(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private static void axis(ByteBuffer buffer, int offset, int expected) {
        equal(expected, (int) buffer.getShort(offset), "axis at byte " + offset);
    }

    private static void digital(ByteBuffer buffer, int offset, int expected) {
        equal(expected, (int) buffer.get(offset), "digital at byte " + offset);
    }

    private static void counts(SuperControllerBatcher pad, long received, long written) {
        long[] totals = new long[2];
        pad.addAnalogCounts(totals);
        equal(received, totals[0], "analog values received");
        equal(written, totals[1], "analog values written");
    }

    public static void main(String[] args) {
        Timer timer = new Timer();
        ByteBuffer state = ByteBuffer.allocateDirect(28).order(ByteOrder.nativeOrder());
        SuperControllerBatcher pad = new SuperControllerBatcher(state, timer);
        pad.reset();
        axis(state, 8, -32767);
        pad.pair(0, (short) 4, (short) 5);
        axis(state, 0, 4);
        axis(state, 2, 5);
        counts(pad, 2, 2);
        pad.reset();
        pad.configure(true, 75);

        pad.pair(0, (short) 10, (short) 20);
        axis(state, 0, 10);
        axis(state, 2, 20);
        pad.pair(0, (short) 10, (short) 20);
        equal(null, timer.task, "unchanged state doesn't schedule delivery");
        pad.pair(0, (short) 30, (short) 40);
        pad.pair(0, (short) 50, (short) 60);
        pad.pair(2, (short) -4, (short) -5);
        pad.pair(4, (short) 125, (short) 250);
        counts(pad, 14, 4);
        timer.advance(12);
        axis(state, 0, 10);
        axis(state, 8, -32767);
        timer.advance(1);
        counts(pad, 14, 10);
        axis(state, 0, 50);
        axis(state, 2, 60);
        axis(state, 4, -4);
        axis(state, 6, -5);
        axis(state, 8, 125);
        axis(state, 10, 250);

        pad.pair(0, (short) 70, (short) 80);
        Runnable old = timer.task;
        pad.pair(0, (short) 0, (short) 0);
        axis(state, 0, 0);
        axis(state, 2, 0);
        old.run();
        axis(state, 0, 0);
        pad.pair(4, (short) -32767, (short) 300);
        axis(state, 8, -32767);
        axis(state, 10, 300);

        pad.axis(1, (short) 90);
        pad.button(2, true);
        axis(state, 2, 90);
        digital(state, 14, 1);
        pad.button(2, false);
        digital(state, 14, 0);
        pad.axis(1, (short) 100);
        pad.button(2, false);
        axis(state, 2, 90);
        pad.hat((byte) 4);
        digital(state, 27, 4);
        axis(state, 2, 100);
        pad.hat((byte) 0);
        digital(state, 27, 0);

        pad.axis(1, (short) 110);
        old = timer.task;
        pad.reset();
        old.run();
        axis(state, 2, 0);
        axis(state, 10, -32767);

        pad.axis(2, (short) 120);
        pad.axis(2, (short) 130);
        pad.configure(false, 75);
        equal(null, timer.task, "disabling cancels queued delivery");
        axis(state, 4, 130);
        pad.axis(2, (short) 140);
        axis(state, 4, 140);

        pad.configure(true, 60);
        pad.axis(2, (short) 150);
        timer.accept = false;
        pad.axis(2, (short) 160);
        axis(state, 4, 160);
        timer.accept = true;
        pad.axis(2, (short) 170);
        old = timer.task;
        pad.close();
        old.run();
        pad.axis(2, (short) 180);
        pad.reset();
        axis(state, 4, 160);
        equal(null, timer.task, "closing cancels queued delivery");
    }
}
