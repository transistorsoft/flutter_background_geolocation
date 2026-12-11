package com.transistorsoft.flutter.backgroundgeolocation;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.util.Log;

import androidx.annotation.NonNull;

import com.transistorsoft.locationmanager.adapter.BackgroundGeolocation;
import com.transistorsoft.locationmanager.event.EventName;
import com.transistorsoft.locationmanager.event.HeadlessEvent;
import com.transistorsoft.locationmanager.logger.TSLog;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.embedding.engine.dart.DartExecutor;
import io.flutter.embedding.engine.loader.ApplicationInfoLoader;
import io.flutter.embedding.engine.loader.FlutterApplicationInfo;
import io.flutter.plugin.common.JSONMethodCodec;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;
import io.flutter.view.FlutterCallbackInformation;

public class HeadlessTask implements Runnable {
    private static final String KEY_REGISTRATION_CALLBACK_ID    = "registrationCallbackId";
    private static final String KEY_CLIENT_CALLBACK_ID          = "clientCallbackId";
    static private Long sRegistrationCallbackId;
    static private Long sClientCallbackId;
    // (WO-226) The registration callback id Flutter could not find.  Its events are dropped until registerHeadlessTask()
    // runs again: queued, they would wait for an engine that never initializes.
    private static volatile long sUnresolvedRegistrationCallbackId = -1;

    private Context mContext;

    // Deprecated V2
    // The dispatch channel and registration flag describe the static engine below —
    // all three are torn down together in destroyBackgroundIsolate().
    private static MethodChannel sDispatchChannel;
    private static FlutterEngine sBackgroundFlutterEngine;

    private static final AtomicBoolean sHeadlessTaskRegistered = new AtomicBoolean(false);
    private final List<HeadlessEvent> mEvents = new ArrayList<>();
    // Called by FLTBackgroundGeolocationPlugin
    static boolean register(final Context context, final List<Object> callbacks) {
        BackgroundGeolocation.getThreadPool().execute(new RegistrationTask(context, callbacks));
        return true;
    }

    /**
     * Destroy the background {@link FlutterEngine} spawned for headless-task
     * execution.  Called when the main Activity re-attaches — the headless
     * engine's purpose is to process events while the main isolate is gone,
     * so keeping it alive after the main engine returns is both unnecessary
     * and a source of plugin-channel conflicts that can block the main
     * engine's boot (manifests as a stuck splash / logo on app relaunch
     * while an FGS kept the process alive post-termination).
     */
    static synchronized void destroyBackgroundIsolate() {
        if (sBackgroundFlutterEngine != null) {
            Log.d(BackgroundGeolocation.TAG, "[HeadlessTask] destroying background isolate (main engine attaching)");
            sBackgroundFlutterEngine.destroy();
            sBackgroundFlutterEngine = null;
        }
        // Reset the registration state referring to the destroyed engine.  The
        // HeadlessTask instance is a process-lifetime EventBus singleton: leaving
        // sHeadlessTaskRegistered=true here blocks startBackgroundIsolate() from
        // ever booting a replacement engine, and every subsequent headless event
        // dispatches into the dead DartExecutor ("FlutterJNI was detached") and
        // is silently dropped for the life of the process.
        sHeadlessTaskRegistered.set(false);
        sDispatchChannel = null;
    }

    private void onMethodCall(FlutterEngine engine, MethodCall call, @NonNull MethodChannel.Result result) {
        Log.d(BackgroundGeolocation.TAG, "$ " + call.method);
        if (call.method.equalsIgnoreCase("initialized")) {
            // (WO-226) Flutter binds a message to its handler when it arrives and runs it later on the main looper, so an
            // "initialized" sent just before destroyBackgroundIsolate() still lands here after it.  Setting the flag for
            // an engine that is gone would stop startBackgroundIsolate() booting another, and every headless event would
            // queue until the app is opened again.
            if (engine != sBackgroundFlutterEngine) {
                Log.w(BackgroundGeolocation.TAG, "[HeadlessTask] ignoring initialized from a destroyed background isolate; events queued for next isolate");
                return;
            }
            sHeadlessTaskRegistered.set(true);
            dispatch();
        } else {
            result.notImplemented();
        }
    }

    @SuppressWarnings({"unused"})
    @Subscribe(threadMode=ThreadMode.MAIN)
    public void onHeadlessEvent(HeadlessEvent event) {
        mContext = event.getContext();
        String eventName = event.getName();
        Log.d(BackgroundGeolocation.TAG, "\uD83D\uDC80 [HeadlessTask " + eventName + "]");
        synchronized (mEvents) {
            mEvents.add(event);
        }

        BackgroundGeolocation.getThreadPool().execute(new TaskRunner(event));
    }

    @Override
    public void run() {
        dispatch();
    }

