/*
 * FullFeaturedInAppDeviceJourneyTest.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.interactive.inapp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.widget.PopupWindow;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;

import org.infobip.mobile.messaging.Message;
import org.infobip.mobile.messaging.MobileMessagingProperty;
import org.infobip.mobile.messaging.NotificationSettings;
import org.infobip.mobile.messaging.api.messages.SeenMessages;
import org.infobip.mobile.messaging.api.support.http.serialization.JsonSerializer;
import org.infobip.mobile.messaging.interactive.NotificationAction;
import org.infobip.mobile.messaging.interactive.NotificationCategory;
import org.infobip.mobile.messaging.interactive.inapp.cache.OneMessagePreferenceCache;
import org.infobip.mobile.messaging.interactive.inapp.foreground.ForegroundState;
import org.infobip.mobile.messaging.interactive.inapp.rules.InAppRules;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppNativeView;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppView;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppViewFactory;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppWebViewDialog;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppWebView;
import org.infobip.mobile.messaging.interactive.inapp.view.QueuedDialogStack;
import org.infobip.mobile.messaging.interactive.platform.AndroidInteractiveBroadcaster;
import org.infobip.mobile.messaging.interactive.predefined.PredefinedActionsProvider;
import org.infobip.mobile.messaging.platform.MockActivity;
import org.infobip.mobile.messaging.tools.MobileMessagingTestCase;
import org.infobip.mobile.messaging.util.PreferenceHelper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;

/**
 * On-device journey: real InAppWebViewDialog (WebView + PopupWindow), real queue and real rules (expiry).
 * Only the push source and the foreground state are simulated. Screenshots: external media dir /ff-journey.
 */
public class FullFeaturedInAppDeviceJourneyTest extends MobileMessagingTestCase {

