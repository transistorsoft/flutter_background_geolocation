package com.transistorsoft.flutter.backgroundgeolocation;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.common.GoogleApiAvailability;
import com.transistorsoft.flutter.backgroundgeolocation.streams.*;

import com.transistorsoft.locationmanager.adapter.BackgroundGeolocation;
import com.transistorsoft.locationmanager.adapter.Actions;
import com.transistorsoft.locationmanager.config.TSConfig;
import com.transistorsoft.locationmanager.adapter.callback.TSBackgroundTaskCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSEmailLogCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSGeofenceExistsCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSGetCountCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSGetGeofenceCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSGetGeofencesCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSGetLocationsCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSGetLogCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSInsertLocationCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSLocationCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSPlayServicesConnectErrorCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSRequestPermissionCallback;
import com.transistorsoft.locationmanager.adapter.callback.TSSyncCallback;
import com.transistorsoft.locationmanager.http.TSAuthorization;
import com.transistorsoft.locationmanager.http.TransistorAuthorizationToken;
import com.transistorsoft.locationmanager.config.edit.Editor;
import com.transistorsoft.locationmanager.data.LocationModel;
import com.transistorsoft.locationmanager.data.LocationQuery;
import com.transistorsoft.locationmanager.data.SQLQuery;
import com.transistorsoft.locationmanager.device.DeviceInfo;
import com.transistorsoft.locationmanager.device.DeviceSettingsRequest;
import com.transistorsoft.locationmanager.event.LocationEvent;
import com.transistorsoft.locationmanager.event.TerminateEvent;
import com.transistorsoft.locationmanager.geofence.TSGeofence;
import com.transistorsoft.locationmanager.location.TSCurrentPositionRequest;
import com.transistorsoft.locationmanager.location.TSWatchPositionRequest;
import com.transistorsoft.locationmanager.logger.TSLog;
import com.transistorsoft.locationmanager.scheduler.TSScheduleManager;
import com.transistorsoft.locationmanager.util.Sensors;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import io.flutter.plugin.common.BinaryMessenger;
import io.flutter.plugin.common.EventChannel;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;

public class BackgroundGeolocationModule  implements MethodChannel.MethodCallHandler, Application.ActivityLifecycleCallbacks {
    private static BackgroundGeolocationModule sInstance;

    static BackgroundGeolocationModule getInstance() {
        if (sInstance == null) {
            sInstance = getInstanceSynchronized();
        }
        return sInstance;
    }

    static synchronized BackgroundGeolocationModule getInstanceSynchronized() {
        if (sInstance == null) sInstance = new BackgroundGeolocationModule();
        return sInstance;
    }

    public static final String PLUGIN_ID                  = "com.transistorsoft/flutter_background_geolocation";
    private static final String METHOD_CHANNEL_NAME         = PLUGIN_ID + "/methods";
    private static final String ACTION_RESET             = "reset";
    private static final String ACTION_READY             = "ready";
    private static final String ACTION_REGISTER_HEADLESS_TASK = "registerHeadlessTask";
    private static final String ACTION_GET_STATE         = "getState";
    private static final String ACTION_LOG               = "log";
    private static final String ACTION_REQUEST_SETTINGS  = "requestSettings";
    private static final String ACTION_SHOW_SETTINGS     = "showSettings";
    private static final String ACTION_REGISTER_PLUGIN   = "registerPlugin";
    private static final String ACTION_REQUEST_TEMPORARY_FULL_ACCURACY = "requestTemporaryFullAccuracy";
    private static final String JOB_SERVICE_CLASS         = "com.transistorsoft.flutter.backgroundgeolocation.HeadlessTask";
    private boolean mIsInitialized  = false;
    private boolean mReady          = false;
    private final Map<BinaryMessenger, MethodChannel> mMethodChannels = new HashMap<>();
    private final Map<BinaryMessenger, List<EventChannel.StreamHandler>> mStreamHandlers = new HashMap<>();
    private final List<BinaryMessenger> mMessengers = new ArrayList<>();
    private Context mContext;
    private Activity mActivity;
    private WatchPositionStreamHandler mWatchPositionStreamHandler;
    private final AtomicInteger mWatchIdCounter = new AtomicInteger(0);

    void onAttachedToEngine(Context context, final BinaryMessenger messenger) {
        mContext = context;

        mMessengers.add(messenger);
        MethodChannel methodChannel = new MethodChannel(messenger, METHOD_CHANNEL_NAME);
        methodChannel.setMethodCallHandler(this);
        mMethodChannels.put(messenger, methodChannel);

        if (mActivity != null) {
            registerHandlersForMessenger(messenger);
        }
    }

    void onDetachedFromEngine(final BinaryMessenger messenger) {
        mMessengers.remove(messenger);

        @Nullable MethodChannel methodChannel = mMethodChannels.remove(messenger);
        if (methodChannel != null) {
            methodChannel.setMethodCallHandler(null);
        }

        cancelStreamHandlersForMessenger(messenger);
    }