    // Send event to Client.
    private void dispatch() {
        if (sBackgroundFlutterEngine == null) {
            // (WO-226) The flag describes the engine: with none, nothing is registered, and a flag left set would stop
            // startBackgroundIsolate() booting one.
            sHeadlessTaskRegistered.set(false);
            startBackgroundIsolate();
            // (WO-226) No engine started, and startBackgroundIsolate() logged why: nothing is waiting to initialize.
            if (sBackgroundFlutterEngine == null) return;
        }

        if (!sHeadlessTaskRegistered.get()) {
            // Queue up events while background isolate is starting
            Log.d(BackgroundGeolocation.TAG, "[HeadlessTask] waiting for client to initialize");
            return;
        }

        // Snapshot the channel: destroyBackgroundIsolate() nulls it when the main
        // Activity re-attaches.  If it's gone, leave the queued mEvents in place —
        // they'll flush when the next isolate boots and calls "initialized".
        MethodChannel dispatchChannel = sDispatchChannel;
        if (dispatchChannel == null) {
            Log.d(BackgroundGeolocation.TAG, "[HeadlessTask] dispatch channel destroyed; events queued for next isolate");
            return;
        }

        synchronized (mEvents) {
            for (HeadlessEvent event : mEvents) {
                JSONObject response = new JSONObject();
                try {
                    response.put("callbackId", sClientCallbackId);
                    response.put("event", event.getName());
                    response.put("params", getEventObject(event));
                    dispatchChannel.invokeMethod("", response);
                } catch (JSONException | IllegalStateException e) {
                   // TODO TSLog.logger.error(TSLog.error(e.getMessage()));
                    e.printStackTrace();
                }
            }
            mEvents.clear();
        }
    }

    private Object getEventObject(HeadlessEvent event) {
        String name = event.getName();
        Object result = null;
        if (name.equals(EventName.TERMINATE)) {
            result = event.getTerminateEvent();
        } else if (name.equals(EventName.LOCATION)) {
            try {
                result = event.getLocationEvent().toJson();
            } catch (JSONException e) {
                // TODO TSLog.logger.error(e.getMessage(), e);
            }
        } else if (name.equals(EventName.MOTIONCHANGE)) {
            result = event.getMotionChangeEvent().toJson();
        } else if (name.equals(EventName.HTTP)) {
            result = event.getHttpEvent().toJson();
        } else if (name.equals(EventName.PROVIDERCHANGE)) {
            result = event.getProviderChangeEvent().toJson();
        } else if (name.equals(EventName.ACTIVITYCHANGE)) {
            result = event.getActivityChangeEvent().toJson();
        } else if (name.equals(EventName.LOCATIONFILTER)) {
            result = event.getLocationFilterEvent().toJson();
        } else if (name.equals(EventName.SCHEDULE)) {
            result = event.getScheduleEvent();
        } else if (name.equals(EventName.BOOT)) {
            result = event.getBootEvent();
        } else if (name.equals(EventName.GEOFENCE)) {
            result = event.getGeofenceEvent().toJson();
        } else if (name.equals(EventName.GEOFENCESCHANGE)) {
            result = event.getGeofencesChangeEvent().toJson();
        } else if (name.equals(EventName.HEARTBEAT)) {
            result = event.getHeartbeatEvent().toJson();
        } else if (name.equals(EventName.CONNECTIVITYCHANGE)) {
            result = event.getConnectivityChangeEvent().toJson();
        } else if (name.equals(EventName.POWERSAVECHANGE)) {
            result = event.getPowerSaveChangeEvent().isPowerSaveMode();
        } else if (name.equals(EventName.ENABLEDCHANGE)) {
            result = event.getEnabledChangeEvent();
        } else if (name.equals(EventName.AUTHORIZATION)) {
            result = event.getAuthorizationEvent().toJson();
        } else if (name.equalsIgnoreCase(EventName.NOTIFICATIONACTION)) {
            result = event.getNotificationEvent();
        } else {
            // TODO TSLog.logger.warn(TSLog.warn("Unknown Headless Event: " + name));
        }
        return result;
    }

