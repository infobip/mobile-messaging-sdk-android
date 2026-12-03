/*
 * FullFeaturedInAppDisplayControllerTest.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.interactive.inapp;

import org.junit.Test;
import static org.junit.Assert.*;

public class FullFeaturedInAppDisplayControllerTest {
    @Test public void enabledByDefault() {
        assertTrue(new FullFeaturedInAppDisplayController<String>().isEnabled());
    }

    @Test public void pausedSlotContainsOnlyLatest() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        state.setEnabled(false);
        state.received("A", false, 0);
        state.received("B", false, 0);
        state.received("C", false, 0);
        assertFalse(state.isEnabled());
        assertEquals("C", state.peek().message);
        state.setEnabled(true);
        assertEquals("C", state.peek().message);
    }

    @Test public void consumeDoesNotReplayOrFallBack() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        state.received("A", false, 0);
        FullFeaturedInAppDisplayController.Pending<String> latest = state.received("expired B", false, 0);
        state.consume(latest);
        state.setEnabled(false);
        state.setEnabled(true);
        assertNull(state.peek());
    }

    @Test public void oldCallbacksCannotOverwriteNewerEvenAfterConsumption() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        FullFeaturedInAppDisplayController.Pending<String> old = state.received("A", false, 0);
        FullFeaturedInAppDisplayController.Pending<String> latest = state.received("B", false, 0);
        assertFalse(state.defer(old));
        assertSame(latest, state.peek());
        state.consume(latest);
        assertFalse(state.defer(old));
        assertNull(state.peek());
    }

    @Test public void latestUnshownAttemptCanBeDeferredWithoutLosingManualIntent() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        FullFeaturedInAppDisplayController.Pending<String> value = state.received("A", true, 0);
        state.consume(value);
        state.setEnabled(false);
        assertTrue(state.defer(value));
        assertTrue(state.peek().manual);
        assertEquals("A", state.peek().message);
    }

    @Test public void cleanupInvalidatesOutstandingCallbacks() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        FullFeaturedInAppDisplayController.Pending<String> old = state.received("A", false, 0);
        state.clear();
        assertFalse(state.defer(old));
        assertNull(state.peek());
    }

    @Test public void olderPushDispatchedLaterDoesNotReplaceNewerPending() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        state.setEnabled(false);
        state.received("BG2", false, 2000);
        assertNull(state.received("BG1", false, 1000));
        assertEquals("BG2", state.peek().message);
        state.received("BG3", false, 3000);
        assertEquals("BG3", state.peek().message);
    }

    @Test public void manualDisplayReplacesPendingRegardlessOfSendTime() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        state.received("NEW", false, 2000);
        state.received("OLD", true, 1000);
        assertEquals("OLD", state.peek().message);
        assertTrue(state.peek().manual);
    }

    @Test public void olderMessageReceivedLaterCannotBeDeferredOverNewerOne() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        FullFeaturedInAppDisplayController.Pending<String> newer = state.received("NEW", false, 2000);
        state.consume(newer); // Submitted, still loading.
        FullFeaturedInAppDisplayController.Pending<String> older = state.received("OLD", false, 1000);
        assertNotNull(older); // Nothing pending, so it is accepted and submitted too.
        state.consume(older);
        state.setEnabled(false); // Both unshown attempts get deferred, in any order.
        assertFalse(state.defer(older));
        assertTrue(state.defer(newer));
        assertFalse(state.defer(older));
        assertEquals("NEW", state.peek().message);
    }

    @Test public void equalSendTimeIsDecidedByReceptionOrder() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        FullFeaturedInAppDisplayController.Pending<String> first = state.received("A", false, 1000);
        state.consume(first);
        FullFeaturedInAppDisplayController.Pending<String> second = state.received("B", false, 1000);
        state.consume(second);
        assertFalse(state.defer(first));
        assertTrue(state.defer(second));
        assertEquals("B", state.peek().message);
    }

    @Test public void manualDisplayIsTheNewestForDeferral() {
        FullFeaturedInAppDisplayController<String> state = new FullFeaturedInAppDisplayController<>();
        FullFeaturedInAppDisplayController.Pending<String> pushed = state.received("NEW", false, 2000);
        state.consume(pushed);
        FullFeaturedInAppDisplayController.Pending<String> manual = state.received("OLD", true, 1000);
        state.consume(manual);
        assertFalse(state.defer(pushed));
        assertTrue(state.defer(manual));
        assertTrue(state.peek().manual);
    }
}
