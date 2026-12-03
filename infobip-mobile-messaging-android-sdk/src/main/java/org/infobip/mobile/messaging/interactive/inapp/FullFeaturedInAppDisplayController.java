/*
 * FullFeaturedInAppDisplayController.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.interactive.inapp;

/**
 * Process-local latest-pending FF presentation state. Not message storage.
 * The handler confines access to the main thread; kept Android-free for unit tests.
 */
final class FullFeaturedInAppDisplayController<T> {
    static final class Pending<T> {
        final T message;
        final boolean manual;
        final long sentTimestamp;
        final long sequence;

        private Pending(T message, boolean manual, long sentTimestamp, long sequence) {
            this.message = message;
            this.manual = manual;
            this.sentTimestamp = sentTimestamp;
            this.sequence = sequence;
        }

        /**
         * Recency: send time first, reception order as tie-break. Messages handled in one batch (e.g. after a message
         * sync) can reach the handler in any order, so reception order alone doesn't say which one is the newest.
         */
        boolean isNewerThan(Pending<T> other) {
            if (sentTimestamp != other.sentTimestamp) return sentTimestamp > other.sentTimestamp;
            return sequence > other.sequence;
        }
    }

    private boolean enabled = true;
    private long sequence;
    private Pending<T> pending;
    /** The most recent message received since the last clear(), by send time; the only one a deferral may keep. */
    private Pending<T> newest;

    boolean isEnabled() { return enabled; }

    void setEnabled(boolean enabled) { this.enabled = enabled; }

    /**
     * Messages delivered together (e.g. after the app was in background) can be dispatched out of send order,
     * so a pushed message older than the pending one is ignored (returns null). Manual display always wins.
     */
    Pending<T> received(T message, boolean manual, long sentTimestamp) {
        if (!manual && pending != null && sentTimestamp < pending.sentTimestamp) return null;
        pending = new Pending<>(message, manual, sentTimestamp, ++sequence);
        // A manual display is an explicit request for this message, so it becomes the newest regardless of send time.
        if (manual || newest == null || pending.isNewerThan(newest)) newest = pending;
        return pending;
    }

    Pending<T> peek() { return pending; }

    void consume(Pending<T> value) {
        if (pending == value) pending = null;
    }

    /**
     * Puts an unshown attempt back as pending (pause, background, Activity stop, retry). Only the newest message by
     * send time qualifies, so an older message that arrived later can't replace a newer one, and a delayed renderer or
     * retry never brings back an older message after a newer one was shown or discarded as expired.
     */
    boolean defer(Pending<T> value) {
        if (value != newest) return false;
        pending = value;
        return true;
    }

    void clear() {
        pending = null;
        newest = null;
        ++sequence; // Invalidate callbacks still holding entries from the old installation.
    }
}