    private void startBackgroundIsolate() {
        if (sBackgroundFlutterEngine != null) {
            Log.w(BackgroundGeolocation.TAG, "Background isolate already started");
            return;
        }

        // (WO-226) Don't boot and destroy an engine per event for a callback already not found.
        if (sRegistrationCallbackId == sUnresolvedRegistrationCallbackId) {
            dropEvents("headless callback not found: " + sRegistrationCallbackId);
            return;
        }

        FlutterApplicationInfo info = ApplicationInfoLoader.load(mContext);
        String appBundlePath = info.flutterAssetsDir;

        if (appBundlePath == null || sHeadlessTaskRegistered.get()) {
            // Never fail silently here: a declined start means headless events queue forever.
            Log.w(BackgroundGeolocation.TAG, "[HeadlessTask] cannot start background isolate (appBundlePath=" + appBundlePath + ", registered=" + sHeadlessTaskRegistered.get() + ")");
            return;
        }

        AssetManager assets = mContext.getAssets();
        final FlutterEngine engine = new FlutterEngine(mContext);
        sBackgroundFlutterEngine = engine;
        DartExecutor executor = engine.getDartExecutor();
        // Create the Transmitter channel
        sDispatchChannel = new MethodChannel(executor, BackgroundGeolocationModule.PLUGIN_ID + "/headless", JSONMethodCodec.INSTANCE);
        // (WO-226) Bound to this engine: this one HeadlessTask serves every engine, so only the handler knows whose
        // "initialized" it receives.
        sDispatchChannel.setMethodCallHandler((call, result) -> onMethodCall(engine, call, result));

        FlutterCallbackInformation callbackInfo = FlutterCallbackInformation.lookupCallbackInformation(sRegistrationCallbackId);

        if (callbackInfo == null) {
            // (WO-226) Tear down what was just created: this engine will never send "initialized", and left in place it
            // would hold every later event in mEvents.  The lookup stays after new FlutterEngine: in a cold process, the
            // engine's construction is what loads Flutter's callback cache.
            sDispatchChannel = null;
            engine.destroy();
            sBackgroundFlutterEngine = null;
            sUnresolvedRegistrationCallbackId = sRegistrationCallbackId;
            dropEvents("Fatal: failed to find callback: " + sRegistrationCallbackId);
            return;
        }
        DartExecutor.DartCallback dartCallback = new DartExecutor.DartCallback(assets, appBundlePath, callbackInfo);
        executor.executeDartCallback(dartCallback);
    }

    // (WO-226) With no callback to run them, queued events are dropped, not kept: mEvents would grow with every event.
    private void dropEvents(String reason) {
        synchronized (mEvents) {
            Log.e(BackgroundGeolocation.TAG, "[HeadlessTask] " + reason + "; dropping " + mEvents.size() + " headless event(s) until registerHeadlessTask() runs again");
            mEvents.clear();
        }
    }
    /**
     * Persist callbacks in Background-thread.
     */
    static class RegistrationTask implements Runnable {
        private Context mContext;
        private List<Object> mCallbacks;

        RegistrationTask(Context context, List<Object>callbacks) {
            mContext = context;
            mCallbacks = callbacks;
        }

        @Override
        public void run() {
            SharedPreferences prefs = mContext.getSharedPreferences(HeadlessTask.class.getName(), Context.MODE_PRIVATE);

            // There is weirdness with the class of these callbacks (Integer vs Long) between assembleDebug vs assembleRelease.
            Object cb1 = mCallbacks.get(0);
            Object cb2 = mCallbacks.get(1);

            SharedPreferences.Editor editor = prefs.edit();
            if (cb1.getClass() == Long.class) {
                editor.putLong(KEY_REGISTRATION_CALLBACK_ID, (Long) cb1);
            } else if (cb1.getClass() == Integer.class) {
                editor.putLong(KEY_REGISTRATION_CALLBACK_ID, ((Integer) cb1).longValue());
            }

            if (cb2.getClass() == Long.class) {
                editor.putLong(KEY_CLIENT_CALLBACK_ID, (Long) cb2);
            } else if (cb2.getClass() == Integer.class) {
                editor.putLong(KEY_CLIENT_CALLBACK_ID, ((Integer) cb2).longValue());
            }
            editor.apply();

            sRegistrationCallbackId = prefs.getLong(KEY_REGISTRATION_CALLBACK_ID, -1);
            sClientCallbackId = prefs.getLong(KEY_CLIENT_CALLBACK_ID, -1);
            // (WO-226) Retry a failed lookup after any registration, even of the same id: a handle is a hash of the
            // function's name, class and library, and registering it is what writes it back into Flutter's callback cache.
            sUnresolvedRegistrationCallbackId = -1;
        }
    }

    class TaskRunner implements Runnable {
        private HeadlessEvent mEvent;
        TaskRunner(HeadlessEvent event) {
            mEvent = event;
        }
        @Override
        public void run() {
            SharedPreferences prefs = mEvent.getContext().getSharedPreferences(HeadlessTask.class.getName(), Context.MODE_PRIVATE);
            sRegistrationCallbackId = prefs.getLong(KEY_REGISTRATION_CALLBACK_ID, -1);
            sClientCallbackId = prefs.getLong(KEY_CLIENT_CALLBACK_ID, -1);

            if ((sRegistrationCallbackId == -1) || (sClientCallbackId == -1)) {
                // TODO TSLog.logger.error(TSLog.error("Invalid Headless Callback ids.  Cannot handle headless event"));
                return;
            }

            BackgroundGeolocation.getUiHandler().post(HeadlessTask.this);
        }
    }
}
