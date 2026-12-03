/*
 * FullFeaturedInAppGateTest.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.interactive.inapp;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.infobip.mobile.messaging.Message;
import org.infobip.mobile.messaging.interactive.NotificationAction;
import org.infobip.mobile.messaging.interactive.NotificationCategory;
import org.infobip.mobile.messaging.interactive.inapp.cache.OneMessageCache;
import org.infobip.mobile.messaging.interactive.inapp.rules.InAppRules;
import org.infobip.mobile.messaging.interactive.inapp.rules.ShowOrNot;
import org.infobip.mobile.messaging.interactive.inapp.view.*;
import org.infobip.mobile.messaging.interactive.platform.InteractiveBroadcaster;
import org.infobip.mobile.messaging.interactive.predefined.PredefinedActionsProvider;
import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.*;
import static org.junit.Assert.*;

/** Real handler + real dialog queue, using deterministic renderers (no Mockito/JVMTI). */
@RunWith(AndroidJUnit4.class)
public class FullFeaturedInAppGateTest {
    private Rules rules;
    private Factory factory;
    private OneMessageCache cache;
    private InAppNotificationHandlerImpl handler;
    private final List<String> ready = new ArrayList<>();

    private void main(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }

    @Before public void setup() {
        main(() -> {
            rules = new Rules();
            factory = new Factory();
            cache = new OneMessageCache() {
                private Message message;
                public void save(Message message) { this.message = message; }
                public Message getAndRemove() { Message value = message; message = null; return value; }
                public void remove(Message message) { if (this.message == message) this.message = null; }
            };
            handler = new InAppNotificationHandlerImpl(null, factory, rules, cache, new QueuedDialogStack(), new InteractiveBroadcaster() {
                public Intent notificationActionTapped(Message m, NotificationCategory c, NotificationAction a) { return new Intent(); }
                public void inAppNotificationIsReadyToDisplay(Message m) { ready.add(m.getMessageId()); }
            }, null, null);
        });
    }

    @After public void cleanup() { main(() -> handler.clearPendingInApps()); }

    @Test public void latestOnlyOnEnableForEveryFormat() {
        for (InAppWebViewMessage.InAppWebViewType type : InAppWebViewMessage.InAppWebViewType.values()) {
            main(() -> {
                factory.views.clear();
                handler.fullFeaturedInAppDisplayChanged(false);
                handler.handleMessage(ff("A", type));
                handler.handleMessage(ff("B", type));
                handler.handleMessage(ff("C", type));
                assertEquals(0, factory.views.size());
                handler.fullFeaturedInAppDisplayChanged(true);
                assertEquals(type.name(), 1, factory.views.size());
                assertEquals(type.name(), "C", factory.views.get(0).id);
                factory.views.get(0).completeLoading();
                assertTrue(type.name(), factory.views.get(0).shown);
                handler.dismissed(factory.views.get(0)); // Releases the queue for the next format.
            });
        }
    }

    @Test public void foregroundDoesNotStartStaleQueuedEntries() {
        main(() -> {
            factory.dismissNativeImmediately = false;
            handler.handleMessage(ff("loading"));
            handler.handleMessage(new Message()); // Mirror queued behind a still-loading FF.
            assertEquals(0, factory.nativeShows);
            handler.appWentToForeground();
            assertEquals(0, factory.nativeShows); // The old-Activity queue entry must not start.
            assertEquals(2, factory.views.size()); // FF is re-presented on the current Activity.
            assertEquals("loading", factory.views.get(1).id);
        });
    }

    @Test public void backgroundPushesDispatchedOutOfOrderKeepNewestBySendTime() {
        main(() -> {
            rules.foreground = false;
            InAppWebViewMessage bg1 = ff("BG1");
            bg1.setSentTimestamp(1000);
            InAppWebViewMessage bg2 = ff("BG2");
            bg2.setSentTimestamp(2000);
            handler.handleMessage(bg2); // Delivered together; dispatch threads can reorder them.
            handler.handleMessage(bg1);
            rules.foreground = true;
            handler.appWentToForeground();
            assertEquals(1, factory.views.size());
            assertEquals("BG2", factory.views.get(0).id);
        });
    }

    @Test public void tappingNotificationConsumesPendingFullFeatured() {
        main(() -> {
            handler.fullFeaturedInAppDisplayChanged(false);
            InAppWebViewMessage message = ff("A");
            handler.handleMessage(message);
            handler.userTappedNotificationForMessage(message);
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(0, factory.views.size());
        });
    }

