package com.xj.winemu.sidebar;

import java.nio.ByteBuffer;

/** Coalesces absolute gamepad state immediately before it reaches Wine's shared buffer. */
public final class SuperControllerBatcher {
    public static final int DEFAULT_RATE_HZ = 75;
    private static final int AXIS_COUNT = 6;
    private static final int BUTTON_OFFSET = 12;
    private static final int BUTTON_COUNT = 15;
    private static final int HAT_OFFSET = BUTTON_OFFSET + BUTTON_COUNT;
    private static final short TRIGGER_RELEASED = -32767;
    private static final long NANOS_PER_MILLISECOND = 1_000_000L;

    private final ByteBuffer buffer;
    private final SuperMouseBatcher.Scheduler scheduler;
    private final short[] axes = new short[AXIS_COUNT];
    private int dirtyAxes;
    private long analogReceived;
    private long analogWritten;
    private long lastAnalogDelivery;
    private long windowMillis = SuperMouseBatcher.windowMillisForRate(DEFAULT_RATE_HZ);
    private Runnable delivery;
    private boolean enabled;
    private boolean closed;

    public SuperControllerBatcher(ByteBuffer buffer, SuperMouseBatcher.Scheduler scheduler) {
        this.buffer = buffer;
        this.scheduler = scheduler;
    }

    public synchronized void configure(boolean enabled, int rateHz) {
        long window = SuperMouseBatcher.windowMillisForRate(rateHz);
        if (closed || (this.enabled == enabled && windowMillis == window)) return;
        flush();
        this.enabled = enabled;
        windowMillis = window;
        lastAnalogDelivery = 0;
    }

    public synchronized void axis(int axis, short value) {
        if (closed) return;
        analogReceived++;
        if (!enabled) {
            writeAxis(axis, value);
            return;
        }
        boolean changed = stage(axis, value);
        if (changed) {
            short neutral = axis < 4 ? 0 : TRIGGER_RELEASED;
            schedule(value == neutral);
        }
    }

    public synchronized void pair(int firstAxis, short first, short second) {
        if (closed) return;
        analogReceived += 2;
        if (!enabled) {
            writeAxis(firstAxis, first);
            writeAxis(firstAxis + 1, second);
            return;
        }
        boolean firstChanged = stage(firstAxis, first);
        boolean secondChanged = stage(firstAxis + 1, second);
        if (firstChanged || secondChanged) {
            boolean released = firstAxis < 4 ? first == 0 && second == 0
                : (firstChanged && first == TRIGGER_RELEASED) || (secondChanged && second == TRIGGER_RELEASED);
            schedule(released);
        }
    }

    private boolean stage(int axis, short value) {
        int bit = 1 << axis;
        short published = buffer.getShort(axis * Short.BYTES);
        short previous = (dirtyAxes & bit) != 0 ? axes[axis] : published;
        if (previous == value) return false;
        axes[axis] = value;
        if (published == value) dirtyAxes &= ~bit;
        else dirtyAxes |= bit;
        return true;
    }

    public synchronized void button(int button, boolean pressed) {
        if (button < 0 || button >= BUTTON_COUNT) return;
        digital(BUTTON_OFFSET + button, (byte) (pressed ? 1 : 0));
    }

    public synchronized void hat(byte direction) {
        digital(HAT_OFFSET, direction);
    }

    private void digital(int offset, byte value) {
        if (closed || (enabled && buffer.get(offset) == value)) return;
        // Wine reads a shared state. Delaying both edges of a quick tap can hide the press.
        if (enabled) flush();
        buffer.put(offset, value);
    }

    private void schedule(boolean released) {
        if (dirtyAxes == 0) {
            cancelDelivery();
            return;
        }
        long elapsed = scheduler.nowNanos() - lastAnalogDelivery;
        long remaining = windowMillis * NANOS_PER_MILLISECOND - elapsed;
        if (released || lastAnalogDelivery == 0 || remaining <= 0) {
            flush();
        } else if (delivery == null) {
            Runnable pending = new Runnable() {
                @Override public void run() {
                    synchronized (SuperControllerBatcher.this) {
                        if (delivery == this) flush();
                    }
                }
            };
            delivery = pending;
            long delayMillis = (remaining + NANOS_PER_MILLISECOND - 1) / NANOS_PER_MILLISECOND;
            if (!scheduler.postDelayed(pending, delayMillis)) flush();
        }
    }

    private void flush() {
        cancelDelivery();
        if (dirtyAxes == 0) return;
        for (int axis = 0; axis < AXIS_COUNT; axis++) {
            if ((dirtyAxes & (1 << axis)) != 0) writeAxis(axis, axes[axis]);
        }
        dirtyAxes = 0;
        lastAnalogDelivery = scheduler.nowNanos();
    }

    private void writeAxis(int axis, short value) {
        buffer.putShort(axis * Short.BYTES, value);
        analogWritten++;
    }

    public synchronized void addAnalogCounts(long[] totals) {
        totals[0] += analogReceived;
        totals[1] += analogWritten;
    }

    private void cancelDelivery() {
        if (delivery == null) return;
        scheduler.removeCallbacks(delivery);
        delivery = null;
    }

    public synchronized void reset() {
        if (closed) return;
        cancelDelivery();
        dirtyAxes = 0;
        lastAnalogDelivery = 0;
        for (int axis = 0; axis < AXIS_COUNT; axis++) {
            buffer.putShort(axis * Short.BYTES, axis < 4 ? (short) 0 : TRIGGER_RELEASED);
        }
        for (int offset = BUTTON_OFFSET; offset <= HAT_OFFSET; offset++) {
            buffer.put(offset, (byte) 0);
        }
    }

    public synchronized void close() {
        cancelDelivery();
        dirtyAxes = 0;
        closed = true;
    }
}