    void setActivity(@Nullable final Activity activity) {
        if (activity != null) {
            if (mActivity != null) {
                if (mActivity.hashCode() == activity.hashCode()) return;
                mActivity.getApplication().unregisterActivityLifecycleCallbacks(this);
            }
            activity.getApplication().registerActivityLifecycleCallbacks(this);

            // Tear down any lingering headless FlutterEngine spawned by
            // HeadlessTask while the main Activity was gone.  Keeping it
            // alive alongside the main engine risks plugin-channel conflicts
            // that can block the main engine's boot (stuck splash / logo).
            HeadlessTask.destroyBackgroundIsolate();

            mReady = false;
            mIsInitialized = false;

            registerHandlersForAllMessengers();

            // (WO-208) The set-up commits config, so it runs in the SDK's own queue (setUpAsync, WO-209): Dart's calls,
            // the streams' listens and cancels, and onActivityStarted's SDK work all go through getInstanceAsync, and
            // so come after it.  On the SDK's pool it was unordered: a release build's first ready() could commit
            // while it did, and the set-up's older copy of the config put the config from before ready() back.
            BackgroundGeolocation.setUpAsync(mContext, adapter -> {
                // flutter#1715: never hand the Activity to the SDK from this thread.  We are still inside
                // FlutterActivity.onCreate, before its setContentView(): getInstance(activity) and
                // setActivity(activity) reach Window.getDecorView(), whose lazy installDecor() races the main
                // thread's and can leave the window on an empty DecorView (black screen) or crash setContentView().
                new Handler(Looper.getMainLooper()).post(() -> {
                    // Detached, or replaced by another Activity, before the main thread got here.
                    if (mActivity != activity) return;
                    adapter.setActivity(activity);
                });
                adapter.removeListeners();
                TSConfig.getInstance(mContext.getApplicationContext()).setUpForBridge(JOB_SERVICE_CLASS);
            });
        } else if (mActivity != null) {
            Application app = mActivity.getApplication();
            if (app != null) {
                app.unregisterActivityLifecycleCallbacks(this);
            }
            cancelStreamHandlersForAllMessengers();            
        }
        mActivity = activity;
    }

    /**
     * An engine detached from its Activity.  Android can destroy an old Activity after its replacement has attached with
     * a new engine; {@link #setActivity} with null would then cancel the new engine's event streams, and Dart is not told.
     * The old engine's own streams are cancelled in {@link #onDetachedFromEngine}.
     */
    void detachActivity(@Nullable final Activity activity) {
        if (mActivity != activity) return;
        setActivity(null);
    }