    private ActivityScenario<MockActivity> scenario;
    private Activity activity;
    private volatile boolean foreground = true;
    private RecordingFactory factory;
    private InAppNotificationHandlerImpl handler;
    private File out;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        PreferenceHelper.saveBoolean(context, MobileMessagingProperty.FULL_FEATURE_IN_APPS_ENABLED, true);
        PreferenceHelper.saveBoolean(context, MobileMessagingProperty.MODAL_IN_APP_NOTIFICATIONS_ENABLED, true);
        shell("input keyevent KEYCODE_WAKEUP");
        shell("wm dismiss-keyguard");
        scenario = ActivityScenario.launch(MockActivity.class);
        scenario.onActivity(a -> activity = a);
        out = new File(context.getExternalMediaDirs()[0], "ff-journey");
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        main(() -> {
            factory = new RecordingFactory();
            InAppRules rules = new InAppRules(null,
                    () -> foreground ? ForegroundState.foreground(activity) : ForegroundState.background(),
                    new PredefinedActionsProvider(context),
                    new NotificationSettings.Builder(context).build());
            handler = new InAppNotificationHandlerImpl(null, factory, rules, new OneMessagePreferenceCache(context),
                    new QueuedDialogStack(), new AndroidInteractiveBroadcaster(context), null, null);
        });
    }

    @Override
    @After
    public void tearDown() throws Exception {
        main(() -> handler.clearPendingInApps());
        scenario.close();
        super.tearDown();
    }

    @Test
    public void banner_pausedABC_enable_showsOnlyLatest() throws Exception {
        pausedABCThenEnable(InAppWebViewMessage.InAppWebViewType.BANNER);
    }

    @Test
    public void popup_pausedABC_enable_showsOnlyLatest() throws Exception {
        pausedABCThenEnable(InAppWebViewMessage.InAppWebViewType.POPUP);
    }

    @Test
    public void fullscreen_pausedABC_enable_showsOnlyLatest() throws Exception {
        pausedABCThenEnable(InAppWebViewMessage.InAppWebViewType.FULLSCREEN);
    }

    private void pausedABCThenEnable(InAppWebViewMessage.InAppWebViewType type) throws Exception {
        String p = type.name();
        main(() -> {
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff(p + "-A", type));
            handler.handleMessage(ff(p + "-B", type));
            handler.handleMessage(ff(p + "-C", type));
        });
        Thread.sleep(1500);
        assertEquals("nothing presented while paused", 0, factory.views.size());
        screenshot(p + "-1-paused-after-ABC");

        main(() -> handler.fullFeaturedInAppDisplayChanged(true));
        awaitShown(0);
        assertEquals(1, factory.views.size());
        assertEquals(p + "-C", factory.ids.get(0));
        Thread.sleep(800);
        screenshot(p + "-2-enabled-shows-C");

        main(() -> handler.fullFeaturedInAppDisplayChanged(true)); // Repeated enable must not replay.
        Thread.sleep(1000);
        assertEquals(1, factory.views.size());

        List<String> seen = awaitSeenReports();
        assertTrue(seen.toString(), contains(seen, p + "-C"));
        assertFalse(seen.toString(), contains(seen, p + "-A") || contains(seen, p + "-B"));
    }

    @Test
    public void pauseDuringLoading_cancelsUnshown_thenResumesSameMessage() throws Exception {
        main(() -> {
            handler.handleMessage(ff("L", InAppWebViewMessage.InAppWebViewType.POPUP));
            handler.fullFeaturedInAppDisplayChanged(false); // Page is still loading.
        });
        Thread.sleep(3000);
        assertEquals(1, factory.views.size());
        assertFalse("cancelled while loading must never appear", factory.views.get(0).wasShown());
        assertEquals(Collections.singletonList("deferred:L"), factory.events);
        screenshot("loading-1-paused-nothing-visible");

        main(() -> handler.fullFeaturedInAppDisplayChanged(true));
        awaitShown(1);
        assertEquals("L", factory.ids.get(1));
        Thread.sleep(800);
        screenshot("loading-2-enabled-shows-L");
    }

    @Test
    public void expiredLatest_isDiscarded_withoutFallback() throws Exception {
        main(() -> {
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff("E-A", InAppWebViewMessage.InAppWebViewType.POPUP));
            InAppWebViewMessage latest = ff("E-B", InAppWebViewMessage.InAppWebViewType.POPUP);
            latest.setInAppExpiryTimestamp(System.currentTimeMillis() + 2_000);
            handler.handleMessage(latest);
        });
        time.forward(10, TimeUnit.SECONDS);
        main(() -> handler.fullFeaturedInAppDisplayChanged(true));
        Thread.sleep(2000);
        assertEquals("expired latest dropped, older A not used", 0, factory.views.size());
        screenshot("expired-1-enabled-nothing-visible");
    }

    @Test
    public void foregroundWhilePaused_doesNotShow_enableInBackground_waitsForForeground() throws Exception {
        main(() -> {
            handler.fullFeaturedInAppDisplayChanged(false);
            handler.handleMessage(ff("F", InAppWebViewMessage.InAppWebViewType.POPUP));
            handler.appWentToForeground();
        });
        Thread.sleep(1500);
        assertEquals("foreground while paused shows nothing", 0, factory.views.size());

        foreground = false;
        main(() -> handler.fullFeaturedInAppDisplayChanged(true));
        Thread.sleep(1500);
        assertEquals("enabled in background waits", 0, factory.views.size());

        foreground = true;
        main(() -> handler.appWentToForeground());
        awaitShown(0);
        assertEquals("F", factory.ids.get(0));
        Thread.sleep(800);
        screenshot("foreground-1-shows-F-after-foreground");
    }

    @Test
    public void mirrorDisplaysWhilePaused_andVisibleFullFeaturedIsNotDismissedByPause() throws Exception {
        main(() -> handler.handleMessage(ff("V", InAppWebViewMessage.InAppWebViewType.BANNER)));
        awaitShown(0);
        main(() -> handler.fullFeaturedInAppDisplayChanged(false));
        Thread.sleep(800);
        screenshot("visible-1-banner-still-visible-after-pause");
        assertTrue("pause must not dismiss visible FF", factory.events.isEmpty());

        // Banner auto-dismisses after its own timeout; then a native mirror must show while FF is paused.
        long deadline = System.currentTimeMillis() + 10_000;
        while (!factory.events.contains("dismissed:V") && System.currentTimeMillis() < deadline) Thread.sleep(200);
        assertTrue(factory.events.toString(), factory.events.contains("dismissed:V"));
        main(() -> {
            handler.handleMessage(ff("V2", InAppWebViewMessage.InAppWebViewType.POPUP));
            handler.handleMessage(mirror("M"));
        });
        Thread.sleep(1500);
        assertEquals("mirror shown once", 1, factory.nativeShows);
        assertEquals("paused FF not presented", 1, factory.views.size());
        screenshot("mirror-1-native-dialog-while-ff-paused");
    }

    @Test
    public void popupDismissedBySystem_releasesQueue() throws Exception {
        main(() -> {
            handler.handleMessage(ff("O", InAppWebViewMessage.InAppWebViewType.POPUP));
            handler.handleMessage(mirror("M")); // Queued behind the popup.
        });
        awaitShown(0);
        assertEquals(0, factory.nativeShows);
        // An outside tap makes PopupWindow dismiss itself. Do the same directly: tap coordinates
        // depend on the screen and popup size, so a real tap is unreliable across devices.
        Field field = InAppWebViewDialog.class.getDeclaredField("popupWindow");
        field.setAccessible(true);
        PopupWindow popup = (PopupWindow) field.get(factory.views.get(0));
        assertTrue("popup can be dismissed by an outside tap", popup.isOutsideTouchable());
        main(popup::dismiss);
        long deadline = System.currentTimeMillis() + 5_000;
        while (factory.nativeShows == 0 && System.currentTimeMillis() < deadline) Thread.sleep(200);
        assertTrue(factory.events.toString(), factory.events.contains("dismissed:O"));
        assertEquals("queued mirror shown after the system dismissal", 1, factory.nativeShows);
        screenshot("system-dismiss-1-mirror-after-popup");
    }

    // --- helpers ---

    private InAppWebViewMessage ff(String id, InAppWebViewMessage.InAppWebViewType type) {
        String color = type == InAppWebViewMessage.InAppWebViewType.BANNER ? "%23e91e63"
                : type == InAppWebViewMessage.InAppWebViewType.POPUP ? "%233f51b5" : "%23009688";
        InAppWebViewMessage message = new InAppWebViewMessage();
        message.setMessageId(id);
        message.setInternalData("{\"inAppDetails\":{\"url\":\"data:text/html\",\"type\":" + type.ordinal() + "}}");
        message.url = "data:text/html,<html><body style='margin:0;background:" + color + ";color:white;"
                + "font:bold 28px sans-serif;padding:24px;min-height:120px'>FF " + id + " (" + type.name() + ")</body></html>";
        message.type = type;
        message.position = InAppWebViewMessage.InAppWebViewPosition.TOP;
        return message;
    }

    private Message mirror(String id) {
        Message message = new Message();
        message.setMessageId(id);
        message.setTitle("Mirror " + id);
        message.setBody("Native mirror in-app while FF is paused");
        message.setInAppStyle(Message.InAppStyle.MODAL);
        return message;
    }

    private void awaitShown(int index) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            if (factory.views.size() > index && factory.views.get(index).wasShown()) return;
            Thread.sleep(200);
        }
        fail("FF view #" + index + " not shown; views=" + factory.ids + " events=" + factory.events);
    }

    /** Seen ids recorded by the SDK (reported lazily) plus any seen reports already sent. */
    private List<String> awaitSeenReports() throws InterruptedException {
        Thread.sleep(1500);
        List<String> reports = new ArrayList<>();
        // Stored as "<id>, <seen timestamp>".
        for (String entry : mobileMessagingCore.getUnreportedSeenMessageIds()) reports.add("\"" + entry.split(",")[0].trim() + "\"");
        ArgumentCaptor<SeenMessages> captor = ArgumentCaptor.forClass(SeenMessages.class);
        verify(mobileApiMessages, atLeast(0)).reportSeen(captor.capture());
        JsonSerializer serializer = new JsonSerializer(false);
        for (SeenMessages seen : captor.getAllValues()) reports.add(serializer.serialize(seen));
        return reports;
    }

    private static boolean contains(List<String> reports, String id) {
        for (String report : reports) if (report.contains("\"" + id + "\"")) return true;
        return false;
    }

    private void screenshot(String name) throws Exception {
        Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try (FileOutputStream stream = new FileOutputStream(new File(out, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
    }

    private static void shell(String command) {
        InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command);
    }

    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }

    /** Real views; wraps the callback only to record dismissed/deferred outcomes. */
    private static class RecordingFactory extends InAppViewFactory {
        final List<InAppWebView> views = Collections.synchronizedList(new ArrayList<>());
        final List<String> ids = Collections.synchronizedList(new ArrayList<>());
        final List<String> events = Collections.synchronizedList(new ArrayList<>());
        volatile int nativeShows;

        @Override
        public InAppWebView create(Activity activity, InAppView.Callback callback, InAppWebViewMessage message) {
            InAppWebView view = super.create(activity, new Recording(callback, message.getMessageId()), message);
            views.add(view);
            ids.add(message.getMessageId());
            return view;
        }

        @Override
        public InAppNativeView create(Activity activity, InAppView.Callback callback, Message message) {
            InAppNativeView real = super.create(activity, callback, message);
            // Mirrors are created when queued; count actual presentations.
            return new InAppNativeView() {
                @Override public void show(Message m, NotificationCategory c, NotificationAction... a) { nativeShows++; real.show(m, c, a); }
                @Override public void showWithImage(Bitmap b, Message m, NotificationCategory c, NotificationAction... a) { nativeShows++; real.showWithImage(b, m, c, a); }
                // The real dialog reports dismissal with itself; let the queue match it.
                @Override public boolean equals(Object o) { return o == this || o == real; }
                @Override public int hashCode() { return real.hashCode(); }
            };
        }

        private class Recording implements InAppView.Callback {
            private final InAppView.Callback delegate;
            private final String id;

            Recording(InAppView.Callback delegate, String id) {
                this.delegate = delegate;
                this.id = id;
            }

            // The handler keys presentations by view, so pass the real view through unchanged.
            @Override public void buttonPressedFor(InAppNativeView v, Message m, NotificationCategory c, NotificationAction a) { delegate.buttonPressedFor(v, m, c, a); }
            @Override public void actionButtonPressedFor(InAppWebView v, Message m, NotificationCategory c, NotificationAction a) { delegate.actionButtonPressedFor(v, m, c, a); }
            @Override public void notificationPressedFor(InAppWebView v, Message m, NotificationAction a, Context ctx) { delegate.notificationPressedFor(v, m, a, ctx); }
            @Override public boolean canPresent(InAppWebView v) { return delegate.canPresent(v); }
            @Override public void dismissed(InAppView v) { events.add("dismissed:" + id); delegate.dismissed(v); }
            @Override public void deferred(InAppWebView v) { events.add("deferred:" + id); delegate.deferred(v); }
        }
    }
}