    @Test public void latestOnlyOnEnableAndMirrorsStillShow() {
        main(() -> {
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff("A"));
            handler.handleMessage(ff("B"));
            handler.handleMessage(ff("C"));
            handler.appWentToForeground();
            assertEquals(0, factory.views.size());
            Message mirror = new Message();
            handler.handleMessage(mirror);
            assertEquals(1, factory.nativeShows);
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(1, factory.views.size());
            assertEquals("C", factory.views.get(0).id);
            factory.views.get(0).completeLoading();
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(1, factory.views.size());
            assertTrue(factory.views.get(0).shown);
        });
    }

    @Test public void cancellingQueuedFullFeaturedDoesNotRedisplayActiveMirror() {
        main(() -> {
            factory.dismissNativeImmediately = false;
            handler.handleMessage(new Message());
            assertEquals(1, factory.nativeShows);
            handler.handleMessage(ff("queued"));
            handler.fullFeaturedInAppDisplayChanged(false);
            assertEquals(1, factory.nativeShows);
            assertTrue(factory.views.get(0).finished);
        });
    }

    @Test public void enableInBackgroundWaitsForForeground() {
        main(() -> {
            rules.foreground = false;
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff("A"));
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(0, factory.views.size());
            rules.foreground = true;
            handler.appWentToForeground();
            assertEquals(1, factory.views.size());
        });
    }

    @Test public void expiredLatestDoesNotFallBack() {
        main(() -> {
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff("A"));
            handler.handleMessage(ff("B"));
            rules.expired.add("B");
            handler.fullFeaturedInAppDisplayChanged(true);
            rules.expired.clear();
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(0, factory.views.size());
        });
    }

    @Test public void pauseDuringLoadingReleasesQueueAndOnlyNewestResumes() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb old = factory.views.get(0);
            handler.handleMessage(ff("B")); // Queued behind A, not yet loaded.
            handler.fullFeaturedInAppDisplayChanged(false);
            assertTrue(old.finished);
            handler.handleMessage(ff("C"));
            old.completeLoading(); // Late WebView callback must not show A.
            assertFalse(old.shown);
            handler.fullFeaturedInAppDisplayChanged(true);
            FakeWeb latest = factory.views.get(factory.views.size() - 1);
            assertEquals("C", latest.id);
            latest.completeLoading();
            assertTrue(latest.shown);
            handler.deferred(old); // An old retry must not overwrite/replay C.
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(3, factory.views.size()); // A, B, C only.
        });
    }

    @Test public void outOfOrderDeliveryWhileActiveThenPauseKeepsNewestBySendTime() {
        main(() -> {
            InAppWebViewMessage newer = ff("NEW");
            newer.setSentTimestamp(2000);
            InAppWebViewMessage older = ff("OLD");
            older.setSentTimestamp(1000);
            handler.handleMessage(newer); // Delivered first and starts loading.
            handler.handleMessage(older); // Delivered later, queued behind it.
            assertEquals(2, factory.views.size());
            handler.fullFeaturedInAppDisplayChanged(false); // Paused before either is shown.
            assertEquals("NEW", handler.pendingFullFeaturedForTest());
            handler.fullFeaturedInAppDisplayChanged(true);
            FakeWeb latest = factory.views.get(factory.views.size() - 1);
            assertEquals("NEW", latest.id);
            latest.completeLoading();
            assertTrue(latest.shown);
            assertNull(handler.pendingFullFeaturedForTest());
            for (FakeWeb view : factory.views) if (view.id.equals("OLD")) assertFalse(view.shown);
        });
    }

    @Test public void expiredNewestQueuedIsNotReplacedByOlderQueuedOnPause() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb a = factory.views.get(0);
            a.completeLoading();
            handler.handleMessage(ff("B"));
            handler.handleMessage(ff("C"));
            rules.expired.add("C");
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.fullFeaturedInAppDisplayChanged(true);
            handler.dismissed(a);
            assertEquals(3, factory.views.size());
            assertFalse(factory.views.get(1).shown);
            assertFalse(factory.views.get(2).shown);
            assertNull(handler.pendingFullFeaturedForTest());
        });
    }

    @Test public void expiredNewestQueuedIsNotReplacedByOlderQueuedOnForeground() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb a = factory.views.get(0);
            a.completeLoading();
            handler.handleMessage(ff("B"));
            handler.handleMessage(ff("C"));
            rules.expired.add("C");
            handler.appWentToForeground();
            handler.dismissed(a);
            assertEquals(3, factory.views.size());
            assertFalse(factory.views.get(1).shown);
            assertNull(handler.pendingFullFeaturedForTest());
        });
    }

    @Test public void olderQueuedReachingShowStepInBackgroundIsDroppedForNewer() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb a = factory.views.get(0);
            a.completeLoading();
            handler.handleMessage(ff("B"));
            handler.handleMessage(ff("C"));
            rules.foreground = false;
            handler.dismissed(a); // B, then C, start while the app isn't active.
            assertFalse(factory.views.get(1).shown);
            assertEquals("C", handler.pendingFullFeaturedForTest());
            rules.foreground = true;
            handler.appWentToForeground();
            FakeWeb latest = factory.views.get(factory.views.size() - 1);
            assertEquals("C", latest.id);
            latest.completeLoading();
            assertTrue(latest.shown);
            for (FakeWeb view : factory.views) if (view.id.equals("B")) assertFalse(view.shown);
        });
    }

    @Test public void queuedWhileActiveShowOneAfterAnother() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb a = factory.views.get(0);
            a.completeLoading();
            handler.handleMessage(ff("B"));
            handler.handleMessage(ff("C"));
            handler.dismissed(a);
            FakeWeb b = factory.views.get(1);
            assertEquals("B", b.id);
            b.completeLoading();
            assertTrue(b.shown); // Latest-only applies to deferred presentation, not to an active queue (as on iOS).
            handler.dismissed(b);
            FakeWeb c = factory.views.get(2);
            assertEquals("C", c.id);
            c.completeLoading();
            assertTrue(c.shown);
        });
    }

    @Test public void loadingMessageStillShowsBeforeNewerOne() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb a = factory.views.get(0);
            handler.handleMessage(ff("B")); // Arrives while A is still loading.
            a.completeLoading();
            assertTrue(a.shown);
            handler.dismissed(a);
            FakeWeb b = factory.views.get(1);
            assertEquals("B", b.id);
            b.completeLoading();
            assertTrue(b.shown);
        });
    }

    @Test public void activityStopDoesNotStartQueuedMirror() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb a = factory.views.get(0);
            a.completeLoading();
            handler.handleMessage(new Message()); // Queued behind the visible FF.
            a.stopActivity();
            assertEquals(0, factory.nativeShows);
            assertNull(handler.pendingFullFeaturedForTest());
        });
    }

    @Test public void activityStopWhileLoadingKeepsNewestForForeground() {
        main(() -> {
            handler.handleMessage(ff("A"));
            handler.handleMessage(ff("B")); // Queued behind A, which is still loading.
            factory.views.get(0).stopActivity();
            assertEquals(2, factory.views.size());
            assertFalse(factory.views.get(1).started); // B isn't started on the stopping Activity.
            assertEquals("B", handler.pendingFullFeaturedForTest());
            handler.appWentToForeground();
            FakeWeb latest = factory.views.get(factory.views.size() - 1);
            assertEquals("B", latest.id);
            latest.completeLoading();
            assertTrue(latest.shown);
        });
    }

    @Test public void retryableRenderingFailureKeepsMessageForRetry() {
        main(() -> {
            handler.handleMessage(ff("A"));
            factory.views.get(0).fail(true);
            assertEquals("A", handler.pendingFullFeaturedForTest());
        });
    }

    @Test public void permanentRenderingFailureIsNotRetried() {
        main(() -> {
            handler.handleMessage(ff("A"));
            factory.views.get(0).fail(false);
            assertNull(handler.pendingFullFeaturedForTest());
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(1, factory.views.size());
        });
    }

    @Test public void pauseDoesNotDismissVisibleMessage() {
        main(() -> {
            handler.handleMessage(ff("A"));
            FakeWeb visible = factory.views.get(0);
            visible.completeLoading();
            handler.fullFeaturedInAppDisplayChanged(false);
            assertTrue(visible.shown);
            assertFalse(visible.finished);
        });
    }

    @Test public void generalDisplayPreferenceStillApplies() {
        main(() -> {
            rules.automatic = false;
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff("A"));
            assertTrue(ready.isEmpty());
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(Collections.singletonList("A"), ready);
            assertEquals(0, factory.views.size());
        });
    }

    @Test public void expiryAfterLoadingPreventsPresentation() {
        main(() -> {
            handler.handleMessage(ff("A"));
            rules.expired.add("A");
            factory.views.get(0).completeLoading();
            assertFalse(factory.views.get(0).shown);
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(1, factory.views.size());
        });
    }

    @Test public void explicitManualDisplayAlsoWaitsForPermission() {
        main(() -> {
            rules.automatic = false;
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.displayDialogFor(ff("manual"));
            assertEquals(0, factory.views.size());
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(1, factory.views.size());
            assertEquals("manual", factory.views.get(0).id);
            assertTrue(ready.isEmpty());
        });
    }

    @Test public void cleanupDropsPendingWithoutChangingPermission() {
        main(() -> {
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff("A"));
            handler.clearPendingInApps();
            handler.fullFeaturedInAppDisplayChanged(true);
            assertEquals(0, factory.views.size());
        });
    }

    @Test public void cleanupDropsPersistedMirror() {
        main(() -> {
            cache.save(new Message()); // Mirror received in background.
            handler.clearPendingInApps();
            handler.appWentToForeground();
            assertEquals(0, factory.nativeShows);
        });
    }

    @Test public void cleanupDoesNotStartQueuedPresentations() {
        main(() -> {
            handler.handleMessage(ff("loading"));
            handler.handleMessage(new Message()); // Mirror queued behind the unshown FF head.
            handler.clearPendingInApps();
            assertTrue(factory.views.get(0).finished);
            assertEquals(0, factory.nativeShows);
            assertEquals(1, factory.views.size());
        });
    }

    private InAppWebViewMessage ff(String id) {
        return ff(id, InAppWebViewMessage.InAppWebViewType.POPUP);
    }

    private InAppWebViewMessage ff(String id, InAppWebViewMessage.InAppWebViewType type) {
        InAppWebViewMessage message = new InAppWebViewMessage();
        message.setMessageId(id);
        message.setInternalData("{\"inAppDetails\":{\"url\":\"https://example.invalid/inapp\",\"type\":1}}");
        message.url = "https://example.invalid/inapp";
        message.type = type;
        return message;
    }

    private static class Rules extends InAppRules {
        boolean foreground = true;
        boolean automatic = true;
        final Set<String> expired = new HashSet<>();
        final Activity activity = new Activity();
        Rules() {
            super(null, null, new PredefinedActionsProvider(null) {
                @Override public NotificationAction[] getDefaultInAppActions() { return new NotificationAction[0]; }
            }, null);
        }
        @Override public ShowOrNot shouldDisplayDialogFor(InAppWebViewMessage message) {
            if (expired.contains(message.getMessageId())) return ShowOrNot.not();
            return foreground ? ShowOrNot.showNow(null, new NotificationAction[0], activity) : ShowOrNot.showWhenInForeground();
        }
        @Override public ShowOrNot shouldDisplayDialogFor(Message message) {
            return ShowOrNot.showNow(null, new NotificationAction[0], activity);
        }
        @Override public Boolean areModalInAppNotificationsEnabled() { return automatic; }
    }

    private static class Factory extends InAppViewFactory {
        final List<FakeWeb> views = new ArrayList<>();
        int nativeShows;
        boolean dismissNativeImmediately = true;
        @Override public InAppWebView create(Activity activity, InAppView.Callback callback, InAppWebViewMessage message) {
            FakeWeb view = new FakeWeb(callback, message.getMessageId());
            views.add(view);
            return view;
        }
        @Override public InAppNativeView create(Activity activity, InAppView.Callback callback, Message message) {
            return new InAppNativeView() {
                public void show(Message m, NotificationCategory c, NotificationAction... a) { nativeShows++; if (dismissNativeImmediately) callback.dismissed(this); }
                public void showWithImage(Bitmap b, Message m, NotificationCategory c, NotificationAction... a) { show(m, c, a); }
            };
        }
    }

    private static class FakeWeb implements InAppWebView {
        final Callback callback;
        final String id;
        boolean shown, started, finished, retryable = true;
        FakeWeb(Callback callback, String id) { this.callback = callback; this.id = id; }
        void fail(boolean retryable) {
            this.retryable = retryable;
            finished = true;
            callback.dismissed(this);
        }
        void stopActivity() {
            if (finished) return;
            finished = true;
            callback.activityStopped(this);
        }
        public boolean canRetryPresentation() { return retryable; }
        public void show(InAppWebViewMessage message, NotificationAction... actions) {
            if (finished || started) return;
            started = true;
            if (!callback.canPresent(this)) cancelPendingPresentation();
        }
        void completeLoading() {
            if (finished) return;
            if (!callback.canPresent(this)) cancelPendingPresentation();
            else shown = true;
        }
        public boolean wasShown() { return shown; }
        public void cancelPendingPresentation() {
            if (finished || shown) return;
            finished = true;
            callback.deferred(this);
        }
    }
}