    /**
     * The engine outlived a configuration-change recreation of its Activity: adopt the new instance without the
     * first-attach work of {@link #setActivity}, whose removeListeners() would silence the surviving Dart isolate's
     * event streams.
     */
    void reattachActivity(@NonNull final Activity activity) {
        if (mActivity == activity) return;
        mActivity = activity;
        // flutter#1715: we are inside FlutterActivity.onCreate, before its setContentView(), so hand the Activity over
        // on the main thread once that returns.  A native SDK that already adopted the recreated Activity ignores it.
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override public void run() {
                if (mActivity != activity) return;
                BackgroundGeolocation.getInstance(mContext.getApplicationContext()).setActivity(activity);
            }
        });
    }

    private void registerHandlersForAllMessengers() {
        synchronized (mMessengers) {
            for (BinaryMessenger messenger : mMessengers) {
                registerHandlersForMessenger(messenger);
            }
        }
    }

    private void registerHandlersForMessenger(BinaryMessenger messenger) {
        synchronized (mStreamHandlers) {
            if (mStreamHandlers.containsKey(messenger)) return;
        }

        List<EventChannel.StreamHandler> streamHandlers = new ArrayList<>();

        streamHandlers.add(new LocationStreamHandler().register(mContext, messenger));
        streamHandlers.add(new MotionChangeStreamHandler().register(mContext, messenger));
        streamHandlers.add(new LocationFilterStreamHandler().register(mContext, messenger));
        streamHandlers.add(new ActivityChangeStreamHandler().register(mContext, messenger));
        streamHandlers.add(new GeofencesChangeStreamHandler().register(mContext, messenger));
        streamHandlers.add(new GeofenceStreamHandler().register(mContext, messenger));
        streamHandlers.add(new HeartbeatStreamHandler().register(mContext, messenger));
        streamHandlers.add(new HttpStreamHandler().register(mContext, messenger));
        streamHandlers.add(new ScheduleStreamHandler().register(mContext, messenger));
        streamHandlers.add(new ConnectivityChangeStreamHandler().register(mContext, messenger));
        streamHandlers.add(new EnabledChangeStreamHandler().register(mContext, messenger));
        streamHandlers.add(new ProviderChangeStreamHandler().register(mContext, messenger));
        streamHandlers.add(new PowerSaveChangeStreamHandler().register(mContext, messenger));
        streamHandlers.add(new NotificationActionStreamHandler().register(mContext, messenger));
        streamHandlers.add(new AuthorizationStreamHandler().register(mContext, messenger));

        mWatchPositionStreamHandler = new WatchPositionStreamHandler();
        streamHandlers.add(mWatchPositionStreamHandler.register(mContext, messenger));

        synchronized (mStreamHandlers) {
            mStreamHandlers.put(messenger, streamHandlers);
        }
    }

    private void cancelStreamHandlersForAllMessengers() {
        synchronized (mMessengers) {
            for (BinaryMessenger messenger : mMessengers) {
                cancelStreamHandlersForMessenger(messenger);
            }
        }
    }

    private void cancelStreamHandlersForMessenger(BinaryMessenger messenger) {
        @Nullable List<EventChannel.StreamHandler> streamHandlers;
        synchronized (mStreamHandlers) {
            streamHandlers = mStreamHandlers.remove(messenger);
        }
        if (streamHandlers == null) return;

        for (final EventChannel.StreamHandler handler : streamHandlers) {
            // (WO-190) Through the same queue as the stream's own listen and cancel (StreamHandler.register), so it
            // cannot overtake a listen still waiting for the SDK to be built.
            BackgroundGeolocation.getInstanceAsync(mContext, adapter -> handler.onCancel(null));
        }
    }

    private void initializeLocationManager(Activity activity) {
        mIsInitialized = true;

        if (activity == null) {
            return;
        }
        // (WO-190) onActivityStarted, on main, at launch: the SDK's pool may still be building the SDK (setActivity),
        // and getInstance() would wait here for the class lock.  Through the same queue as Dart's calls.
        BackgroundGeolocation.getInstanceAsync(mContext, bgGeo -> {
            bgGeo.setActivity(activity);
            // Handle play-services connect errors.
            bgGeo.onPlayServicesConnectError((new TSPlayServicesConnectErrorCallback() {
                @Override
                public void onPlayServicesConnectError(int errorCode) {
                    handlePlayServicesConnectError(errorCode);
                }
            }));
        });
    }

    // Shows Google Play Services error dialog prompting user to install / update play-services.
    private void handlePlayServicesConnectError(Integer errorCode) {
        if (mActivity == null) {
            return;
        }
        GoogleApiAvailability.getInstance().getErrorDialog(mActivity, errorCode, 1001).show();
    }

    // (WO-078) Every rejection fills `message`: a failure string with no separate code goes in both code and message,
    // result.error(text, text, null).  Never change a code to do it: Dart and customers match on it ("404", "403").
    // Only the numeric location-error codes (LocationError) and requestPermission's status keep a null message.
    /**
     * (WO-190) A call waits for the SDK to be built without blocking the main thread it arrives on, and calls keep their
     * order.  Dart's first calls come while the SDK's pool may still be building it (setActivity), and ready() asks for
     * TSConfig first: it used to wait here, on main, for the whole of TSConfig's constructor (an ANR where that takes
     * seconds: react-native-background-geolocation #2677's class).  Built, a call runs at once, as before.
     */
    @Override
    public void onMethodCall(@NonNull final MethodCall call, @NonNull final MethodChannel.Result result) {
        BackgroundGeolocation.getInstanceAsync(mContext, adapter -> handleMethodCall(call, result));
    }

    @SuppressWarnings("unchecked")
    private void handleMethodCall(@NonNull MethodCall call, @NonNull MethodChannel.Result result) {
        if (call.method.equalsIgnoreCase(ACTION_READY)) {
            Map<String, Object> params = (Map<String, Object>) call.arguments;
            ready(params, result);
        } else if (call.method.equals(ACTION_GET_STATE)) {
            getState(result);

        } else if (call.method.equalsIgnoreCase(Actions.START)) {
            start(result);
        } else if (call.method.equalsIgnoreCase(Actions.STOP)) {
            stop(result);
        } else if (call.method.equalsIgnoreCase(Actions.START_GEOFENCES)) {
            startGeofences(result);
        } else if (call.method.equalsIgnoreCase(Actions.START_SCHEDULE)) {
            startSchedule(result);
        } else if (call.method.equalsIgnoreCase(Actions.STOP_SCHEDULE)) {
            stopSchedule(result);
        } else if (call.method.equalsIgnoreCase(Actions.START_BACKGROUND_TASK)) {
            startBackgroundTask(result);
        } else if (call.method.equalsIgnoreCase(Actions.FINISH)) {
            stopBackgroundTask((int) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(ACTION_RESET)) {
            reset(call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.SET_CONFIG)) {
            setConfig((Map) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.CHANGE_PACE)) {
            changePace(call, result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_CURRENT_POSITION)) {
            getCurrentPosition((Map) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.WATCH_POSITION)) {
            watchPosition((Map) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.STOP_WATCH_POSITION)) {
            stopWatchPosition(result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_LOCATIONS)) {
            getLocations((Map) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.INSERT_LOCATION)) {
            insertLocation((Map) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_COUNT)) {
            getCount(result);
        } else if (call.method.equalsIgnoreCase(Actions.DESTROY_LOCATIONS)) {
            destroyLocations(result);
        } else if (call.method.equalsIgnoreCase(Actions.DESTROY_LOCATION)) {
            destroyLocation((String) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.SYNC)) {
            sync(result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_ODOMETER)) {
            getOdometer(result);
        } else if (call.method.equalsIgnoreCase(Actions.SET_ODOMETER)) {
            setOdometer((Double) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.ADD_GEOFENCE)) {
            addGeofence((Map) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.ADD_GEOFENCES)) {
            addGeofences((List) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.REMOVE_GEOFENCE)) {
            removeGeofence((String) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.REMOVE_GEOFENCES)) {
            removeGeofences(call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_GEOFENCES)) {
            getGeofences(result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_GEOFENCE)) {
            getGeofence((String) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.GEOFENCE_EXISTS)) {
            geofenceExists((String) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(TSLog.ACTION_LOG)) {
            log((List) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(TSLog.ACTION_GET_LOG)) {
            getLog((Map) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(TSLog.ACTION_EMAIL_LOG)) {
            emailLog((List) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(TSLog.ACTION_UPLOAD_LOG)) {
            uploadLog((List) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.DESTROY_LOG)) {
            destroyLog(result);
        } else if (call.method.equalsIgnoreCase(ACTION_LOG)) {
            Map<String, String> args = (Map) call.arguments;
            log(args.get("level"), args.get("message"), result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_SENSORS)) {
            getSensors(result);
        } else if (call.method.equalsIgnoreCase(Actions.IS_POWER_SAVE_MODE)) {
            isPowerSaveMode(result);
        } else if (call.method.equalsIgnoreCase(Actions.IS_IGNORING_BATTERY_OPTIMIZATIONS)) {
            isIgnoringBatteryOptimizations(result);
        } else if (call.method.equalsIgnoreCase(ACTION_REQUEST_SETTINGS)) {
            requestSettings((List) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(ACTION_SHOW_SETTINGS)) {
            showSettings((List) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(DeviceInfo.ACTION_GET_DEVICE_INFO)) {
            getDeviceInfo(result);
        } else if (call.method.equalsIgnoreCase(Actions.PLAY_SOUND)) {
            playSound((String) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(ACTION_REGISTER_HEADLESS_TASK)) {
            registerHeadlessTask((List<Object>) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(Actions.GET_PROVIDER_STATE)) {
            getProviderState(result);
        } else if (call.method.equalsIgnoreCase(Actions.REQUEST_PERMISSION)) {
            requestPermission((String) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(ACTION_REQUEST_TEMPORARY_FULL_ACCURACY)) {
            requestTemporaryFullAccuracy((String) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(ACTION_REGISTER_PLUGIN)) {
            // No implementation; iOS only.
            result.success(true);
        } else if (call.method.equalsIgnoreCase(TransistorAuthorizationToken.ACTION_GET)) {
            getTransistorToken((List) call.arguments, result);
        } else if (call.method.equalsIgnoreCase(TransistorAuthorizationToken.ACTION_DESTROY)) {
            destroyTransistorToken((String) call.arguments, result);
        } else {
            result.notImplemented();
        }
    }

    private void registerHeadlessTask(List<Object> callbacks, MethodChannel.Result result) {
        if (HeadlessTask.register(mContext, callbacks)) {
            result.success(true);
        } else {
            String failure = "Failed to registerHeadlessTask.  Callback IDs: " + callbacks.toString();
            result.error(failure, failure, null);  // (WO-078)
        }
    }

    private void getState(MethodChannel.Result result) {
        resultWithState(result);
    }

    @SuppressWarnings("unchecked")
    private void ready(@NonNull Map<String, Object> params, final MethodChannel.Result result) {
        boolean reset = (!params.containsKey("reset")) || (boolean) params.get("reset");
        TSConfig config = TSConfig.getInstance(mContext);
        if (mReady) {
            if (reset) {
                Log.w(BackgroundGeolocation.TAG, TSLog.warn("#ready already called.  Redirecting to #setConfig"));
                setConfig(params, result);
            } else {
                Log.w(BackgroundGeolocation.TAG, TSLog.warn("#ready already called.  Config ignored since reset:false"));
                resultWithState(result);
            }
            return;
        }

        mReady = true;

        if (config.isFirstBoot()) {
            if (!applyConfig(params, result)) {
                return;
            }
        } else {
            if (reset) {
                if (!resetConfig(params, result)) {
                    return;
                }
            } else if (params.containsKey(TSAuthorization.NAME)) {
                Map<String, Object> options = (Map<String, Object>) params.get(TSAuthorization.NAME);
                if (options != null) {
                    Editor ed = config.edit();
                    ed.auth().setAuthorization(options);
                    ed.commit();
                }
            }
        }
        BackgroundGeolocation.getInstance(mContext).ready(new TSCallback() {
            @Override public void onSuccess() { resultWithState(result); }
            @Override public void onFailure(String error) {
                result.error(error, error, null);  // (WO-078)
            }
        });
    }

    private void start(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).start(new TSCallback() {
            @Override public void onSuccess() { resultWithState(result); }
            @Override public void onFailure(String error) {
                result.error(error, error, null);  // (WO-078)
            }
        });
    }

    private void setConfig(Map<String, Object> config, MethodChannel.Result result) {
        if (!applyConfig(config, result)) return;
        resultWithState(result);
    }

    @SuppressWarnings("unchecked")
    private void reset(Object args, MethodChannel.Result result) {
        Map<String, Object> params = (args != null && args.getClass() == HashMap.class) ? (HashMap) args : new HashMap<>();
        // A bare reset() takes the same path as the other bridges, so the core keeps headlessJobService.  (WO-061)
        if (!resetConfig(params, result)) return;
        resultWithState(result);
    }

    private void startGeofences(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).startGeofences(new TSCallback() {
            @Override public void onSuccess() { resultWithState(result); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void startSchedule(MethodChannel.Result result) {
        if (BackgroundGeolocation.getInstance(mContext).startSchedule()) {
            resultWithState(result);
        } else {
            String failure = "Failed to start schedule.  Did you configure a #schedule?";
            result.error(failure, failure, null);  // (WO-078)
        }
    }

    private void stopSchedule(MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).stopSchedule();
        resultWithState(result);
    }

    private void stop(final MethodChannel.Result result) {
        final BackgroundGeolocation bgGeo = BackgroundGeolocation.getInstance(mContext);
        bgGeo.stop(new TSCallback() {
            @Override public void onSuccess() {
                resultWithState(result);
            }
            @Override public void onFailure(String error) {
                result.error(error, error, null);  // (WO-078)
            }
        });
    }

    private void changePace(@NonNull MethodCall call, final MethodChannel.Result result) {
        final boolean isMoving = (boolean) call.arguments;
        BackgroundGeolocation.getInstance(mContext).changePace(isMoving, new TSCallback() {
            // (WO-033) The State the types declare, resolved once the adapter reports success —
            // the same helper start() uses.  This echoed the caller's own argument until now.
            @Override public void onSuccess() {
                resultWithState(result);
            }
            @Override public void onFailure(String error) {
                String failure = error.toString();
                result.error(failure, failure, null);  // (WO-078)
            }
        });
    }

    @SuppressWarnings("unchecked")
    private void getCurrentPosition(@NonNull Map<String, Object> options, final MethodChannel.Result result) {
        TSCurrentPositionRequest.Builder builder = new TSCurrentPositionRequest.Builder(mContext);

        builder.setCallback(new TSLocationCallback() {
            @Override public void onLocation(LocationEvent event) {
                result.success(event.toMap());
            }
            @Override public void onError(Integer errorCode) {
                result.error(errorCode.toString(), null, null);
            }
        });

        if (options.containsKey("samples"))         { builder.setSamples((int) options.get("samples")); }
        if (options.containsKey("persist"))         { builder.setPersist((boolean) options.get("persist")); }
        if (options.containsKey("timeout"))         { builder.setTimeout((int) options.get("timeout")); }
        if (options.containsKey("maximumAge"))      { builder.setMaximumAge(((Integer) options.get("maximumAge")).longValue()); }
        if (options.containsKey("allowStale"))      { builder.setAllowStale((boolean) options.get("allowStale")); }
        if (options.containsKey("desiredAccuracy")) { builder.setDesiredAccuracy((double) options.get("desiredAccuracy")); }
        if (options.containsKey("extras")) {
            Object extras = options.get("extras");
            if ((extras != null) && (extras.getClass() == HashMap.class)) {
                try {
                    builder.setExtras(mapToJson((HashMap) extras));
                } catch (JSONException e) {
                    String failure = e.getMessage();
                    result.error(failure, failure, null);  // (WO-078)
                    e.printStackTrace();
                    return;
                }
            }
        }

        BackgroundGeolocation.getInstance(mContext).getCurrentPosition(builder.build());
    }

    @SuppressWarnings("unchecked")
    private void watchPosition(@NonNull Map<String, Object> options, final MethodChannel.Result result) {
        TSWatchPositionRequest.Builder builder = new TSWatchPositionRequest.Builder(mContext);

        final int watchId = mWatchIdCounter.incrementAndGet();

        builder.setCallback(new TSLocationCallback() {
            @Override public void onLocation(LocationEvent event) {
                mWatchPositionStreamHandler.emit(watchId, event);
            }
            @Override public void onError(Integer error) {
                // TODO
            }
        });

        if (options.containsKey("interval")) {
            builder.setInterval(((Number) options.get("interval")).longValue());
        }
        if (options.containsKey("persist")) {
            builder.setPersist((boolean) options.get("persist"));
        }
        if (options.containsKey("desiredAccuracy")) {
            builder.setDesiredAccuracy(((Number) options.get("desiredAccuracy")).doubleValue());
        }
        if (options.containsKey("extras")) {
            try {
                builder.setExtras(mapToJson((Map) options.get("extras")));
            } catch (JSONException e) {
                String failure = e.getMessage();
                result.error(failure, failure, null);  // (WO-078)
                return;
            }
        }
        BackgroundGeolocation.getInstance(mContext).watchPosition(builder.build());
        result.success(watchId);
    }

    private void stopWatchPosition(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).stopWatchPosition(new TSCallback() {
            @Override
            public void onSuccess() {
                result.success(true);
            }

            @Override
            public void onFailure(String error) {
                result.error(error, error, null);  // (WO-078)
            }
        });
    }

    private void getLocations(Map params, final MethodChannel.Result result) {
        LocationQuery query = LocationQuery.fromMap(params);
        BackgroundGeolocation.getInstance(mContext).getLocations(query, new TSGetLocationsCallback() {
            @Override public void onSuccess(List<LocationModel> records) {
                JSONArray rs = new JSONArray();
                for (LocationModel location : records) {
                    rs.put(location.json);
                }
                try {
                    result.success(toList(rs));
                } catch (JSONException e) {
                    String failure = e.getMessage();
                    result.error(failure, failure, null);  // (WO-078)
                }
            }
            @Override public void onFailure(Integer error) { result.error(error.toString(), null, null); }
        });
    }

    private void insertLocation(Map<String, Object> params, final MethodChannel.Result result) {
        JSONObject json;
        try {
            json = mapToJson(params);
        } catch (JSONException e) {
            String failure = e.getMessage();
            result.error(failure, failure, null);  // (WO-078)
            e.printStackTrace();
            return;
        }
        BackgroundGeolocation.getInstance(mContext).insertLocation(json, new TSInsertLocationCallback() {
            @Override public void onSuccess(String uuid) { result.success(uuid); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void getCount(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).getCount(new TSGetCountCallback() {
            @Override public void onSuccess(Integer count) { result.success(count); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void destroyLocations(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).destroyLocations(new TSCallback() {
            @Override public void onSuccess() { result.success(true); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void destroyLocation(final String uuid, final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).destroyLocation(uuid, new TSCallback() {
            @Override public void onSuccess() {
                result.success(true);
            }
            @Override public void onFailure(String error) {
                result.error(error, error, null);
            }
        });
    }

    private void sync(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).sync(new TSSyncCallback() {
            @Override public void onSuccess(List<LocationModel> records) {
                try {
                    JSONArray rs = new JSONArray();
                    for (LocationModel location : records) {
                        rs.put(location.json);
                    }
                    result.success(toList(rs));
                } catch (JSONException e) {
                    String failure = e.getMessage();
                    result.error(failure, failure, null);  // (WO-078)
                }
            }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void getOdometer(@NonNull MethodChannel.Result result) {
        result.success(BackgroundGeolocation.getInstance(mContext).getOdometer().doubleValue());
    }

    private void setOdometer(@NonNull Double odometer, final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).setOdometer(odometer, new TSLocationCallback() {
            @Override public void onLocation(LocationEvent event) {
                result.success(event.toMap());
            }
            @Override public void onError(Integer errorCode) {
                result.error(errorCode.toString(), null, null);
            }
        });
    }

    private void addGeofence(Map<String, Object> params, final MethodChannel.Result result) {
        try {
            BackgroundGeolocation.getInstance(mContext).addGeofence(buildGeofence(params), new TSCallback() {
                @Override public void onSuccess() { result.success(true); }
                @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
            });
        } catch (TSGeofence.Exception e) {
            String failure = e.getMessage();
            result.error(failure, failure, null);  // (WO-078)
        }
    }

    private void addGeofences(@NonNull final List<Map<String, Object>> data, final MethodChannel.Result result) {
        // (WO-107) onMethodCall runs on the main thread, and building a polygon geofence computes its minimum
        // enclosing circle: thousands of them held the UI until they were done.  Build on the SDK's pool; the
        // SDK answers on the main thread, and a build failure is posted back to it.
        BackgroundGeolocation.getThreadPool().execute(new Runnable() {
            @Override public void run() {
                List<TSGeofence> geofences = new ArrayList<>();
                try {
                    for (int n=0;n<data.size();n++) {
                        geofences.add(buildGeofence(data.get(n)));
                    }
                } catch (TSGeofence.Exception | RuntimeException e) {
                    // (WO-107) Nothing may escape the pool's Runnable: an exception there kills the app, where on the
                    // main thread the method channel answered it as an error.  A value of the wrong type
                    // (buildGeofence's casts) is answered like an invalid geofence.
                    final String failure = e.getMessage() != null ? e.getMessage() : e.toString();
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        @Override public void run() {
                            result.error(failure, failure, null);  // (WO-078)
                        }
                    });
                    return;
                }

                BackgroundGeolocation.getInstance(mContext).addGeofences(geofences, new TSCallback() {
                    @Override public void onSuccess() {
                        result.success(true);
                    }
                    @Override public void onFailure(String error) {
                        result.error(error, error, null);  // (WO-078)
                    }
                });
            }
        });
    }

    private void removeGeofence(String identifier, final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).removeGeofence(identifier, new TSCallback() {
            @Override public void onSuccess() { result.success(true);
            }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void removeGeofences(Object args, final MethodChannel.Result result) {
        // (WO-053) An empty list means "remove all" to the core: only an omitted (null) argument becomes [],
        // a malformed one answers an error.
        List<String> identifiers = new ArrayList<>();
        if (args instanceof List) {
            List<?> list = (List<?>) args;
            for (int n = 0; n < list.size(); n++) {
                if (!(list.get(n) instanceof String)) {
                    String failure = "removeGeofences: identifier at index " + n + " is not a String";
                    result.error(failure, failure, null);  // (WO-078)
                    return;
                }
                identifiers.add((String) list.get(n));
            }
        } else if (args != null) {
            String failure = "removeGeofences: identifiers must be a List";
            result.error(failure, failure, null);  // (WO-078)
            return;
        }
        BackgroundGeolocation.getInstance(mContext).removeGeofences(identifiers, new TSCallback() {
            @Override public void onSuccess() { result.success(true); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void getGeofences(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).getGeofences(new TSGetGeofencesCallback() {
            @Override public void onSuccess(List<TSGeofence> geofences) {
                try {
                    List<Map<String, Object>> rs = new ArrayList<>();
                    for (TSGeofence geofence : geofences) {
                        rs.add(geofenceToMap(geofence));
                    }
                    result.success(rs);
                } catch (JSONException e) {
                    e.printStackTrace();
                    String failure = e.getMessage();
                    result.error(failure, failure, null);  // (WO-078)
                }
            }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void getGeofence(String identifier, final MethodChannel.Result result) {
        if (identifier == null) {
            String failure = "Invalid geofence identifier: " + identifier;
            result.error(failure, failure, null);  // (WO-078)
            return;
        }
        BackgroundGeolocation.getInstance(mContext).getGeofence(identifier, new TSGetGeofenceCallback() {
            @Override public void onSuccess(TSGeofence geofence) {
                try {
                    result.success(geofenceToMap(geofence));
                } catch (JSONException e) {
                    e.printStackTrace();
                    String failure = e.getMessage();
                    result.error(failure, failure, null);  // (WO-078)
                }
            }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void geofenceExists(String identifier, final MethodChannel.Result result) {
        if (identifier == null) {
            String failure = "Invalid geofence identifier: " + identifier;
            result.error(failure, failure, null);  // (WO-078)
            return;
        }
        BackgroundGeolocation.getInstance(mContext).geofenceExists(identifier, new TSGeofenceExistsCallback() {
            @Override public void onResult(boolean exists) {
                result.success(exists);
            }
        });
    }

    private static Map<String, Object> geofenceToMap(TSGeofence geofence) throws JSONException {
        Map<String, Object> data = new HashMap<>();
        data.put("identifier", geofence.getIdentifier());
        data.put("latitude", geofence.getLatitude());
        data.put("longitude", geofence.getLongitude());
        data.put("radius", geofence.getRadius());
        data.put("notifyOnEntry", geofence.getNotifyOnEntry());
        data.put("notifyOnExit", geofence.getNotifyOnExit());
        data.put("notifyOnDwell", geofence.getNotifyOnDwell());
        data.put("loiteringDelay", geofence.getLoiteringDelay());
        if (geofence.getExtras() != null) {
            data.put("extras", jsonToMap(geofence.getExtras()));
        }
        data.put("vertices", geofence.getVertices());
        return data;
    }

    @SuppressWarnings("unchecked")
    private static TSGeofence buildGeofence(Map<String, Object> config) throws TSGeofence.Exception {
        TSGeofence.Builder builder = new TSGeofence.Builder();

        if (config.containsKey("identifier"))       { builder.setIdentifier((String) config.get("identifier")); }
        if (config.get("latitude") != null)         { builder.setLatitude((Double) config.get("latitude")); }
        if (config.get("longitude") != null)        { builder.setLongitude((Double) config.get("longitude")); }
        if (config.get("radius") != null) {
            Double radius = (Double) config.get("radius");
            builder.setRadius(radius.floatValue());
        }
        if (config.get("vertices") != null) {
            builder.setVertices((List<List<Double>>) config.get("vertices"));
        }
        if (config.containsKey("notifyOnEntry"))    { builder.setNotifyOnEntry((boolean) config.get("notifyOnEntry")); }
        if (config.containsKey("notifyOnExit"))     { builder.setNotifyOnExit((boolean) config.get("notifyOnExit")); }
        if (config.containsKey("notifyOnDwell"))    { builder.setNotifyOnDwell((boolean) config.get("notifyOnDwell")); }
        if (config.containsKey("loiteringDelay"))   { builder.setLoiteringDelay((int) config.get("loiteringDelay")); }
        try {
            if (config.containsKey("extras")) {
                builder.setExtras(mapToJson((HashMap) config.get("extras")));
            }
        } catch (JSONException e) {
            throw new TSGeofence.Exception(e.getMessage());
        }
        return builder.build();
    }

    private void startBackgroundTask(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).startBackgroundTask(new TSBackgroundTaskCallback() {
            @Override public void onStart(int taskId) { result.success(taskId); }
            @Override public void onCancel(int taskId) { } // NO IMPLEMENTATION
        });
    }

    private void stopBackgroundTask(int taskId, @NonNull MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).stopBackgroundTask(taskId);
        result.success(taskId);
    }

    private void log(@NonNull List<String> args, @NonNull MethodChannel.Result result) {
        String level = args.get(0);
        String message = args.get(1);
        TSLog.log(level, message);
        result.success(true);
    }

    private void getLog(Map params, final MethodChannel.Result result) {
        SQLQuery query = SQLQuery.fromMap(params);
        TSLog.getLog(query, new TSGetLogCallback() {
            @Override public void onSuccess(String log) { result.success(log); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void emailLog(List<Object> args, final MethodChannel.Result result) {
        if (mActivity == null) {
            String failure = "Activity is null";
            result.error(failure, failure, null);  // (WO-078)
            return;
        }

        String email = (String) args.get(0);
        Map params = (Map) args.get(1);

        SQLQuery query = SQLQuery.fromMap(params);

        TSLog.emailLog(mActivity, email, query, new TSEmailLogCallback() {
            @Override public void onSuccess() { result.success(true); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void uploadLog(@NonNull List<Object> args, final MethodChannel.Result result) {
        String url = (String) args.get(0);
        Map params = (Map) args.get(1);

        SQLQuery query = SQLQuery.fromMap(params);

        TSLog.uploadLog(mContext, url, query, new TSCallback() {
            @Override public void onSuccess() { result.success(true); }
            @Override public void onFailure(String s) { result.error(s, s, null); }  // (WO-078)
        });
    }

    private void destroyLog(final MethodChannel.Result result) {
        TSLog.destroyLog(new TSCallback() {
            @Override public void onSuccess() { result.success(true); }
            @Override public void onFailure(String error) { result.error(error, error, null); }  // (WO-078)
        });
    }

    private void log(String level, String message, @NonNull MethodChannel.Result result) {
        TSLog.log(level, message);
        result.success(true);
    }

    private void getSensors(@NonNull MethodChannel.Result result) {
        Sensors sensors = Sensors.getInstance(mContext);
        Map<String, Object> params = new HashMap<>();
        params.put("platform", "android");
        params.put("accelerometer", sensors.hasAccelerometer());
        params.put("magnetometer", sensors.hasMagnetometer());
        params.put("gyroscope", sensors.hasGyroscope());
        params.put("significant_motion", sensors.hasSignificantMotion());
        result.success(params);
    }

    private void isPowerSaveMode(@NonNull MethodChannel.Result result) {
        result.success(BackgroundGeolocation.getInstance(mContext).isPowerSaveMode());
    }

    private void isIgnoringBatteryOptimizations(@NonNull MethodChannel.Result result) {
        result.success(BackgroundGeolocation.getInstance(mContext).isIgnoringBatteryOptimizations());
    }

    private void requestSettings(@NonNull List<Object> args, MethodChannel.Result result) {
        String action = (String) args.get(0);

        DeviceSettingsRequest request = BackgroundGeolocation.getInstance(mContext).requestSettings(action);
        if (request != null) {
            result.success(request.toMap());
        } else {
            result.error("0", "Failed to find " + action + " screen for device " + Build.MANUFACTURER + " " + Build.MODEL + "@" + Build.VERSION.RELEASE, null);
        }
    }

    private void showSettings(@NonNull List<Object> args, MethodChannel.Result result) {
        String action = (String) args.get(0);
        boolean didShow = BackgroundGeolocation.getInstance(mContext).showSettings(action);
        if (didShow) {
            result.success(didShow);
        } else {
            result.error("0", "Failed to find " + action + " screen for device " + Build.MANUFACTURER + " " + Build.MODEL + "@" + Build.VERSION.RELEASE, null);
        }
    }

    private void getDeviceInfo(@NonNull MethodChannel.Result result) {
        result.success(DeviceInfo.getInstance(mContext).toMap());
    }

    private void getProviderState(@NonNull MethodChannel.Result result) {
        result.success(BackgroundGeolocation.getInstance(mContext).getProviderState().toMap());
    }

    private void requestPermission(final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).requestPermission(new TSRequestPermissionCallback() {
            @Override public void onSuccess(int status) { result.success(status); }
            @Override public void onFailure(int status) { result.error("DENIED", null, status); }
        });
    }

    private void requestPermission(final String permission, final MethodChannel.Result result) {
        if (permission == null) {
            requestPermission(result);
            return;
        }
        // (WO-007) permission ∈ "location" | "motion" — the adapter's per-permission dispatcher.
        BackgroundGeolocation.getInstance(mContext).requestPermission(permission, new TSRequestPermissionCallback() {
            @Override public void onSuccess(int status) { result.success(status); }
            @Override public void onFailure(int status) { result.error("DENIED", null, status); }
        });
    }

    private void requestTemporaryFullAccuracy(String purpose, final MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).requestTemporaryFullAccuracy(purpose, new TSRequestPermissionCallback() {
            @Override public void onSuccess(int accuracyAuthorization) {
                result.success(accuracyAuthorization);
            }
            @Override public void onFailure(int accuracyAuthorization) {
                result.success(accuracyAuthorization);
            }
        });
    }

    private void getTransistorToken(@NonNull List<String>args, final MethodChannel.Result result) {
        String orgname = args.get(0);
        String username = args.get(1);
        String url = args.get(2);

        TransistorAuthorizationToken.findOrCreate(mContext, orgname, username, url, new TransistorAuthorizationToken.Callback() {
            @Override public void onSuccess(TransistorAuthorizationToken token) {
                result.success(token.toMap());
            }
            @Override public void onFailure(String error) {
                result.error(error, error, null);
            }
        });
    }

    private void destroyTransistorToken(String url, final MethodChannel.Result result) {
        TransistorAuthorizationToken.destroyTokenForUrl(mContext, url, new TSCallback() {
            @Override
            public void onSuccess() {
                result.success(true);
            }

            @Override
            public void onFailure(String error) {
                result.error(error, error, null);
            }
        });
    }

    private void playSound(String name, @NonNull MethodChannel.Result result) {
        BackgroundGeolocation.getInstance(mContext).startTone(name);
        result.success(true);
    }

    ////
    // Utility Methods
    //
    @NonNull
    @SuppressWarnings("unchecked")
    private static JSONObject mapToJson(@NonNull Map<String, Object> map) throws JSONException {
        JSONObject jsonData = new JSONObject();
        for (String key : map.keySet()) {
            Object value = map.get(key);
            if (value instanceof Map<?, ?>) {
                value = mapToJson((Map<String, Object>) value);
            } else if (value instanceof List<?>) {
                value = listToJson((List<Object>) value);
            }
            jsonData.put(key, value);
        }
        return jsonData;
    }

    @NonNull
    @SuppressWarnings("unchecked")
    private static JSONArray listToJson(List<Object> list) throws JSONException {
        JSONArray jsonData = new JSONArray();
        for (Object value : list) {
            if (value instanceof Map<?, ?>) {
                value = mapToJson((Map<String, Object>) value);
            } else if (value instanceof List<?>) {
                value = listToJson((List<Object>) value);
            }
            jsonData.put(value);
        }
        return jsonData;
    }

    private static Map<String, Object> jsonToMap(JSONObject json) throws JSONException {
        Map<String, Object> retMap = new HashMap<>();

        if(json != JSONObject.NULL) {
            retMap = toMap(json);
        }
        return retMap;
    }

    @NonNull
    private static Map<String, Object> toMap(@NonNull JSONObject object) throws JSONException {
        Map<String, Object> map = new HashMap<>();

        Iterator<String> keysItr = object.keys();
        while(keysItr.hasNext()) {
            String key = keysItr.next();
            Object value = object.get(key);

            if(value instanceof JSONArray) {
                value = toList((JSONArray) value);
            }

            else if(value instanceof JSONObject) {
                value = toMap((JSONObject) value);
            }
            map.put(key, value);
        }
        return map;
    }

    @NonNull
    private static List<Object> toList(@NonNull JSONArray array) throws JSONException {
        List<Object> list = new ArrayList<>();
        for(int i = 0; i < array.length(); i++) {
            Object value = array.get(i);
            if(value instanceof JSONArray) {
                value = toList((JSONArray) value);
            }

            else if(value instanceof JSONObject) {
                value = toMap((JSONObject) value);
            }
            list.add(value);
        }
        return list;
    }

    private Map<String, Object> setHeadlessJobService(@NonNull Map<String, Object> config) {
        config.put("headlessJobService", JOB_SERVICE_CLASS);
        return config;
    }

    private boolean applyConfig(Map<String, Object> params, MethodChannel.Result result) {
        JSONObject json = configJson(params, result);
        if (json == null) return false;
        TSConfig.getInstance(mContext).updateWithJSONObject(json);
        return true;
    }

    /**
     * Reset to the defaults and apply {@code params} as ONE commit.  A separate reset() followed by applyConfig() let
     * the SDK's config listeners act on the defaults in between whenever the SDK was configured — reset(config) while
     * tracking, or a new engine on a recreated Activity calling ready() again — opening the background-permission dialog for a WhenInUse app,
     * the motion-permission dialog for disableMotionActivityUpdates, and switching out of significant-changes mode
     * and back.
     */
    private boolean resetConfig(Map<String, Object> params, MethodChannel.Result result) {
        JSONObject json = configJson(params, result);
        if (json == null) return false;
        TSConfig.getInstance(mContext).reset(json);
        return true;
    }

    /** {@code params} (plus headlessJobService) as SDK config JSON, or null after reporting the error to Dart. */
    private JSONObject configJson(Map<String, Object> params, MethodChannel.Result result) {
        try {
            return mapToJson(setHeadlessJobService(params));
        } catch (JSONException e) {
            String failure = e.getMessage();
            result.error(failure, failure, null);  // (WO-078)
            e.printStackTrace();
            return null;
        }
    }

    private void resultWithState(@NonNull MethodChannel.Result result) {
        result.success(TSConfig.getInstance(mContext).toMap(false));
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle bundle) { }

    @Override
    public void onActivityPaused(Activity activity) {
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {

    }
    @Override
    public void onActivityStarted(Activity activity) {
        if (!mIsInitialized) {
            initializeLocationManager(activity);
        }
    }
    @Override
    public void onActivityStopped(@NonNull Activity activity) {

    }

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle bundle) { }

    @Override
    public void onActivityDestroyed(Activity activity) {

    }
}
