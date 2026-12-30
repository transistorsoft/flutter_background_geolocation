# CHANGELOG

## 5.11.1 &mdash; 2026-12-30

* [Fixed][Android] With a `MainActivity` that extends `FlutterFragmentActivity`, the plugin could give the SDK the wrong Activity. Flutter attaches plugins to a `FlutterFragmentActivity` after it has started, and the plugin then took the next Activity to start in the app for the main one. That was usually the SDK's own, which checks the device's location settings after `start()` and closes at once, so a later `requestPermission()` could crash with `NullPointerException: Attempt to invoke virtual method 'android.os.Handler android.app.FragmentHostCallback.getHandler()' on a null object reference`, or return without showing the `backgroundPermissionRationale`. It could also be another library's, such as a sign-in or payment screen: when that closed, the SDK took your app for terminated, so `start()` could fail with `Permission denied` without asking the user, and with `stopOnTerminate: true` tracking could stop. The SDK is now only ever given the Activity the plugin is attached to (#1739)

## 5.11.0 &mdash; 2026-12-10

* [Changed][iOS] With CocoaPods, this version needs one change to your app. CocoaPods trunk has accepted no new versions since 2026-12-02, so its newest TSLocationManager is 4.9.1, and this version requires 4.10.0. Without the change, `pod install` fails with `CocoaPods could not find compatible versions for pod "TSLocationManager"`, and Flutter reports that the pod "requires a higher minimum iOS deployment version than the plugin's reported minimum version", which is not the cause. Flutter 3.44 and later build with Swift Package Manager unless it is turned off (`flutter config --enable-swift-package-manager` turns it back on, or remove `enable-swift-package-manager: false` under `flutter: config:` in `pubspec.yaml`). To stay on CocoaPods, inside `target 'Runner'` in `ios/Podfile`, after `flutter_install_all_ios_pods`, add `pod 'TSLocationManager', :podspec => 'https://raw.githubusercontent.com/transistorsoft/native-background-geolocation/4.10.0/TSLocationManager.podspec'`, then run `pod update TSLocationManager` in `ios`. With a `Podfile.lock`, Flutter reports "CocoaPods's specs repository is too out-of-date" until you do. The line names one version: change it in the URL to take a later 4.10.x (WO-217)
* [Added] `getCurrentPosition()` takes an `allowStale` parameter (default `true`). With `allowStale: false`, it returns a location the device fixed before the call only when that location is no older than `maximumAge` when the call returns, and a new location at any age; with nothing it may return, it rejects with a timeout error (`408`). With the default, when no new location arrives before the `timeout`, the call returns the last known location, whatever its age (react-native-background-geolocation #2683) (WO-224)
* [Fixed] `getCurrentPosition()` no longer returns at once with an old location that iOS or Android delivers as a new one. When location updates start, the OS often delivers its last known location first, sometimes minutes old. The SDK counted it as one of the call's `samples`, so with `samples: 1`, or once its other samples were spent, the call returned that location before a new one could arrive. A location fixed before the call is no longer a sample: unless it already meets `desiredAccuracy` and `maximumAge`, the call waits for new locations, and returns the old one only if none arrives before its `timeout`. On the iOS Simulator, a fixed location sends no new locations, so a call with the default `maximumAge` of `0` now waits out its whole `timeout` (`locationTimeout` when not set, 60 seconds by default) before it returns: pass a `maximumAge`, or play a route such as City Run. The location requests the SDK makes itself, such as the one for a `motionchange`, no longer count it as a sample either. On Android with Approximate location only, where the SDK takes a single sample, a location from before the call still ends it at once, as before, unless `allowStale` is `false` (react-native-background-geolocation #2683) (WO-224)
* [Fixed][iOS] Each new location now reaches `getCurrentPosition()`. The SDK gave the call the most accurate location so far instead, so after a precise old location the fresher ones never reached it, a `watchPosition()` running at the same time received that one location again with every update, and `onLocation` received it as a `sample` each time (WO-224)
* [Fixed][iOS] When iOS reports an error such as `kCLErrorLocationUnknown` during a `getCurrentPosition()` call and no location follows within 5 seconds, the call now ends with the location it would return at its `timeout`, and fails with iOS's error only when it has no location to return. It failed with iOS's error before, even when it had received some of its `samples`. An error from before the call no longer ends it early, and a second error within 5 seconds of the first no longer leaves the call waiting out its whole `timeout` (WO-224)
* [Fixed][iOS] While the device is stationary, failures of the SDK's own location check for movement no longer reach the `onLocation` error callback (WO-224)
* [Fixed][Android] Headless events could stop reaching your headless task. When the app was opened while the plugin was starting its headless engine, the message that engine sent once ready could arrive after the app had destroyed it, and left the plugin waiting on an engine that no longer existed. Later headless events were then held in memory instead of delivered: all at once and late, after the app was next opened and closed, or never, if the app was terminated first. That message is now ignored, and the next headless event starts a new engine. If your headless callback cannot be found, the plugin now logs an error and drops headless events until `registerHeadlessTask()` runs again, instead of holding them for an engine that never starts (WO-226)
* [Changed] Requires `tslocationmanager` 4.8.0 on Android (`4.8.+`, was `4.7.+`) and TSLocationManager 4.10.0 on iOS (`~> 4.10.0`, was `~> 4.9.0`; `.upToNextMinor(from: "4.10.0")` with Swift Package Manager), which carry the `getCurrentPosition()` changes above. The build overrides an `ext.tslocationmanagerVersion` older than 4.8.0, with a warning (WO-224)
* [Docs] Correction to the 5.6.0 entry "`getCurrentPosition()` rejected with a `408` timeout": when no new location arrives before the `timeout`, iOS resolves with the newest cached location whatever its age, not only one that satisfies `maximumAge`, so that entry's last sentence does not hold. Android has done the same since `tslocationmanager` 4.5.1. Check the returned location's `timestamp`, or pass `allowStale: false` (WO-224)
* [Docs] `activity.stopDetectionDelay` (iOS) is in milliseconds, which its documentation didn't say. Before version 5 it was in minutes. The migration guide now lists the change. Multiply an older value by 60000: `2` (minutes) becomes `120000` (react-native-background-geolocation #2691) (WO-210)

## 5.10.1 &mdash; 2026-11-25

* [Changed][Android] The Android setup no longer asks for `shrinkResources false`. Flutter release builds shrink resources by default, and the plugin now supports it; an app that set `shrinkResources false` for an older version can remove it. Resources you name only in your config (`app.notification.smallIcon`, `largeIcon`, `layout`) need a keep file in your app, and a release build that shrinks resources may leave out the SDK's debug sounds. See help/INSTALL-ANDROID.md (WO-200)
* [Changed][Android] The plugin's ProGuard rules no longer keep the SDK's `R` classes. Keeping them kept every SDK resource, so a release build that shrinks resources could not leave out the debug sounds (WO-200)
* [Fixed][Android] A release build could lose the configuration passed to `ready()` on the app's first launch after
  install, and run that session on the defaults: no `http.url`, so nothing uploaded, `stopOnTerminate: true`, and
  headless tasks and logging off. The plugin's own start-up set-up ran on a background thread at the same moment and
  could save the configuration from before `ready()` over it. The set-up now runs in the SDK's queue, ahead of the
  app's first calls. Requires tslocationmanager 4.7.9 or later: an older `ext.tslocationmanagerVersion` in your
  app's root `build.gradle` is raised to 4.7.9, with a warning in the build (WO-208)

## 5.10.0 &mdash; 2026-11-18

* [Changed][iOS] Requires TSLocationManager 4.9.0. TSLocationManager 4.9.0 requires TSBackgroundFetch 4.2.1 or any later 4.x, and iOS 15: your app's iOS deployment target must be 15.0 or later. CocoaPods: `~> 4.9.0` (was `~> 4.8.0`). Swift Package Manager: `.upToNextMinor(from: "4.9.0")` (was 4.8.0), transistor-background-fetch `from: "4.2.1"` (was 4.0.5), and the package's iOS minimum is 15 (was 13), which Xcode 26 needs to build against TSLocationManager 4.9.0. The plugin can now be used together with background_fetch 2.0.0 and later, which requires TSBackgroundFetch 4.2. After upgrading with CocoaPods, run `pod update TSLocationManager TSBackgroundFetch` in `ios/` (`pod install` alone keeps the versions in `Podfile.lock`). Use one package manager for both plugins (WO-194)
* [Changed][iOS] The podspec's iOS minimum is 15.0 (was 11.0). Xcode 27 refuses any deployment target below
  15.0 as an error. TSLocationManager 4.9.0, above, requires iOS 15.0 too: an app whose Runner target is lower
  raises it to 15.0 (Runner → General → Minimum Deployments), and `platform :ios` in `ios/Podfile` if it sets one.

## 5.9.2 &mdash; 2026-10-29

* [Fixed][Android] An ANR at launch ("Input dispatching timed out") on a device where the SDK takes a long time to
  load its stored configuration. The plugin builds the SDK on a background thread when the app starts, and the app's
  first calls (`ready()`, and the `on*` event subscriptions) arrived on the main thread meanwhile and waited there for
  the configuration to load, for as long as that took. They now wait without blocking the main thread, and still run
  in the order they were made. Requires tslocationmanager 4.7.8 or later: an older
  `ext.tslocationmanagerVersion` in your app's root `build.gradle` is raised to 4.7.8, with a warning in the build.

## 5.9.1 &mdash; 2026-10-26

* [Changed] `removeGeofences([])` now removes no geofence. An empty list used to remove every
  geofence, as `removeGeofences()` with no argument does, so a call whose list turned out empty, for
  example one filtered down to nothing, deleted them all. `removeGeofences()` with no argument, or
  with `null`, still removes every geofence. If your code passes `[]` to remove them all, call
  `removeGeofences()` instead. The same holds for a command your server returns:
  `["removeGeofences"]` removes every geofence and `["removeGeofences", []]` removes none. (WO-055)
* [Changed][Android] `removeGeofence(identifier)` and `removeGeofences(identifiers)` now fail with a
  `PlatformException` reading `deleted X of Y geofences` when an identifier is not found, after
  removing the ones that were found, as on iOS. Android used to return `true`. Code that removes an
  identifier that may not exist must catch the exception. (WO-054)
* [Changed][Android] The plugin takes `tslocationmanager` `4.7.+` by default again, where 5.9.0
  pinned `4.7.0` exactly. An app that sets no `ext.tslocationmanagerVersion` of its own now picks up
  each native patch release at its next build, as it already does on iOS (`TSLocationManager`
  `~> 4.8.0`). An app that sets its own version keeps it.
* [Changed][Android] The odometer now integrates filtered positions (`tslocationmanager` 4.7.1), as
  on iOS since `TSLocationManager` 4.8.1. A refused fix, a gap or a process restart no longer loses
  the road travelled: across a signal loss (a tunnel, a garage) the distance is caught up as a
  straight line; a parked device no longer adds GPS wander while the OS reports it stationary; and
  when the device reports no speed, back-and-forth movement within a few tens of meters is not
  counted. `LocationFilter.kalmanProfile` now selects how strongly the odometer smooths the path at
  walking pace, and `odometerUseKalmanFilter: false` integrates the fixes themselves. At a stop, the
  distance still held is added when the device next moves, not at the stationary `onMotionChange`,
  so per-trip differences between motionchange records shift; a trip ended by `stop()` or
  `setOdometer` loses the distance still held (0 to 24 m on our recordings). **Odometer values move
  on upgrade:** on our recordings −0.6 to +1.7 % per trip at `distanceFilter: 0`, and up to +11.5 %
  on a trip through a tunnel at the default `distanceFilter`. The `odometer_error` your server
  receives becomes an uncertainty index with no confidence level, 5 to 15 times smaller than before
  once the app next calls `setOdometer` (an upgraded install continues from its stored value until
  then). If you bill on odometer values, compare a release build against your current one before
  shipping. (WO-166)
* [Fixed][Android] The range also brings what `tslocationmanager` 4.7.1 to 4.7.6 fixed: a polygon
  geofence no longer loses its ENTER for the rest of a visit when the device enters the polygon's
  circle outside the polygon and walks in later (WO-174); `Logger.uploadLog` now sends the
  `authorization` token as well as `http.headers`, so an app that authenticates through
  `authorization` no longer has its log upload refused (a pre-signed storage URL that refuses an
  `Authorization` header now fails when `authorization` sets a token); a 307 or 308 redirect
  answering location sync is now followed when its `Location` is a full URL or a relative path, to
  the same host only, never from https to http, and at most 20 times in a row, where every sync
  failed with status 0 and kept its locations; `Logger.emailLog` now grants the mail app read access
  to the attached log; the SDK's foreground services no longer keep every start they are given,
  which grew the app's heap by about 1 KB per location while the device moved (#1720); and while it
  waits for `ready()` the SDK now holds at most 100 of each event, where an app reopened during
  tracking that did not call `ready()` again held every location until it ran out of memory (#1720).
* [Fixed][iOS] An app whose `AppDelegate` doesn't inherit `FlutterAppDelegate` and has no `window`
  property, for example one using the UIScene lifecycle, crashed with `-[AppDelegate window]:
  unrecognized selector sent to instance` when the plugin was created. Apps on Flutter's own
  `FlutterAppDelegate` were not affected.

## 5.9.0 &mdash; 2026-10-09

* [Added] The configuration the SDK stores on the device is now encrypted. `http.headers`,
  `http.params`, `persistence.extras`, the `authorization` tokens and the rest of your config were
  stored as plain text in the app's private storage (`SharedPreferences` on Android, `NSUserDefaults`
  on iOS). They are now stored encrypted with AES-256-GCM, under a key held in the Android Keystore or
  the iOS Keychain. The key stays on the device and is not included in a backup. Only the SDK's runtime
  state (`enabled`, `isMoving`, `trackingMode` and the like) stays in plain text. There is no new
  option and nothing to change in your app: a config stored by an earlier version is read as before and
  stored encrypted the first time the app runs on this version. If the Keystore or Keychain cannot be
  used at that moment, the stored config is left as it is and converted at a later launch. Not covered:
  the SDK's SQLite database of recorded locations is not encrypted, and values you put in
  `persistence.extras` are copied into every location recorded there. (WO-134)
* [Changed] A stored config that cannot be decrypted is left untouched, and the SDK waits for your app.
  That is the case after a backup is restored onto another device, because the key is not in the
  backup; on Android, after the app is reinstalled and its data restored, because uninstalling deletes
  the key; and after a Keystore or Keychain error. The SDK then starts stopped, on its default config,
  and treats the launch as a first launch, so `ready()` applies the config you give it whatever `reset`
  says, and tracking resumes if it was on when the config was stored. After a restore onto a new phone,
  tracking therefore resumes the first time the app is opened and calls `ready()`; anything the app had
  set afterwards with `setConfig()` has to be set again. Until `ready()` is called, nothing is recorded
  and nothing stored is overwritten. (WO-134)
* [Changed] An earlier version of the plugin cannot read the encrypted config. If an app is rolled back
  to one, the SDK runs on its default config, and background tracking stops, until the app is next
  opened and calls `ready()`; on Android tracking is also switched off, so the app must call `start()`
  again. An app that calls `ready()` with `reset: false` must call it once with `reset: true`, or its
  config is not applied. (WO-134)
* [Changed][iOS] An app that deletes its own generic-password Keychain items, for example a logout
  routine that clears the Keychain, deletes the SDK's key with them (its service is
  `com.transistorsoft.tslocationmanager.config`). The SDK stores the key again the next time the config
  changes. If the app is terminated before that, its next launch finds a config it cannot decrypt,
  which is handled as described above. (WO-134)
* [Fixed][iOS] The values of `http.headers` are now masked in the SDK's log, as they already were on
  Android. With `logger.logLevel` at debug or above (the default is off) the SDK logs its config at
  launch; the `authorization` tokens were masked there and the header values were not, so an
  `Authorization` header or an API key ended up in a log that may be emailed or attached to a support
  request. The header names are still shown, with the first five characters of a longer value. The
  debug line logged after a token refresh no longer includes the server's response, which carried the
  new access and refresh tokens. (WO-134)
* [Fixed][Android] Setting `app.notification` or `geolocation.filter` to the values they already have
  is no longer treated as a change. A `setConfig()` that supplied either of them with unchanged
  content, or a `ready()` with an unchanged config, wrote the whole config to storage again every time,
  so an app that refreshes its notification text on every location wrote the config on every location,
  whether or not the text differed. A group now counts as changed only when one of its settings does.
* [iOS] Minimum `TSLocationManager` is now 4.8.0 (pinned `~> 4.8.0`, CocoaPods and Swift Package
  Manager). Besides the encrypted config, it brings what 4.7.3 added: `destroyLocations` as a command
  of the response RPC, so a server can make a device delete its queued locations, for example with
  `[["stop"], ["destroyLocations"]]` (send it only to app versions that have it: an earlier iOS version
  runs no further RPC command until the app restarts); the RPC commands in a `401` response are now
  run, where iOS read them only after a successful token refresh and a second `401`; a command the SDK
  does not know, `setOdometer`, `resetOdometer` or a command given an argument of the wrong type no
  longer stops every RPC command after it, and a malformed command can no longer crash the app; and
  `destroyLog`, documented as an RPC command, now deletes the log.
* [Android] Minimum `tslocationmanager` is now 4.7.0. The plugin pins that version, and raises an older
  `ext.tslocationmanagerVersion` to it with a build warning. Besides the encrypted config, it brings
  what 4.6.3 and 4.6.4 added: `destroyLocations` as a command of the response RPC; `startSchedule`,
  `stopSchedule`, `setOdometer` and `resetOdometer` sent as RPC commands no longer stop every command
  after them; `http.timeout` now sets all four of the HTTP client's limits and applies as soon as it
  changes, where a request with `http.timeout` above 10000 still failed with `status: 0` after 10 s
  without data; and the motion-activity subscription is re-registered about once an hour while the
  device is stationary, so one that Play Services has stopped delivering is restored without waiting
  for the next trip.

## 5.8.1 &mdash; 2026-10-06

* [Fixed][Android] The build no longer fails on Android Gradle Plugin 9 with `Could not get unknown
  property 'applicationVariants'`. `android/background_geolocation.gradle`, which the app applies from
  its `android/app/build.gradle`, used an API that Android Gradle Plugin 9 removed. The script is now
  empty: it was meant to strip the SDK's debug sound files from release builds, which it no longer did.
* [Fixed] `addGeofences()` no longer blocks the main thread while it builds the geofences. The plugin
  built every geofence, computing each polygon's enclosing circle, in its method-call handler, which
  runs on the main thread on both Android and iOS, so adding thousands of polygons in one call held the
  app's UI until they were built. They are now built on a background thread, and the call replies on
  the main thread as before. The arguments themselves are still decoded on the main thread, so very
  large adds still benefit from batching. (WO-107)
* [iOS] Minimum `TSLocationManager` is now 4.7.2 (pinned `~> 4.7.2`, CocoaPods and Swift Package
  Manager). Among its fixes: `stop()` now releases the location monitoring that an earlier run of the
  app left registered with iOS, which kept waking a stopped app; `preventSuspend` no longer stops a few
  minutes into the background; and `persistence.maxRecordsToPersist`, `maxDaysToPersist` or
  `persistMode` set to a string that is not a whole number takes the setting's default, where iOS read
  it as `0`.
* [Android] Minimum `tslocationmanager` is now 4.6.2. The plugin pins that version in place of `4.6.+`,
  and raises an older `ext.tslocationmanagerVersion` to it with a build warning. Among its fixes: a
  location the SDK has already processed is no longer handed to it again after Android kills the app's
  process; the SDK's foreground services no longer do work on the main thread for every location, which
  Android could report as the app not responding (#1718); `stop()` no longer blocks the main thread for
  longer the more geofences are stored; and a stationary-geofence EXIT is accepted whenever its
  location is provably outside the region, however poor that location's accuracy.

## 5.8.0 &mdash; 2026-09-27

* [Fixed] `TransistorAuthorizationToken.findOrCreate()` no longer waits forever when the demo server
  refuses the registration with HTTP 403. The returned `Future` now completes with an `Error` whose
  `code` is `403`, as Capacitor and Cordova reject. It never completed on iOS, where every 403 took
  that path, nor on Android when the server's response carried an `error` message; the error was
  reported as uncaught instead. Any other failure still returns a token whose `accessToken` is
  `DUMMY_TOKEN`, and so, now, does a call made where the plugin is not registered, which also waited
  forever. (WO-064)
* [Fixed][Android] `reset()` without a config now switches the SDK's logging to the defaults. It
  took a different path from `reset(config)`, one that skipped the change events the logger listens
  to: `State.logger.logLevel` reported the default, Off, while the SDK kept logging at the level set
  before, until the level next changed or the app restarted. The HTTP service kept its previous
  `autoSyncThreshold` the same way. `reset()` now takes the same path as `reset(config)`, as on
  React Native, Capacitor and Cordova. (WO-061)
* [Fixed] A rejected call's `PlatformException.message` now carries the same string as its `code`,
  on Android and iOS. Until now it was null for most failures, so `e.message` read null where every
  other Background Geolocation SDK carries the reason. For most calls that string is a
  human-readable reason; for some it is the SDK's own code (`"404"`) or a server's response body.
  `code` is unchanged, so existing checks on it keep working. Location errors (`LocationError`)
  and `requestPermission()`'s status are unchanged. The printed form changes from
  `PlatformException(<text>, null, null, null)` to `PlatformException(<text>, <text>, null, null)`,
  so a crash reporter that groups errors by that text may open new issues for existing ones.
  (WO-078)
* [Docs] `TransistorAuthorizationToken` and `Config.transistorAuthorizationToken` name the demo
  server's default url with https, `https://tracker.transistorsoft.com`, the default `findOrCreate`
  has used since 4.10.2. The docs said `http://`, which Android 9+ and iOS refuse unless the app allows
  cleartext traffic or arbitrary loads. The `destroy()` example now passes the url, which the method
  requires. (WO-063)
* [Docs] `getCurrentPosition()`'s `timeout` defaults to `GeoConfig.locationTimeout`, `60` seconds
  unless you change it, not `30` as documented. The migration guide's mapping table now lists the
  flat `locationTimeout`, which moves to `geolocation`. (WO-072)
* [Docs] `Location.age` is in seconds, with millisecond precision (e.g. `1.234`), not milliseconds
  as documented. Every SDK has reported seconds since version 5; before that it was an integer
  number of milliseconds. The migration guide now says so under Breaking Changes. (WO-065)
* [Added] `removeGeofences(identifiers)` removes only the named geofences, as on every other
  Background Geolocation SDK: `BackgroundGeolocation.removeGeofences(['HOME', 'WORK'])`. The list is
  optional; `removeGeofences()` still removes all of them. (WO-053)
* [Fixed] `Location.geofence` is a new `GeofenceTrigger` (`identifier`, `action`, `timestamp`,
  `extras`), the summary the SDK attaches to a location recorded by a geofence transition. It was
  typed as a `GeofenceEvent`, which that summary is not. Building a `Location` from a
  `getLocations()` geofence record threw
  *"type 'Null' is not a subtype of type 'Map<dynamic, dynamic>'"*, and `onGeofence` removed
  `geofence` from `event.location` to avoid the same error.
  Now `event.location.geofence` is populated. `location.geofence?.identifier`, `.action`,
  `.timestamp` and `.extras` read as before. Code that named the type `GeofenceEvent`, or read
  `.location` or `.geofence` through it, must change; those reads never returned a value. (WO-049)
* [Changed] `State.reset` and `State.transistorAuthorizationToken` are deprecated. Both are `Config`
  inputs that the SDK never reports back, so on a `State` they are `null` unless your own code set
  them. They still work, so a `State` passed to `setConfig()` behaves as before. (WO-049)
* [Fixed] `Config(transistorAuthorizationToken: token)` sent no upload URL when the same `Config`
  also carried `http: HttpConfig(...)`. The token's URL was set on your `HttpConfig` after it had been
  serialized, so it only arrived on a second `toMap()`: the app received the token's `authorization`
  but not its `http.url`. The token now sets `http.url` in the configuration sent to the SDK, merged
  into your `http` group, and wins over any `http.url` or `url` you passed, as on React Native. Your
  `HttpConfig`, `url` and `authorization` are no longer modified. (WO-048)
* [Fixed][iOS] `ready()` on a later launch no longer switches a persisted scheduler off. The
  configuration was reset to the defaults and yours re-applied in two steps, and every configuration
  listener saw the defaults in between: the empty default `schedule` stopped the scheduler and saved it
  as off, so a scheduler started with `startSchedule()` never resumed on the next launch. `ready()` and
  `reset(config)` now apply your configuration as one change, so settings whose value has not changed
  are no longer switched to the default and back. Requires TSLocationManager 4.7.1. (WO-039)
* [Fixed][iOS] `await BackgroundGeolocation.registerHeadlessTask(task)` never completed on iOS, so an
  app awaiting it in `main()` before `runApp()` hung at startup. iOS has no headless mode and the
  native side never answered the call; it now answers, and the `Future` resolves `true` as on Android.
  The native answer to `registerPlugin`, which `BackgroundGeolocationFirebase.configure()` sends, was
  missing in the same way and is now sent too.
* [Docs] `Coords.floor` documents when it is `null`: whenever the platform reports no floor, which is
  almost always, and always on Android. The type `int?` is unchanged. (WO-067)
* [Breaking] `removeListeners()` is `Future<void>`, as the documented contract has always said and
  as every other Background Geolocation SDK resolves it. It was `Future<bool>`, resolving a constant
  `true` that carried no information. Only code that assigned the value — `bool ok = await
  BackgroundGeolocation.removeListeners();` — is affected, and Dart's analyzer names every such
  site. Ignoring the result, which is how the plugin's own examples call it, needs no change.
  (WO-037)
* [Fixed] `Sensors.magentometer` was misspelled — it is now `Sensors.magnetometer`. The old name
  remains as a deprecated getter so existing code keeps compiling; it will be removed in a future
  major. The value was always correct: only the Dart field name was wrong. (WO-035)
* [Breaking] `changePace()` now resolves the `State` the API's other state-changing methods
  resolve, and which the documented contract has always described: `Future<State>` instead of
  `Future<bool>`. The old value was the boolean you had just passed in, so it told you nothing you
  did not already know.

      // before
      BackgroundGeolocation.changePace(true).then((bool isMoving) { ... });
      // now
      BackgroundGeolocation.changePace(true).then((bg.State state) { ... state.isMoving ... });

  Only code that READS the resolved value is affected, and Dart's analyzer names every such site —
  except an untyped closure (`.then((v) => print(v))`), which keeps compiling while `v` becomes a
  `State`. Ignoring the result, which is how the plugin's own examples mostly call it, needs no
  change. (WO-033)
* [Fixed][Android] Intermittent black screen on launch — the app ran normally (Dart, routing, network) but never drew a frame — and, more rarely, a launch crash `RuntimeException: Window couldn't find content container view`. The plugin handed the `Activity` to the native SDK from a background thread while `FlutterActivity.onCreate` was still running, racing Android's own window setup in `setContentView()`. The hand-off now happens on the main thread. (#1715)
* [Fixed][Android] Recreating the app's `Activity` for a configuration change was treated as app termination — for example toggling *Bold text* in Android's accessibility settings, which the default Flutter `android:configChanges` does not cover. The SDK entered headless mode while the app stayed on screen (location and other events went to the headless task instead of your listeners, until the app next came back to the foreground), and with `stopOnTerminate: true` tracking stopped. Apps whose `FlutterEngine` outlives its `Activity` (add-to-app, cached engines) also never passed the recreated `Activity` to the native SDK.
* [Fixed][Android] Calling `reset(config)` while tracking could open the "Allow all the time" background-location dialog for a `WhenInUse` app, the motion-permission dialog for an app with `disableMotionActivityUpdates: true`, or switch `useSignificantChangesOnly` off and back on (with a spurious `enabledchange`) — even when the configuration had not changed. The configuration was reset to the defaults and yours re-applied in two steps, and the SDK acted on the defaults in between. `reset(config)` and `ready()` now apply your configuration as one change, so settings whose value has not changed are no longer switched to the default and back. This also keeps the recreation fix above from exposing `ready()` to the same problem when a default `FlutterActivity` is recreated and its new `FlutterEngine` runs `ready()` again. A configuration that cannot be serialized (such as a `NaN` number) is now rejected without first resetting the existing configuration.
* [Fixed][Android] `ready()` on a later launch no longer switches a running scheduler off. Resetting the configuration briefly applied the empty default `schedule`, which stopped the scheduler and could start tracking outside the schedule window until your app called `startSchedule()` again. The scheduler now stays on.

### Native SDK versions

* [iOS] Pin `TSLocationManager ~> 4.7.1` (CocoaPods and Swift Package Manager) — `-[TSConfig resetWithDictionary:]` (WO-039) and the scheduler fixes (WO-038, WO-041, WO-043, WO-044)
* [Android] Pin `tslocationmanager 4.6.+` (`TSConfig.reset(JSONObject)`)

## 5.7.0 &mdash; 2026-09-04

* [Added] `requestPermission([Permission? permission])` accepts an optional `Permission.location` / `Permission.motion` — request location and motion separately, each independently awaitable, instead of the all-at-once dialog storm. Requires the WO-007 native SDK releases (against older native SDKs the per-permission forms fail as an ordinary denial). (WO-007)
* [Added] `ProviderChangeEvent.AUTHORIZATION_STATUS_DENIED_ALWAYS` (5) — the motion permission was permanently denied; only the device's Settings app can restore it (Android: after two user denials; iOS: a single motion denial is already permanent). Reported by `requestPermission(Permission.motion)` only — it never appears in `providerchange` events. (WO-007/WO-014)
* [Changed][iOS] The no-argument `requestPermission()` now also requests the motion permission after the location flow resolves (matching Android, where it always did) — the motion prompt moves from `start()` to `requestPermission()` for apps that pre-request. Apps that call `requestPermission()` but never `start()` will see a Motion & Fitness prompt they previously did not; ensure `NSMotionUsageDescription` is present in `Info.plist` (it has always been required for `start()`). Set `disableMotionActivityUpdates: true` to opt out of motion entirely. (WO-007)
* [Changed] ⚠️ Breaking: a denied `requestPermission()` now errors the `Future` with the bare authorization status `int` (previously a `PlatformException` with the status buried in `details`), matching the documented cross-platform contract. Typed `on PlatformException` handlers around `requestPermission()` will no longer match a denial — use an untyped `catch (status)` (as all documented examples always have) or `on int`. (WO-007)
* [Note] The new `Permission` enum shares its name with the popular `permission_handler` package. Apps importing both **unprefixed** will hit `ambiguous_import` — import this package with a prefix (the documented convention: `import '.../flutter_background_geolocation.dart' as bg;`) or use `show`/`hide`.
* [Fixed] Upgrading the plugin from 4.x to 5.x silently discarded the persisted v4-era
  configuration, so a device updated over-the-air came back unconfigured and stopped tracking. The
  v4 config is now imported on the first launch after the upgrade — `enabled`, `trackingMode`,
  `schedulerEnabled`, the odometer and the full config (`url`, `headers`, `params`, `schedule`,
  `authorization`, …) are all carried over. The import is a strict no-op when v5 state already
  exists, and the original v4 archive is preserved for rollback. On iOS, a license-locked App Store
  build backs the archive up but does not import it. (WO-001)

### iOS

* [Fixed][iOS] Location tracks were snapped to roads regardless of the configured `activityType`.
  The SDK hardcoded `AutomotiveNavigation` when the tracking manager initialized and applied the
  configured value only when it later *changed*, so every steady-state launch tracked as automotive
  navigation. Apps that never configure `activityType` now get the documented default (`Other`, no
  road-snapping), and the configured value is re-asserted each time tracking engages. (WO-009)
* [Fixed][iOS] Changing `useSignificantChangesOnly`, or switching from location tracking to
  geofences-only, delivered a phantom geofence ENTER for a geofence the device had never left, plus
  a spurious `enabledchange` pair. Both were implemented as a full internal stop/start, and that
  teardown stopped geofence monitoring — which resets each geofence's entry state, so the restart
  re-fired `geofenceInitialTriggerEntry`. Each now re-engages only the location-update mechanism. A
  real `stop()` still resets entry state, as before. (WO-012)
* [Fixed][iOS] The odometer could jump by the distance to a long-abandoned location — e.g. +7.9 km
  on a device that had not moved — after any `stop()`/`start()` or tracking-mode round trip, and
  could book an entire untracked journey (stop at home, drive, start at work) as travelled distance.
  Resetting the odometer clears its reference point, but the next `motionchange` then substituted a
  stale reference from elsewhere in the SDK. A reset now means what it says: the first fix after it
  establishes a new reference and accumulates nothing. (WO-012)
* [Fixed][iOS] A successful `motionchange` now advances the SDK's last-known location. It was
  written only by the location-update stream, so a parked device — updates off, no
  significant-change deliveries — could hold a last-known position hours old and arbitrarily distant
  for the life of the process, which fed the stationary-region placement used at app terminate.
  (WO-012)
* [Fixed][iOS] The `motionchange` event now reports the odometer including the leg it just recorded.
  It was emitted before that leg was added, so breaking out of a stationary region — the largest
  single step the odometer takes — delivered a `motionchange` carrying the previous total, leaving
  your app's last-known odometer a full leg behind. (WO-012)

### Android

* [Fixed][Android] Toggling `useSignificantChangesOnly` at runtime delivered a phantom geofence
  ENTER for a geofence the device was parked inside, plus a spurious `enabledchange` pair. Both
  directions of the transition routed through a full stop, whose teardown resets each geofence's
  entry state — so the re-registration that followed re-fired the initial-trigger ENTER. Each
  direction now sheds only what the mechanism change actually requires. A real `stop()` still resets
  entry state, as before. (WO-012)
* [Fixed][Android] A permission request that the OS cancelled — which happens whenever another
  permission request is already in flight — was reported to your app as **granted**. All permission
  requests are now serialized through an app-global queue, and a cancelled request is re-dispatched
  instead of resolving. (WO-007)
* [Fixed][Android] Two overlapping permission requests resolved against each other: the second
  caller's permission list was silently discarded and its callback answered with the first request's
  result. Each caller now resolves against its own request. (WO-007)
* [Fixed][Android] A duplicate permission request queued behind an identical one re-showed the
  dialog the user had just dismissed. Because Android permanently denies a permission after two
  denials, a single user "deny" could consume both strikes and leave the permission permanently
  denied. Duplicate requests now coalesce onto one OS result. (WO-007)
* [Fixed][Android] Rotating the device while a permission dialog was open — or finishing the hosting
  Activity — lost the result and wedged every later permission request for the life of the process.
  The permission host now survives configuration changes, and a watchdog releases the queue if a
  result never arrives. (WO-007)
* [Fixed][Android] Cancelling the `backgroundPermissionRationale` dialog revealed a second,
  identical dialog behind it whenever more than one SDK flow requested background permission at once
  (for example an app calling `start()` and `requestPermission()` together). Concurrent flows now
  coalesce onto a single rationale dialog. (WO-008)
* [Fixed][Android] A `backgroundPermissionRationale` dismissed without a button press — the app
  backgrounded, an incoming call — orphaned the flow waiting on it, so `requestPermission()` never
  settled. The flow now always completes. Unlike pressing Cancel, an accidental dismissal does not
  suppress the rationale for later attempts. (WO-008)

### Native SDK versions

* [iOS] Pin `TSLocationManager ~> 4.6.0` (CocoaPods)
* [iOS] Pin `native-background-geolocation from: 4.6.0` (Swift Package Manager)
* [Android] Pin `tslocationmanager 4.5.+`

## 5.6.0 &mdash; 2026-08-30

### iOS

* [Fixed][iOS] A **polygon** geofence stopped producing ENTER/EXIT events after the app was
  terminated and relaunched while the device stayed inside the geofence's containing circle.
  iOS keeps monitored regions registered across app termination, so on relaunch the SDK skipped
  re-registering them — and with that, skipped the check that starts the polygon hit-tester. A
  device that left the polygon and came back while the app was not running would never receive
  the ENTER, and no further events for that geofence until it physically left the containing
  circle and returned. The hit-tester is now re-engaged from any location the SDK receives,
  independently of region re-registration.
* [Fixed][iOS] An engaged polygon geofence held continuous full-accuracy GPS for as long as the
  device remained inside it — indefinitely on a device sitting still — because iOS never invokes
  its own `didPauseLocationUpdates` for this kind of background session. The SDK now detects
  stationarity itself and releases location updates while the device is parked, resuming
  automatically once it moves. Geofence monitoring is unaffected: the polygon stays monitored
  and its containing-region EXIT still fires.
* [Fixed][iOS] The `polygon-geofencing` entitlement could be dropped when a license validated
  through the semver grace path, silently downgrading polygons to their enclosing circle on
  App Store builds that hold the add-on.
* [Fixed][iOS] `watchPosition()` stopped delivering after 60 seconds instead of streaming until
  `stopWatchPosition()`. The underlying request carried a default timeout that terminated the
  stream; a watch now runs until you stop it.
* [Fixed][iOS] A crash in `watchPosition()` when a stream was torn down while it was emitting a
  location (eg calling `stopWatchPosition()` from inside the watch callback).
* [Fixed][iOS] `getCurrentPosition()` rejected with a `408` timeout even when the SDK held a
  perfectly usable recent fix, and worse, cleared that cached fix on the way out — so the next
  call started from nothing. On timeout the request now resolves with the freshest cached fix
  that satisfies the caller's `maximumAge`, and the cache is left intact. A fix that fails your
  stated accuracy or staleness thresholds is still never returned as if it had passed.
* [Fixed][iOS] Tracking could wedge in the *stationary* state with no stationary region armed,
  after the `motionchange` location-request failed (typically a location-services outage or a
  denied authorization). In that state the device would never detect movement again until the
  app was restarted. The failed request is now cleared so the retry can proceed, and several
  passive recovery paths that were gated behind it can heal the state.

### Android

* [Fixed][Android] Geofences, tracking and the stationary region were not re-armed after a device
  reboot with `startOnBoot: true`, leaving the SDK silently inert until the app was next opened.
* [Fixed][Android] `NullPointerException` on Android 7 devices when reading location `extras`
  (an AOSP `Bundle` race, fixed by the OS in API 26). Extras are now materialized at ingestion.
* [Fixed][Android] `ForegroundServiceDidNotStartInTime` crashes, seen most often on Motorola
  devices: a service stop racing an in-flight launch, and a stale foreground-service latch that
  caused restricted apps to be killed on their next launch. The service now promotes on every
  launch and its stop path is launch-aware.
* [Fixed][Android] Three classes of recoverable exception crashed the host app instead of
  degrading: database write failures, geofence delivery errors, and last-chance cleanup that
  could swallow the real crash report before it was filed.
* [Fixed][Android] Several geofence defects: a failed deregistration during a geofence re-add
  left the fence unmonitored; `entry_state`, `hits` and `state_updated_at` were dropped when
  geofences were loaded by proximity; and the coalescing queue could stall, leaving buffered
  re-evaluations unprocessed.
* [Fixed][Android] Missed geofence EXIT events. Every internally-flowing location is now audited
  against the stationary anchor, stationary exits are verified rather than assumed, and a
  watchdog re-registers fences when the motion API goes silent — a failure mode on devices whose
  vendors throttle activity recognition.
* [Fixed][Android] `desiredAccuracy` could oscillate between the CoreLocation and Android value
  domains: `useCLLocationAccuracy` was not preserved across `reset()`, so a CoreLocation-style
  value (`-1`, `-2`, …) could reach `LocationRequest.setPriority()` untranslated and crash on
  `play-services-location` v21+.

### Native SDK versions

* [iOS] Pin `TSLocationManager ~> 4.5.0`
* [Android] Pin `tslocationmanager 4.5.+`

## 5.5.0 &mdash; 2026-07-24

* [Fixed] `insertLocation()` now works — the supplied record is inserted as-given (import-as-is) and the returned Future resolves with the inserted record's `uuid`. It was previously unimplemented on iOS (the call never resolved) and on Android stored a record with an empty `uuid` (so `destroyLocation()` couldn't remove it) and an unvalidated timestamp. Timestamps are now normalized (ISO-8601 or epoch), and a `uuid` is generated when you don't provide one.
* [Fixed][iOS] A location arriving with a future timestamp (device clock skew) could poison the internal last-location comparator, causing every subsequent location to be rejected until the app was restarted (stalled odometer, no location updates). Future-stamped fixes are now tolerated and the comparator self-heals. Android is unaffected.

## 5.4.0 &mdash; 2026-07-06

* [Fixed][Android] Headless events permanently dropped after the app is relaunched and terminated a **second** time (`FlutterJNI was detached from native C++` — regression introduced in 5.1.2). `HeadlessTask.destroyBackgroundIsolate()` destroyed the background `FlutterEngine` but left the headless registration state pointing at the dead engine, blocking a replacement isolate from ever booting. The registration state is now reset along with the engine, so the next headless event boots a fresh background isolate; events arriving during the teardown window remain queued and flush once it's ready.

### 🛡️ Reduced Foreground-Service Usage (Android)

Geofencing and activity recognition (motion detection) no longer require a foreground service. These modes now run without a persistent notification — ahead of Google Play's **August 2026** policy that removes geofencing as an approved foreground-service `location` use-case.

- **Run without foreground-service permissions.** You can remove `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION` from your manifest. When absent, continuous location degrades gracefully to the OS significant-changes path (best-effort) instead of failing to start.
- **Quieter by default.** Geofence-only and motion-only apps no longer show an ongoing notification.
- **Opt back in via config** for apps that still need classic foreground-service delivery.

Continuous high-frequency tracking (`trackingMode: LOCATION`) still uses a foreground service where permitted.

* [Added] New `getLocations([LocationQuery query])` method — page through the location database, eg `getLocations(LocationQuery(limit: 500, page: 0, order: LocationQuery.ORDER_DESC))`. The `.locations` getter is retained as an alias for the unbounded read. Fixes out-of-memory crashes when reading a database holding thousands of records.
* [iOS] Pin `TSLocationManager ~> 4.3.0`
* [Android] Pin `tslocationmanager 4.3.+`

## 5.3.0 &mdash; 2026-06-22
* [Added] New event `onLocationFilter` — fires when the tracking location-filter **rejects** a location (eg: horizontal accuracy worse than `LocationFilter.trackingAccuracyThreshold`, or a GPS spike under the `Conservative` policy: implausible implied-speed / statistical outlier). Rejected locations are **not** delivered to `onLocation`, so this is the only way to observe and adapt to them. The event provides the rejected `location`, a normalized `reason` (`"low-accuracy"` | `"implied-speed"` | `"outlier-capped"`), `accuracy`, and `trackingAccuracyThreshold`.
* [iOS] Pin `TSLocationManager ~> 4.2.0`
* [Android] Pin `tslocationmanager 4.2.+`

## 5.2.1 &mdash; 2026-06-12
* [iOS] Pin `TSLocationManager 4.1.10` — delivers the native fixes below.
* [Android] Pin `tslocationmanager 4.1.9` — delivers the native fixes below.
* [Added] New config option `LocationFilter.odometerPolicy` — selects the filtering policy applied to odometer-relevant samples, independent of `LocationFilter.policy`. Defaults to `adjust` (existing behavior: anomalous samples are capped but still accumulated); use `conservative` to reject GPS teleports outright, eliminating phantom odometer distance on devices that emit corrupted location bursts.
* [Fixed] Odometer under-counted the first `motionchange` location after exiting the stationary geofence: the Kalman filter restarted from a zero estimate, crediting only ~20% (Android) / ~1% (iOS) of the genuine exit distance (200–1000m). The filter now seeds from its first post-reset measurement, crediting the full gap distance.
* [Fixed][iOS] `LocationFilterPolicy.conservative` rejected the first `motionchange` fix after a stationary-geofence exit as an outlier — the outlier bound was time-independent. Android parity: the bound now scales with elapsed time via the kinematic cap, so genuine post-gap fixes are accepted while teleports (`dt ≈ 0`) are still rejected.
* [Fixed][iOS] Declare `FlutterFramework` dependency in the plugin's `Package.swift`, required by Flutter's Swift Package Manager integration (Flutter ≥ 3.38). Silences the missing-dependency warning at build time; CocoaPods consumers are unaffected.
* [Changed][Android] `geolocation.filter` options now apply at runtime via `setConfig` without restarting tracking (parity with iOS).
* [Changed] Example app — migrated the iOS Runner to the UIScene lifecycle (`UIApplicationSceneManifest` + `FlutterImplicitEngineDelegate` plugin registration), ahead of Apple's upcoming requirement.
* [Changed] Minimum Flutter SDK raised to `>=3.38.0` (aligned with `background_fetch`; required by the Swift Package Manager `FlutterFramework` integration).

## 5.2.0 &mdash; 2026-05-14
* [Fixed][Android] `watchPosition` crashes — `Integer`→`Long` / `Integer`→`Double` ClassCastException from Flutter MethodChannel type mapping, and incorrect `Map` response shape where Dart expected an `int` watchId.
* [Fixed][Android] `watchPosition` `@UiThread` RuntimeException — `EventSink.success()` called from background thread pool; now posted to main thread via `Handler(Looper.getMainLooper())`.
* [Added] New `Subscription` class — `watchPosition` and all `on*` event-listener methods now return a `Subscription` instance with a `.remove()` method for convenient listener teardown.
* [Changed] Example app — added "Watch position" toggle to SpeedDial FAB menu.

## 5.1.2 &mdash; 2026-04-20
* [Fixed][Android] App stuck on splash / logo after relaunch when the foreground service kept the process alive past Activity termination. Root cause: `HeadlessTask`'s static background `FlutterEngine` was never destroyed, so on main Activity reattach the stale engine conflicted with the freshly attaching main engine's plugin channels. `HeadlessTask.destroyBackgroundIsolate()` now runs when `BackgroundGeolocationModule.setActivity(activity)` receives a non-null Activity, clearing the background engine before the main engine attaches.
* [Changed] Example `main.dart` — added boot-trace `print()` milestones to make stuck-splash reproductions immediately identify the Dart boot stage that hangs.
* [Changed] Example bumps `background_fetch` to `^1.6.2` for the sibling fix that surfaced once the background engine started being properly destroyed (`MissingPluginException` on `com.transistorsoft/flutter_background_fetch/methods`).

## 5.1.1 &mdash; 2026-04-10
* [Added] New config option `PersistenceConfig.timestampFormat` — set to `"epoch"` to receive `timestamp` and `recorded_at` as epoch milliseconds (`number`) instead of the default ISO-8601 UTC strings.
* [Fixed][Android] `getCurrentPosition` timeout (408) with approximate (COARSE-only) location permission. With only approximate location granted, the SDK now resolves immediately with the first available location instead of waiting for samples that won't arrive.

## 5.1.0 &mdash; 2026-04-06

### 🚀 Zero Third-Party Native Logging Dependencies

The native `TSLocationManager` SDK no longer depends on **any** third-party logging frameworks on either platform:

- **[iOS]** Removed `CocoaLumberjack` — replaced with a custom, zero-dependency SQLite-backed logger using `os_log` for console output.
- **[Android]** Removed `slf4j` / `logback-android` — replaced with a custom SQLite-backed logger using the native Android `Log` API.

This eliminates a long-standing source of dependency conflicts for apps that use these popular logging libraries at different versions. The SDK's logging behavior, output format, and `emailLog` / `uploadLog` functionality remain identical.

* [iOS] Pin `TSLocationManager ~> 4.1.0`
* [Android] Pin `tslocationmanager 4.1.+`

## 5.0.7 &mdash; 2025-03-26
* Fix `Package.swift`: bump ios min `.v12`

## 5.0.6 &mdash; 2026-03-26
* Fix `Package.swift` for SPM users.  The package name is renamed `BackgroundGeolocation`

## 5.0.5 &mdash; 2026-02-21
* Support sparse updates on `LocationFilter`

## 5.0.4 &mdash; 2026-01-30
* Fix bug in `State` parsing.

## 5.0.3 &mdash; 2026-01-29
* Add guards in dart Location model to handle receiving dummy location-data provided by setOdometer when the SDK is !state.enabled or location auth is denied.  In this state, the SDK will simply zero the odometer, not caring about the location where that occured.

## 5.0.2 &mdash; 2026-01-28
* [iOS] Fix bug in iOS License Validation Failure modal dialog interfering with React Native app launching.  Change to less intrusive alert mechanism.
* [iOS] Fix bug returning wrong data-structure to watchPosition callback.
* [iOS] Fix first-launch issue with initial call to `.start()`..
* [iOS] Fix config.authorization bug (refreshPayload and refreshHeaders being ignored).
* [Android] Re-factor Android activity life-cycle management.  It's all done internally within SDK now.  No need for react-native plugin code to manually listen to Activity lifecycle and poke the SDK when interesting events happen.
* Fix bug not respecting `PersistenceConfig.geofenceTemplate`
* [iOS] Fix bug in `setOdometer` not resolving its `Promise`

## 5.0.1 &mdash; 2026-01-14
* [iOS] Fix syntax error in `Package.swift`

## 5.0.0 &mdash; 2026-01-14
* [Release] 5.0.0.  
* See [5.0.0 Migration Guide](https://github.com/transistorsoft/flutter_background_geolocation/tree/master/help/MIGRATION-GUIDE-5.0.0.md)
* See [5.0.0 Discussion](https://github.com/transistorsoft/flutter_background_geolocation/discussions/1595)

## 5.0.0-beta.4 &mdash; 2025-12-02
* Fix type-cast bug in GeofenceEvent while in headless-mode.

## 5.0.0-beta.3 &mdash; 2025-12-02
* [Android] Add proguard rules to preserve flutter plugin classnames (eg: HeadlessTask) in release with minifyEnabled.

## 5.0.0-beta.2 &mdash; 2025-11-24
* Bug fixes.
* [Android] Add guards against spurious geofence exit events reported with certain devices.

## 5.0.0-beta.1 &mdash; 2025-11-10
* Initial introduction of v5 beta.  See the [Migration Guide](https://github.com/transistorsoft/flutter_background_geolocation/blob/5.0.0-beta/help/MIGRATION-GUIDE-5.0.0.md)

## 4.18.3 &mdash; 2026-01-14
* [Android] Backport spurious stationary geofence exit detection from v5.  Google Play Services seems to have a bug where
 geofence exit events fire even while the device is still inside the geofence, causing the SDK to constantly enter the *m
oving* state, draining the battery

## 4.18.2 &mdash; 2025-11-29
* [Android] Rebuild with Android ELF Alignment

## 4.18.1 &mdash; 2025-11-08
* [Android] pin `tslocationmanager` at `3.+` in preparation for next release..

## 4.18.0 &mdash; 2025-09-08
* [Android] Remove Huawei HMS support for failure to provide their SDKs with *Android 16KB Page Size* compatibility.

## 4.17.1 &mdash; 2025-08-25
* Fix example/pubspec.yaml `enable-swift-package-manager: true`

## 4.17.0 &mdash; 2025-07-28
* [iOS] Implement Swift Package Manager support
* [example] Re-factor /example app's location marker images.

## 4.16.12 &mdash; 2025-07-07
* [Android] Rebuild `tslocationmanager` with AGP >= 8.5.1
* [example] Update example's `flutter_map` to latest `8.1.1`
* [Android] Implement behaviour for `locationAuthorizationRequest: "Any"` to not continue showing `backgroundPermissionRationale` after user clicks `[CANCEL]` button.

## 4.16.11 &mdash; 2025-06-16
* [Android] Fix issue with polygon geofencing where `identifier` consists of long strings, such as `aaaa-bbbb-cccccccc-dddd-eeeee
eeeeeee`.
* [Android] Fix edge-case where polygons can fail to fire after the containing geofence is exited.  This could happen if the containing geofence was exited without trigger an onMotionChange event.
* [iOS] Fix edge-case where polygon could fail to fire EXIT event after launching from terminated state when the containing geofence is exit causes background app restart.

## 4.16.10 &mdash; 2025-05-16
* [Android] Support *16KB pages sizes*.
* [iOS] Fix `ProviderChangeEvent.enabled` not showing the result of global *Privacy -> Location Services -> Enabled* switch
* [Android] Fix `java.util.ConcurrentModificationException at com.transistorsoft.locationmanager.location.SingleLocationRequest.getBestLocation`.

## 4.16.9 &mdash; 2025-02-13
* [Android] Re-compile library with jdk 17

## 4.16.8 &mdash; 2025-02-13
* [Android] Re-compile library with jdk 17 instead of 22

## 4.16.7 &mdash; 2025-02-13
* [Android] Fix `ConcurrentModificationException` in `StopTimeoutEvaluator`.

## 4.16.6 &mdash; 2024-12-19
* [Android] Address phenonenon of "UI Freezing".

## 4.16.5 &mdash; 2024-12-03
* [Android] Remove Android Setup Step for `proguard-rules.pro` in your `android/app/build.gradle`.  The SDK is now able to automatically apply its required `proguard-rules.pro`.

## 4.16.4 &mdash; 2024-11-12
* [Android] Remove enforcement of minimum Geofence radius `150`
* [Android] Fix issue with `TSLocationManagerActivity` (responsible for showing location permission / authorization dialogs).  Minimizing the app with an active permission dialog would cause the app's `MainActivity` to terminate on some devices.

## 4.16.3 &mdash; 2024-11-08
* [Android] Fix reported "screen flickering" issue on some devices when SDK requests permissions.
* [Android] Address Android synchronization issue with `TSLocation.toMap`.
* [iOS] Address crash in `TSConfig` due to "uncaught exception NSInvalidArgumentException"
* [Android] Change `foregroundServiceType` on `LocationRequestService` from `shortService` -> `location`.
* [iOS] Address inconsistent location-tracking performance on iOS.

## 4.16.2 &mdash; 2024-10-23
* [iOS] Fix bug with `triggerActivites` preventing motion-triggering in iOS simulator with simulated location.

## 4.16.1 &mdash; 2024-10-21
* [Android] Implement `Service.onTimeout` to handle `foregroundServiceType="shortService"` timeouts.
* [iOS] Add new `Config.activityType` `ACTIVITY_TYPE_AIRBORNE`.
* [iOS] Implement `Config.triggerActivities` for iOS.
* [Android] Guard against `NullPointerException` receiving a null location in `PolygonGeofenceService` event.
* [Android] Remove unused `import`s related to Flutter V1 Embedding.
* [Android] Address possible leak of `Activity` reference when terminating the app.  Ensure internal reference to `Activity` is nullified when app is terminated.
* [Android] Add improvements to Android geofencing-only mode with `goefenceModeHighAccuracy: true` where motion-activity updates disabled.
* [Android] Add error-checking in polygon-geofencing to handle a possible `NullPointerException`.
* [iOS] Fix broken linking to Settings screen in `locationAuthorizationAlert` on iOS 18.

## 4.16.0 &mdash; 2024-09-04
* [iOS] Fix bug in iOS *Polygon Geofencing* when running in geofences-only mode (`.startGeofences`).  iOS would mistakenly turn off location updates exactly 3 samples into the containing circular geofence of a polygon.
* Implement `notifyOnDwell` for polygon-geofences.

## 4.15.5 &mdash; 2024-06-12
* [Android] Remove permission `FOREGROUND_SERVICE_HEALTH`.  It turns out that this permission is no longer required when the `ActivityRecognitionServivce` is defined with a `foregroundServiceType="shortservice"`, which allows a background-launched foreground-service to stay active for up to 3 minutes, which is sufficient for the `ActivityRecognitionService`, which typically stays activated only for a few milliseconds.

## 4.15.4 &mdash; 2024-06-05
* [Android] Fix issues #1298 "Multiple geofence events triggered for a single geofence registration when registered individually".

## 4.15.3 &mdash; 2024-05-14
* [Android] Fix bug in .getCurrentPosition not returning or throwing an error in a condition where Network OFF and GPS ON.
* Fix bug in .changePace exception-handling, throwing a `FormatException` instead of `PlatformException`.

## 4.15.2 &mdash; 2024-04-22
* [iOS] Code-sign `TSLocationManager.xcframework` with new Apple Organization (*9224-2932 Quebec Inc*) certificate.

## 4.15.1 &mdash; 2024-03-27
* [iOS] Add PrivacyInfo -> TSLocationManager.xcframework
* [iOS] codesign TSLocationManager.xcframework
* [iOS] Update `CocoaLumberjack` version -> `3.8.5` (version which includes its own `PrivacyInfo`)
.
## 4.15.0 &mdash; 2024-03-19
* [iOS] Implement new [iOS Privacy Manifest](https://developer.apple.com/documentation/bundleresources/privacy_manifest_files?language=objc)
* Add property `AuthorizationEvent.status`, provding the HTTP status code from the `refreshUrl`.

## 4.14.3 &mdash; 2024-03-18
* [iOS] Fix bug in iOS scheduler, triggering ON incorrectly.  For example, given a `schedule: ['1 00:00-23:59'], the plugin was trigging on for `DAY 2`.

## 4.14.2 &mdash; 2024-03-14
* [iOS] Fix bug in polygon-geofencing:  monitoredIdentifiers not being cleared when `.removeGeofences()` is called, can result in null-pointer exception.

## 4.14.1 &mdash; 2024-03-12
* [Android] Change `foregroundServiceType` of the SDK's `GeofencingService` definition in its `AndroidManifest` from `shortService` -> `location`.

## 4.14.0 &mdash; 2024-02-27
* [iOS] Modify behaviour of stop-detection system to NOT turn off location-services but merely adjust desiredAccuracy as high as possible.  There were problems reported using `locationAuthorizationRequest: 'WhenInUse'` with recent versions of iOS where the stop-detection system could put the app to sleep during tracking if the motion API reported the device became momentarily stationary.

## 4.13.7 &mdash; 2024-02-13
* Fix minor static analysis issues reported in `dart` code referencing `part-of` directive.

## 4.13.6 &mdash; 2024-02-08
* [Android] Add multi FlutterEngine support to Android

## 4.13.5 &mdash; 2023-11-16
* [Android] Fix problem with polygon-geofencing license-validation not working in DEBUG builds when configured with product flavors.

## 4.13.4 &mdash; 2023-11-06
* [Android] HMS geolocation event does not provide a timestamp for the triggering location!!  Use System current time.
* [Android] Remove deprecated flutter V1 plugin architecture code (`registerWith`).
* [Android] Guard against Geofence SQLite query returning null in `GeofencingService`.
* [Android] Fix `ConcurrentModificationException` in `SingleLocationRequest.getBestLocation`

## 4.13.3 &mdash; 2023-10-12
* [Android] Fix `IllegalStateException` calling addGeofences when number of geofences exceeds platform maximum (100).

## 4.13.2 &mdash; 2023-10-05
* [Android] Fix error *Unhandled Exception: type 'Null' is not a subtype of type 'List<Object?>'* in `BackgroundGeolocation.geofences` / `getGeofence(uuid)`.
* [iOS] Rename iOS Obj-c classes, prefixing with `TS`.

## 4.13.1 &mdash; 2023-10-02
* [iOS] Fix "*Duplicate symbol error DummyPods_TSLocationManager*".

## 4.13.0 &mdash; 2023-09-28
* **Polygon Geofencing**:  The Background Geolocation SDK now supports *Polygon Geofences* (Geofences of any shape).  For more information, see API docs [`Geofence.vertices`](https://pub.dev/documentation/flutter_background_geolocation/latest/flt_background_geolocation/Geofence/vertices.html).  ℹ️ __*Polygon Geofencing*__ is [sold as a separate add-on](https://shop.transistorsoft.com/products/polygon-geofencing) (fully functional in *DEBUG* builds).

![](https://dl.dropbox.com/scl/fi/sboshfvar0h41azmb4tyv/polygon-geofencing-parc-outremont-400.png?rlkey=d2s0n3zbzu72e7s2gch9kxd4a&dl=1)
![](https://dl.dropbox.com/scl/fi/xz48myvjnpp8ko0l2tufg/polygon-geofencing-parc-lafontaine-400.png?rlkey=sf20ns959uj0a0fq0atmj55bz&dl=1)

* Remove `backup_rules.xml` from `AndroidManifest.xml` &mdash; it's causing conflicts with other plugins.
* [Android] Add proguard-rule for compilation of the android library to prevent from obfuscating the `BuildConfig` class to `a.a.class`, conflicting with other libraries.

## 4.12.3 &mdash; 2023-09-05
* [Android] Performance enhancements and error-checking.

## 4.12.2 &mdash; 2023-08-24

* [Android] Fix memory-leak in `.startBackgroundTask`:  If a `Task` timed-out and is "FORCE KILLED", it was never removed from a `List<Task>`.
* [Android] Fix `Exception NullPointerException:at com.transistorsoft.locationmanager.util.BackgroundTaskWorker.onStopped`

## 4.12.1 &mdash; 2023-08-23
* [iOS] Fix build failure "Use of '@import' when C++ modules are disabled"
* [Android] Modify Foreground-service management to use `stopSelfResult(startId)` instead of `stopSelf()`.  This could improve reports of Android ANR
`Context.startForeground`.
* [Android] Add sanity-check for invalid `Geofence` arguments (eg: invalid latitude/longitude).
* [Android] Add safety-checks in ForegroundService stop-handling.  There was a report of a *reproducible* crash while aggressively calling `.getCurrentPosition` in a `Timer` (eg: every second).
* [Android] Demote `HeartbeatService` from a Foreground Service to `AlarmManager` ONESHOT.  :warning: In your `onHeartbeat` event, if you intend to perform any kind of asynchronous function, you should wrap it inside `BackgroundGeolocation.startBackgroundTask` in order to prevents the OS from suspending your app before your task is complete:

```dart
BacckgroundGeolocation.onHeartbeat((event) async {
  print("[onHeartbeat] $event");
  // First register a background-task.
  var taskId = await BackgroundGeolocation.startBackgroundTask();
  try {
    // Now you're free to perform long-running tasks, such as getCurrentPosition()
    var location = await BackgroundGeolocation.getCurrentPosition(
      samples: 3,
      timeout: 30,
      extras: {
        "event": "heartbeat"
      }
    );
    print("[onHeartbeat] location: $location");
  } catch(error) {
    print("[getCurrentPosition] ERROR: $error");
  }
  // Be sure to singal completion of your background-task:
  BackgroundGeolocation.stopBackgroundTask(taskId);
});
```

* [Android] Fix NPE iterating a `List` in `AbstractService`. 
* [Android] If a `SingleLocationRequest` error occurs and at least one sample exits, prefer to resolve the request successfully rather than firing the error (eg: `getCurrentPosition`, `motionchange`, `providerchange` requests).

## 4.12.0 &mdash; 2023-08-16
* [Android] :warning: If you have the following elements defined in your __`AndroidManifest.xml`__, __DELETE__ them:
```diff
-       <service android:name="com.transistorsoft.locationmanager.service.TrackingService" android:foregroundServiceType="location" />
-       <service android:name="com.transistorsoft.locationmanager.service.LocationRequestService" android:foregroundServiceType="location" />
```
* [Android] Re-factor getCurrentPosition to prefer more recent location vs more accuracy (within limits)
* [Android] Android 14 (API 34) support:  Android 14 is more strict with scheduling `AlarmManager` "exact alarms" (which the plugin does take advantage of).  If you wish the plugin to use `AlarmManager` "exact alarms" in your app, you must now explicitly define that permission in your own `AndroidManifest`:
```xml
<manifest>
    <uses-permission android:minSdkVersion="34" android:name="android.permission.USE_EXACT_ALARM" />
</manifest>
```

* [Android] Android 14 (API 34) support:  Re-factor BackgroundTaskService to use `WorkManager` instead of a foreground-service.
* [Android] Android 14 (API 34) support: Due to new runtime permission requirements on `AlarmManager` exact alarms (`android.permission.SCHEDULE_EXACT_ALARM`), the plugin can no longer rely upon launching a foreground-service using an exact alarm.  Instead, the plugin will create a geofence around the current position (configured with `initialTriggerEntry`) to hopefully immediately launch a foreground-service to handle the fake geofence event, since Android allows foreground-service launches due to Geofencing events.
* [Android] Android 14 (API 34) support:  All foreground-services now require an `android:foregroundServiceType` in the plugin's `AndroidManifest` (handled automatically by the plugin).
* [Android] Android 14 (API 34) support: Fix error "*One of RECEIVER_EXPORTED or RECEIVER_NOT_EXPORTED should be specified*" in `DeviceSettings.startMonitoringPowerSaveChanges`. 

## 4.11.1 &mdash; 2023-06-09
* Fix nullsafety issue in `TransistorAuthorizationToken.destroy`.
* [Android] Log `ApiException.getStatusCode()` if native `addGeofence` method fails.
* Update /example app for full nullsafety.

## 4.11.0 &mdash; 2023-05-04
* [Android] Gradle v8 now requires `namespace` attribute in gradle files.
* [iOS] iOS 16.4 made a major change to location-services, exposed only when `Config.showsBackgroundLocationIndicator` is `false` (the default).  As a result of this change, `Config.showsBackgroundLocationIndicator` will now default to `true`.

## 4.10.3 &mdash; 2023-04-19
* [Android] Upgrade `logback-android` dependency to `3.0.0` (`org.slf4j-api` to `2.0.7).

## 4.10.2 &mdash; 2023-04-12
* [Android] Fix String concatenation issue on Turkish devices where method-name composed for use with reflection is incorrectly capitalized (ie: `isMoving -> `setIsMoving` is incorrectly capitalized with Turkish capital as `setİsMoving`.  Simply enforce `Locale.ENGLISH` when performing `String.toUpperCase(Locale.ENGLISH)`.

* [iOS] Fix bug in TSScheduler.  When schedule was cleared via .setConfig, only the State.schedulerEnabled property was set to false, but the TSScheduler singleton contained an internal 'enabled' property which was not reset to false.  Solution was to simply call stop() method upon TSScheduler singleton.

## 4.10.1 &mdash; 2023-03-30
* [Android] Bump default `hmsLocationVersion = 6.9.0.300`.  There are reports of Google rejecting apps due to older huawei HMS dependenc
ies.
* [Android] Fix `ClassCastException` related to Motion API error

## 4.10.0 &mdash; 2023-03-29
* [Android] Introduce __Huawei HMS Support__.  Requires a separate license key [purchased here](https://shop.transistorsoft.com/collections/frontpage/products/huawei-background-geolocation).
* [iOS] Fix for iOS 16.4.  iOS 16.4 introduces changes to CoreLocation behaviour when using Config.showsBackgroundLocationIndi
cator: false.
* [Android] Added extra logic in a location error-handler to mitigate against a possible edge-case where a location-error fetching the onMotionChange position could possibly result in an infinite loop, causing a stackoverflow exception:
```
at com.transistorsoft.locationmanager.service.TrackingService.changePace(TrackingService.java:264)
at com.transistorsoft.locationmanager.service.TrackingService$c.onError(TrackingService.java:69)
at com.transistorsoft.locationmanager.location.SingleLocationRequest.onError(SingleLocationRequest.java:18)
at com.transistorsoft.locationmanager.location.SingleLocationRequest.start(SingleLocationRequest.java:71)
at com.transistorsoft.locationmanager.location.TSLocationManager.getCurrentPosition(TSLocationManager.java:3)
at com.transistorsoft.locationmanager.service.TrackingService.changePace(TrackingService.java:321)
at com.transistorsoft.locationmanager.service.TrackingService$c.onError(TrackingService.java:69)
at com.transistorsoft.locationmanager.location.SingleLocationRequest.onError(SingleLocationRequest.java:18)
at com.transistorsoft.locationmanager.location.SingleLocationRequest.start(SingleLocationRequest.java:71)
at com.transistorsoft.locationmanager.location.TSLocationManager.getCurrentPosition(TSLocationManager.java:3)
at com.transistorsoft.locationmanager.service.TrackingService.changePace(TrackingService.java:321)
at com.transistorsoft.locationmanager.service.TrackingService$c.onError(TrackingService.java:69)
at com.transistorsoft.locationmanager.location.SingleLocationRequest.onError(SingleLocationRequest.java:18)
at com.transistorsoft.locationmanager.location.SingleLocationRequest.start(SingleLocationRequest.java:71)
.
.
.
```

## 4.9.0 &mdash; 2023-02-01
* [Fixed][Android] Implement support for `play-services-location v21` (`ext.playServicesLocationVersion` in your `android/build.gradle`).  The plugin can now work with either `<= v20` or `>= v21`.

## 4.8.7 &mdash; 2023-01-25
* [Fixed] Resolve minor dart static analysis warnings (mostly to do with curly braces).

## 4.8.6 &mdash; 2023-01-19
* [Changed] __Android__ Update `logback-android` version.

## 4.8.5 &mdash; 2022-12-12
* [Fixed] __Android__: Catch `Fatal Exception: java.lang.IllegalArgumentException: NetworkCallback was already unregistered`
* [Fixed] __Android__ It has been discovered that the Android logger `logback-android` has not been automatically clearing all expired records (`Config.logMaxDays`) from the log database.  The `logback-android` database consists of three tables and only *one* was being cleared (see https://github.com/tony19/logback-android/pull/214), resulting in a constantly growing database (where `logLevel > LOG_LEVEL_OFF`).  This version of the plugin will alter the `logback-android` database tables with `ON DELETE CASCADE` to ensure all log-data is properly removed.
* [Added] Added two new *HTTP RPC* commands `stopSchedule` and `startSchedule` (See API docs *HTTP Guide* for more information).

## 4.8.4 &mdash; 2022-11-03
* [Fixed] Fixed bug in `onLocation` error-handler.  If multiple onLocation event-handlers are registered, only the first registered error callback would be executed (once for each listener) when a LocationError occurs.

## 4.8.3 &mdash; 2022-10-27
* [Android] add `@pragma('vm:entry-point') to lib's `_headlessCallbackDispatcher`, required for *release* builds on Flutter >= 3.3.0.

## 4.8.2  &mdash; 2022-10-26
* [Android] Fix logic error with `getCurrentPosition` not respecting `timeout`.
* [Android] `play-services:location` has [introduced a breaking change](https://developers.google.com/android/guides/releases#october_13_2022) in `v21`, breaking the plugin.  `googlePlayServicesLocationVersion` will be capped with a maximum of `v20`.  The next major release (`4.10.0`) will set a minimum required version of `v21`.

## 4.8.1 &mdash; 2022-10-14
* [iOS] Rebuild `TSLocationManager.xcframework` with *XCode 13*.
* [Android] Remove obsolete steps from Android Setup instructions.

## 4.8.0 &mdash; 2022-09-29
* [iOS] Build `TSLocationManager.xcframework` with *XCode 14*.
* [Android] Add new Config Notification.channelId for custom customizing the NotificationChannel id.  Some use
rs have an existing foreground-service and NotificationChannel so wish to have the plugin's foreground-service
s share the same notification and channel.  This option should generally not be used.
* [Android] Add permission `android.permission.POST_NOTIFICATIONS` for Android 13 (targetSdkVersion 33).  Requ
ired to allow enabling notifications in Settings->Apps.
* [Android] Add new Config option `Authorization.refreshHeaders` for full control over HTTP headers sent to `Authorization.refreshUrl` when refreshing auth token.
* [Android] Add `null` check when executing `PowerManager.isPowerSaveMode()`
* [Android] Add new `Config.disableProviderChangeRecord (default false)` to allow disabling the automatical HTTP POST of the `onProviderChange` location record.  Some users do not want this automatically uploaded locatio
n whenever the state of location-services is changed (eg: Location-services disabled, Airplane mode, etc).
* [Android] Fix bug with `disableMotionActivityUpdates: true` and calling `.start()` followed immediately by `.changePace(true)`.  The SDK would fail to enter the moving state, entering the stationary state instead.

## 4.7.2 &mdash; 2022-09-06
* Add new iOS 15 `CLLocation` attribute `Location.ellipsoidal_altitude` *The altitude as a height above the World Geodetic System 1984 (WGS84) ellipsoid, measured in meters*.  Android `Location.altitude` has always returned *ellipsoidal altutude*, so both `Location.altitude` and `Location.ellipsoidal_altitude` will return the same value.

## 4.7.1 &mdash; 2022-08-08
* [Android] Fix `java.lang.IllegalArgumentException `TSProviderManager.handleProviderChangeEvent`.
* [Android] `startOnBoot: false` with `stopOnTerminate: false` could start-on-boot.
* [Android] `State.enabled` returned by calling `.stop()` returns `true` due to implementation running in a background-thread but `callback` executed immediately on the main-thread.  However, requesting `.state` immediately after calling `.stop` *would* return the correct value of `State.enabled`.
* [Android] Fix `notification.sticky` not being respected.


## 4.7.0 &mdash; 2022-06-21
* [Android] Fix bug in `onProviderChange` event:  not properly detecting when location-services disabled.
* [Android] __Android 12__:  Guard `Context.startForegroundService` with `try / catch`: the plugin will now catch exception `ForegroundServiceStartNotAllowedException` and automatically retry with an `AlarmManager` *oneShot* event.
* [Android] __Android 12__: Refactor foreground-service management for Android 12:  A way has been found to restore the traditional behaviour of foreground-services, allowing them to stop when no longer required (eg: where the plugin is in the stationary state).
* [Android] Refactor application life-cycle management.  Remove deprecated permission `android.permission.GET_TASKS` traditionally used for detecting when the app has been terminated.  The new life-cycle mgmt system can detect Android headless-mode in a much more elegant manner.
* [Android] Better handling for `WhenInUse` behaviour:  The plugin will not allow `.changePace(true)` to be executed when the app is in the background (since Android forbids location-services to initiated in the background with `WhenInUse`).
* [Android] Refactor `useSignificantChangesOnly` behaviour.  Will use a default `motionTriggerDelay` with minimum 60000ms, minimum `distanceFilter: 250` and enforced `stopTimeout: 20`.
* [iOS] iOS 15 has finally implemented *Mock Location Detection*.  `location.mock` will now be present for iOS when the location is mocked, just like Android.

## 4.6.3 &mdash; 2022-05-27
* [Android] Fix bug in Android 12 support for executing `.start()` in background while terminated.  Used `JobScheduler` ONESHOT instead of `AlarmManager`.
* [Android] Plugin could be placed into an infinite loop requesting motionchange position in some cases.
* [Android] Address `ConcurrentModificationException` in `onPermissionGranted`.

## 4.6.2 &mdash; 2022-05-11
* [Android] Fix issue device reboot behaviour related to change in `4.6.1` for Android 11.  Could produce multiple motionchange requests after airplane-mode togged off after reboot.
## 4.6.1 &mdash; 2022-05-11
* [Android] If on device reboot location-services fails to provide a location (eg: timeout, airplane mode), the plugin would rely on motion API events to try again.  This is a problem if the motion api is disabled.  Instead, the SDK will keep trying to retrieve a location.
* [Android] Android 12 support for `ForegroundServiceStartNotAllowedException`:  immediately launch the SDK's `TrackingService` as soon as `.start()` executes.  If a location-timeout occurs while fetching the onMotionChange position after device reboot with `startOnBoot: true`, the `ForegroundServiceStartNotAllowedException` could be raised.
* [Android] Add two new attributes `android:enabled` and `android:permission` to the SDK's built-in `BootReceiver`:
```xml
<receiver android:name="com.transistorsoft.locationmanager.BootReceiver" android:enabled="true" android:exported="false" android:permission="android.permission.RECEIVE_BOOT_COMPLETED">
```

## 4.6.0 &mdash; 2022-05-06
* [Android] Android 12 support for executing `.start()` and `.getCurrentPosition()` while the plugin is disabled and in the background.  This is a bypass of new Android 12 restrictions for starting foreground-services in the background by taking advantage of AlarmManager.

```
Fatal Exception: android.app.ForegroundServiceStartNotAllowedException: startForegroundService() not allowed due to mAllowStartForeground false: service
```

## 4.5.0 &mdash; 2022-04-29
* [Android] Add a few extra manufacturer-specific `Intent` for `DeviceSettings.showPowerManager()`.
* [Android] Minimum `compileSdkVersion 31` is now required.
* [Android] Now that a minimum `targetSdkVersion 29` is required to release an Android app to *Play Store*, the SDK's `AndroidManifest` now automatically applies `android:foregroundServiceType="location"` to all required `Service` declarations.  You no longer need to manually provide overrides in your own `AndroidManifest`, ie:
```diff
<manifest>
    <application>
-       <service android:name="com.transistorsoft.locationmanager.service.TrackingService" android:foregroundServiceType="location" />
-       <service android:name="com.transistorsoft.locationmanager.service.LocationRequestService" android:foregroundServiceType="location" />
    </application>
</manifest>
```

## 4.4.0 &mdash; 2022-03-30
* [Android] Upgrade `android-permissions` dependency from 0.1.8 -> 2.1.6.
* [iOS] Rebuild `TSLocationManager.xcframework` with XCode 13.3

## 4.3.5 &mdash; 2022-03-29
* Config.authorization:  append Config.headers with request to refreshUrl

## 4.3.4 &mdash; 2022-02-16
* [Android] While testing adding 20k geofences, the Logger can cause an `OutOfMemory` error.  Define a dedicated thread executor `Executors.newFixedThreadPool(2)` for posting log messages in background.
* [iOS] remote event-listeners in onAppTerminate to prevent onEnabledChange event being fired in a dying app configured for `stopOnTerminate: true`

## 4.3.3 &mdash; 2022-01-19
* [Fixed][iOS] Regression bug in iOS SAS authorization strategy
* [Fixed][Android] logLevel not defaulting to LOG_LEVEL_OFF on first install.
* [Fixed][Android] Some device report that locationAuthorizationAlert is not auto-hiding the invisible TSLocationManagerActivity in some cases.
* [Changed] Provide default values for Location parameters defined as `late` (Location.event, Location.mock).  Location.event will be empty-string when there is no corresponding event.

## 4.3.2 &mdash; 2021-11-24
* [Fixed][iOS} iOS Config.authorization did not allow http response status 201

## 4.3.1 &mdash; 2021-10-01
* [Fixed][Android] Android custom layout (`Config.notification.layout`) events not working in Headless mode.
* [Fixed] Fix to `reset:false` behaviour.  When `.ready()` was called a 2nd time, the plugin would apply the config anyway, bypassing `reset:false`.
* [Added] New `Authorization.strategy "SAS"` (alternative to default `JWT`).

## 4.3.0 &mdash; 2021-09-13

* [Added][Android] Implement new Android 12 "reduced accuracy" mechanism`requestTemporaryFullAccuracy`.

## [4.2.3] &mdash; 2021-07-02
* [Fixed][iOS] `Authorization.refreshPayload refreshToken` was not performing a String replace on the `{refreshToken}` template, instead over-writing the entire string.  Eg:  if provided with `'refresh_token': 'Bearer {refreshToken}`, `Bearer ` would be over-written and replaced with only the refresh-token.

## [4.2.2] &mdash; 2021-07-01
* [Fixed][Android] Fixed crash reported by Huawei device, where verticalAccuracy returns NaN.
* [Fixed][iOS] add config change listeners for `heartbeatInterval` and `preventSuspend` to dynamically update interval when changed with `setConfig`.

## [4.2.1] &mdash; 2021-08-03
* [Changed][Android] Revert default `okHttpVersion` back to `3.12.13`.  `4.x` requires `minSdkVersion 21` (*Android 5*).

## [4.2.0] &mdash; 2021-08-02
* [Changed][Android] Update Android default `okhttp` version to `4.9.1`.
* [Changed][Android] Update Android `eventbus` to `3.2.0`.
* [Changed][Android] Update Android `android-permissions` to import from *MavenCentral* instead of deprecated `jCenter`.
* [Changed][iOS] Re-compile iOS `TSLocationManager` using XCode 12.4 instead of `12.5.1`.
* [Fixed][Android] Fix an edge-case requesting motion permission.  If `getCurrentPosition()` is executed before `.start()`, the Android SDK fails to request motion permission.

## 4.0.2 &mdash; 2021-06-11
* [Fixed][iOS] Reports 2 reports of iOS crash `NSInvalidArgumentException (TSLocation.m line 178)` with iOS 14
.x.  Wrap JSON serialization in @try/@catch block.  iOS JSON serialization docs state the supplied NSError err
or ref should report problems but it seems this is only "sometimes" now.

## 4.0.1 &mdash; 2021-06-09
- Same as previous version.  Simply performed flutter format on dart code to satisfy dart analyzer on pub.dev

## 4.0.0 &mdash; 2021-06-09
* Release nullsafety version as 4.0.0.
* [Changed] Add extra logic block to isMainActivityActive to compare launchActivity with baseActivity className

## 4.0.0-nullsafety.7 &mdash; 2021-06-07
* [Changed] `Config.authorization` will perform regexp on the received response, searching for keys such as `accessToken`, `access_token`, `refreshToken`, `refresh_token`, rather than performing regexp on the data itself.

## 4.0.0-nullsafety.6 &mdash; 2021-04-26
* [Fixed] Nullsafety casting bug in `DeviceInfo`, `DeviceSettings`.

## 4.0.0-nullsafety.5 &mdash; 2021-04-22
* [Fixed][Android] Fix threading issue `ConcurrentMmodificationException` in `TSConfig`.

## 4.0.0-nullsafety.4 &mdash; 2021-04-20
* [Fixed][Android] Don't synchronize access to ThreadPool.  Addresses ANR issues
* [Fixed] `DeviceSettings` `_CastError (type 'Future<dynamic>' is not a subtype of type 'FutureOr<bool>' in type cast)`

## 4.0.0-nullsafety.3 &mdash; 2021-04-19

* [Fixed][Android] Implmementing State.didDeviceReboot in previous version introduced a source of ANR due time required to generate and persist JSON Config.  Solution is to simply perform in Background-thread.

## 4.0.0-nullsafety.2 &mdash; 2021-04-08

* [Added] New `State` param `State.didDeviceReboot`, signals if the device was rebooted.
* [Added] Added new `locationTemplate` property `timestampMeta`.

## 4.0.0-nullsafety.1 &mdash; 2021-04-01

* [Fixed][Android] Flutter 2 breaks Android Headless mode with null-pointer exception.

## 4.0.0-nullsafety.0 &mdash; 2021-03-22

* [Added] Dart nullsafety.

## 2.1.0 &mdash; 2021-06-07
- [Changed] `Config.authorization` will perform regexp on the received response, searching for keys such as `accessToken`, `access_token`, `refreshToken`, `refresh_token`.

## 2.0.5 &mdash; 2021-04-21
- [Fixed][Android] Fix threading issue `ConcurrentMmodificationException` in `TSConfig`

## 2.0.4 &mdash; 2021-04-20
* [Fixed][Android] Don't synchronize access to ThreadPool.  Addresses ANR issues.

## 2.0.3 &mdash; 2021-04-18
* [Fixed][Android] Implmementing State.didDeviceReboot in previous version introduced a source of ANR due time required to generate and persist JSON Config.  Solution is to simply perform in Background-thread.

## 2.0.2 &mdash; 2021-04-08

* [Added] New `State` param `State.didDeviceReboot`, signals if the device was rebooted.
* [Added] Added new `locationTemplate` property `timestampMeta`.

## 2.0.1 &mdash; 2021-03-29

* [Fixed][Android] Flutter 2 did something to break Headless registration.

## 2.0.0 &mdash; 2021-03-16

* [Changed][iOS] Migrate `TSLocationManager.framework` to new `.xcframework` for *MacCatalyst* support with new Apple silcon.

### :warning: Breaking Change:  Requires `cocoapods >= 1.10+`.

*iOS'* new `.xcframework` requires *cocoapods >= 1.10+*:

```console
$ pod --version
// if < 1.10.0
$ sudo gem install cocoapods
```

### :warning: Breaking Change: `background_fetch`.

- See [Breaking Changes with `background_fetch@0.7.0`](https://github.com/transistorsoft/flutter_background_fetch/blob/master/CHANGELOG.md#070---2021-02-11)

## 1.11.1 &mdash; 2021-02-17

- [Fixed][iOS] `startOnBoot: false` was not being respected.
- [Fixed][Android] If multiple simultaneous calls to `getCurrentPosition` are executed, the location permission handler could hang and not return, causing neither `getCurrentPosition` request to execute.

## 1.11.0 &mdash; 2021-01-26

- [Changed] Remove `Config.encrypt` feature.  This feature has always been flagging a Security Issue with Google Play Console and now the iOS `TSLocationManager` is being flagged for a virus by *Avast* *MacOS:Pirrit-CS[PUP]*.  This seems to be a false-positive due to importing [RNCryptor](https://github.com/RNCryptor/RNCryptor) package.
- [Fixed][Android] If `stopAfterElapsedMinutes` was configured with a value greater-than `stopTimeout`, the event would fail to fire.

## 1.10.3 &mdash; 2020-11-05

- [Fixed][iOS] Fix issue with iOS buffer-timer with requestPermission.  Could execute callback twice.

## 1.10.2 &mdash; 2020-11-03

- [Fixed][iOS] When requesting `WhenInUse` location permission, if user grants "Allow Once" then you attempt to upgrade to `Always`, iOS simply does nothing and the `requestPermission` callback would not be called.  Implemented a `500ms` buffer timer to detect if the iOS showed a system dialog (signalled by the firing of `WillResignActive` life-cycle notification).  If the app does *not* `WillResignActive`, the buffer timer will fire, causing the callback to `requestPermission` to fire.
- [Fixed][Android] Issue with `requestPermission` not showing `backgroundPermissionRationale` dialog on `targetSdkVersion 29` when using `locationAuthorizationRequest: 'WhenInUse'` followed by upgrade to `Always`.
- [Added] Added two new `Location.coords` attributes `speed_accuracy` and `heading_accuracy`.
- [Fixed][iOS] fix bug providing wrong Array of records to `sync` method when no HTTP service is configured.
- [Fixed][Android] Add extra logic for `isMainActivityActive` to detect when `TSLocationManagerActivity` is active.

## 1.10.1 &mdash; 2020-09-30

- [Fixed][Android] `isMainActivityActive` reported incorrect results for Android apps configured with "product flavors".  This would cause the SDK to fail to recognize app is in "headless" state and fail to transmit headless events.
- [Added][Android] `Location.coords.altitudeAccuracy` was not being returned.
- [Added][Android] Android 11 `targetSdkVersion 30` support for new Android background location permission with new `Config.backgroundLocationRationale`.  Android 11 has [changed location authorization](https://developer.android.com/preview/privacy/location) and no longer offers the __`[Allow all the time]`__ button on the location authorization dialog.  Instead, Android now offers a hook to present a custom dialog to the user where you will explain exactly why you require _"Allow all the time"_ location permission.  This dialog can forward the user directly to your application's __Location Permissions__ screen, where the user must *explicity* authorize __`[Allow all the time]`__.  The Background Geolocation SDK will present this dialog, which can be customized with `Config.backgroundPermissionRationale`.

![](https://dl.dropbox.com/s/343nbrzpaavfser/android11-location-authorization-rn.gif?dl=1)

```dart
BackgroundGeolocation.ready(Config(
  locationAuthorizationRequest: 'Always',
  backgroundPermissionRationale: PermissionRationale(
    title: "Allow access to this device's location in the background?",
    message: "In order to allow X, Y and Z in the background, please enable 'Allow all the time' permission",
    positiveAction: "Change to Allow all the time",
    negativeAction: "Cancel"
  )
));
```
- [Fixed][iOS] Add intelligence to iOS preventSuspend logic to determine distance from stationaryLocation using configured stationaryRadius rather than calculated based upon accuracy of stationaryLocation.  If a stationaryLocation were recorded having a poor accuracy (eg: 1000), the device would have to walk at least 1000 meters before preventSuspend would engage tracking-state.
- [Fixed][Android] Android LocationRequestService, used for getCurrentPosition and motionChange position, could remain running after entering stationary state if a LocationAvailability event was received before the service was shut down.
- [Fixed][iOS] Ignore didChangeAuthorizationStatus events when disabled and no requestPermissionCallback exists.  The plugin could possibly respond to 3rd-party permission plugin events.

## 1.10.0+1 &mdash; 2020-08-21
- [Docs] Improve docs for `Location` class; adding missing docs for `Coords`, `Battery`, `Activity`.

## 1.10.0 &mdash 2020-08-20

- [Added][iOS] iOS 14 introduces a new switch on the initial location authorization dialog, allowing the user to "disable precise location".  In support of this, a new method `BackgroundGeolocation.requestTemporaryFullAccuracy` has been added for requesting the user enable "temporary high accuracy" (until the next launch of your app), in addition to a new attribute `ProviderChangeEvent.accuracyAuthorization` for learning its state in the event `onProviderChange`:
![](https://dl.dropbox.com/s/dj93xpg51vspqk0/ios-14-precise-on.png?dl=1)

```dart
void _onProviderChange(bg.ProviderChangeEvent event) async {
  print("[providerchange] - $event");
  // Did the user disable precise locadtion in iOS 14+?
  if (event.accuracyAuthorization == bg.ProviderChangeEvent.ACCURACY_AUTHORIZATION_REDUCED) {
    // Supply "Purpose" key from Info.plist as 1st argument.
    bg.BackgroundGeolocation.requestTemporaryFullAccuracy("DemoPurpose").then((int accuracyAuthorization) {
      if (accuracyAuthorization == bg.ProviderChangeEvent.ACCURACY_AUTHORIZATION_FULL) {
        print("[requestTemporaryFullAccuracy] GRANTED:  $accuracyAuthorization");
      } else {
        print("[requestTemporaryFullAccuracy] DENIED:  $accuracyAuthorization");
      }
    }).catchError((error) {
      print("[requestTemporaryFullAccuracy] FAILED TO SHOW DIALOG: $error");
    });
  }
}
```
These changes are fully compatible with Android, which will always return `ProviderChange.ACCURACY_AUTHORIZATION_FULL`

- [Added][Android] Add `onChange` listener for `config.locationAuthorizationRequest` to request location-authorization.
- [Changed][iOS] If `locationAuthorizationRequest: 'WhenInUse'` and the user has granted the higher level of `Always` authorization, do not show `locationAuthorizationAlert`.
- [Added][iOS] Apple has changed the behaviour of location authorization &mdash; if an app initially requests `When In Use` location authorization then later requests `Always` authorization, iOS will *immediately* show the authorization upgrade dialog (`[Keep using When in Use`] / `[Change to Always allow]`).
- [Changed][iOS] When `locationAuthorizationRequest: 'Always'`, the SDK will now initially request `WhenInUse` followed immediately with another request for `Always`, rather than having to wait an unknown length of time for iOS to show the authorization upgrade dialog:

**Example**
```dart
await bg.BackgroundGeolocation.ready(bg.Config(
  locationAuthorizationRequest: 'WhenInUse'
));

//
// some time later -- could be immediately after, hours later, days later, etc.
//
// Simply update config to "Always" -- iOS will automatically show the authorization upgrade dialog.
await bg.BackgroundGeolocation.setConfig(bg.Config(
  locationAuthorizationRequest: 'Always'
));
```
![](https://dl.dropbox.com/s/0alq10i4pcm2o9q/ios-when-in-use-to-always-CHANGELOG.gif?dl=1)

- [Fixed][Android] Extras provided with a `List` of `Map` fail to recursively convert the Map to JSON, eg:
```dart
BackgroundGeolocation.ready(bg.Config(
  extras: {
    "foo": [{  // <-- List of Map won't be converted to JSON
        "foo": "bar"
    }]
  }
))
```

- [Fixed][iOS] when `getCurrentPosition` is provided with `extras`, those `extras` overwrite any configured `Config.extras` rather than merging.
- [Fixed][Android] When cancelling Alarms, use `FLAG_UPDATE_CURRENT` instead of `FLAG_CANCEL_CURRENT` -- there are [reports](https://stackoverflow.com/questions/29344971/java-lang-securityexception-too-many-alarms-500-registered-from-pid-10790-u) of older Samsung devices failing to garbadge-collect Alarms, causing the number of alarms to exceed maximum 500, generating an exception.

## 1.9.3 - 2020-07-16
- No changes from `1.9.2`.  This version is merely a bump to satisfy pub.dev penalty for placing http urls in README instead of https.

## 1.9.2 - 2020-07-08
- [Added][Android] New Config option `Notification.sticky` (default `false`) for allowing the Android foreground-service notification to be always shown.  The default behavior is the only show the notification when the SDK is in the *moving* state, but Some developers have expressed the need to provide full disclosure to their users when the SDK is enabled, regardless if the device is stationary with location-services OFF.
- [Added] Support for providing a native "beforeInsert" block in iOS `AppDelegate.m` and Android `Application.java` / `Application.kt`.  The returned object will be inserted into the SDK's SQLite database and uploaded to your `Config.url`.
__iOS__ `AppDelegate.m`
```obj-c
- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)launchOptions {
    [GeneratedPluginRegistrant registerWithRegistry:self];

    // [OPTIONAL] This block is called before a location is inserted into the background_geolocation SQLite database.
    // - The returned NSDictionary will be inserted.
    // - If you return nil, no record will be inserted.
    TSLocationManager *bgGeo = [TSLocationManager sharedInstance];
    bgGeo.beforeInsertBlock = ^NSDictionary *(TSLocation *tsLocation) {
        CLLocation *location = tsLocation.location;

        NSLog(@"[beforeInsertBlock] %@: %@", tsLocation.uuid, location);

        // Return a custom schema or nil to cancel SQLite insert.
        return @{
            @"lat": @(location.coordinate.latitude),
            @"lng": @(location.coordinate.longitude),
            @"battery": @{
                @"level": tsLocation.batteryLevel,
                @"is_charging": @(tsLocation.batteryIsCharging)
            }
        };
    };

    return [super application:application didFinishLaunchingWithOptions:launchOptions];
}
```
__Android__ `Application.java`
```java
public class Application  extends FlutterApplication {
    @Override
    public void onCreate() {
        super.onCreate();

        BackgroundGeolocation.getInstance(this).setBeforeInsertBlock(new TSBeforeInsertBlock() {
            @Override
            public JSONObject onBeforeInsert(TSLocation tsLocation) {
                Location location = tsLocation.getLocation();
                JSONObject json = new JSONObject();
                JSONObject battery = new JSONObject();
                try {
                    json.put("lat", location.getLatitude());
                    json.put("lng", location.getLongitude());

                    battery.put("level", tsLocation.getBatteryLevel());
                    battery.put("is_charging", tsLocation.getBatteryIsCharging());
                    json.put("battery", battery);
                    return json;
                } catch (JSONException e) {
                    e.printStackTrace();
                    return null;
                }
            }
        });
    }
}
```

## 1.9.1 - 2020-07-02

- [Fixed][iOS] Geofence `EXIT` sometimes not firing when using `notifyOnDwell`.
- [Changed][Android] Refactor geofencing-only mode to not initiate "Infinite Geofencing" when the total number of added geofences is `< 99` (the maximum number of simultaneous geofences that can be monitored on Android).  This prevents the SDK from periodically requesting location to query "geofences within `geofenceProximityRadius`".  iOS already has this behaviour (where its maximum simultaneous geofences is `19`).
- [Fixed][iOS] When using `#ready` with `reset: true` (the default), and `autoSync: false`, the SDK could initiate HTTP service if any records exist within plugin's SQLite database, since `reset: true` causes `autoSync: true` for a fraction of a millisecond, initiating the HTTP Service.

## 1.9.0 - 2020-06-15
- [Fixed][Android] `com.android.tools.build:gradle:4.0.0` no longer allows "*direct local aar dependencies*".  The Android Setup now requires a custom __`maven url`__ to be added to your app's root __`android/build.gradle`__:

A new step is required for *Android Setup*

:open_file_folder: `android/build.gradle`:

```diff

allprojects {
    repositories {
        google()
        jcenter()
+       maven {
+           // [required] flutter_background_geolocation
+           url "${project(':flutter_background_geolocation').projectDir}/libs"
+       }
+       maven {
+           // [required] background_fetch
+           url "${project(':background_fetch').projectDir}/libs"
+       }
    }
}
```

You might then clean your android project:

```sh
cd android
./gradlew clean
```

- [Fixed][Android] `onConnectivityChange` can report incorrect value for `enabled` when toggling between Wifi Off / Airplane mode.

## 1.8.0 - 2020-05-28
- [Fixed][Android] `onGeofence` event-handler fails to be fired when `maxRecordsToPersist: 0`.
- [Fixed][Android] `requestPermission` method was always returning `AUTHORIZATION_STATUS_ALWAYS` even when *When in Use* was selected.
- [Fixed] `insertLocation` exception (issue #220)
- [Fixed][iOS] When using `disableStopDetection: true` with `pausesLocationUpdatesAutomatically: true`, the `CLLocationManagerDelegate didPauseLocationUpdates` fired a `motionchange` with `isMoving: true` (should be `false`).
- [Fixed][Android] Fix `@UIThread` issue executing location error handler on background-thread.
- [Changed][Android] Gradle import `tslocationmanager` using `api` instead of `implementation` in order to allow overriding SDK's `AndroidManifest` elements (eg: `<service>` elements).
- [Fixed][iOS] When upgrading from a version previous `<1.4.0`, if any records exist within plugin's SQLite database, those records could fail to be properly migrated to new schema.
- [Added] New method `BackgroundGeolocation.destroyLocation(uuid)` for destroying a single location by `Location.uuid`.
- [Changed] Android library `tslocationmanager.aar` is now compiled using `androidx`.  For backwards-compatibility with those how haven't migrated to `androidX`, a *reverse-jetified* build is included.  Usage is detected automatically based upon `android.useAndroidX` in one's `gradle.properties`.
- [Fixed] Allow firebase-adapter to validate license flavors on same key (eg: .development, .staging).
- [Fixed][iOS] iOS geofence listeners on `onGeofence` method *could possibly* fail to be called when a geofence event causes iOS to re-launch the app in the background (this would **not** prevent the plugin posting the geofence event to your `Config.url`, only a failure of the dart `onGeofence` to be fired).

## 1.7.3 - 2020-04-14
- [Fixed] [iOS] Bug in Logger methods.  Args are received in native side with NSArray, not NSDictionary

## 1.7.2 - 2020-04-08
- [Added] [Android] Add new `Config.motionTriggerDelay (milliseconds)` for preventing false-positive triggering of location-tracking (while walking around one's house, for example).  If the motion API triggers back to `still` before `motionTriggerDelay` expires, triggering to the *moving* state will be cancelled.
- [Fixed] Address issue with rare reports of iOS crashing with error referencing `SOMotionDetector.m`.
- [Fixed] Odometer issue with Android/iOS:  Do not persist `lastOdometerLocation` when plugin is disabled.

## 1.7.1 - 2020-03-20
- [Added] [Android] Add an boolean extra `TSLocationManager: true` to the launch Intent of the foreground-notification, allowing application developers to determine when their app was launched due to a click on the foreground-notification.
- [Fixed] `Authorization` bug in refresh-url response-data recursive iterator.  Do not recurse into arrays in token-refresh response from server (`tokens` are not likely to be found there, anyway).
- [Added] iOS `Config.showsBackgroundLocationIndicator`, a Boolean indicating whether the status bar changes its appearance when an app uses location services in the background.

## 1.7.0 - 2020-02-21

- [Fixed] iOS bug related to significant-location-changes (SLC) API.  In a previous version, the plugin's geofence manager would stop monitoring SLC if the number of added geofences was < the maximum (20) (in order to not show the new iOS 13 dialog reporting background location usage when infinite-geofencing is not required).  The background-geolocation SDK uses several `CLLocationManager` instances and its `GeofenceManager` maintains its own instance.  However, it turns out that when *any* `CLLocationManager` instance stops monitoring the SLC API, then **ALL** instances stop monitoring SLC, which is highly unexpected and undocumented.  As a result, the plugin would lose its safety mechanism should the stationary geofence fail to trigger and iOS tracking could fail to start in some circumstances.
- [Fixed] `synchronize` methods in `TSLocationManager` to address Android NPE related to `buildTSLocation`.
- [Fixed] iOS:  Bug in `accessToken` RegExp in Authorization token-refresh handler.

### :warning: Breaking Change:  `background_fetch`:
- [Changed] Reference background_fetch dependency @ 0.5.3 with new iOS 13 BGTaskScheduler API.  See [Updated iOS Setup](https://github.com/transistorsoft/flutter_background_geolocation/blob/master/help/INSTALL-IOS.md#configure-background_fetch).



## 1.6.1 - 2020-01-17
- [Added] Implement four new RPC commands `addGeofence`, `removeGeofence`, `addGeofences`, `removeGeofences`.  Document available RPC commands in "HttpGuide".

## 1.6.0 - 2020-01-14
- [Changed] iOS: Prefix FMDB method-names `databasePool` -> `ts_databasePool` after reports of apps being falsely rejected by Apple for "private API usage".
- [Fixed] Android: Ensure that `location.hasSpeed()` before attempting to use it for distanceFilter elasticity calculations.  There was a report of a Device returning `Nan` for speed.
- [Fixed] Android:  Do not throttle http requests after http connect failure when configured with `maxRecordsToPersist`.
- [Fixed] Android: Respect `disableLocationAuthorizationAlert` for all cases, including `getCurrentPosition`.
- [Changed] Android: Modify behaviour of geofences-only mode to not periodically request location-updates.  Will use a stationary-geofence of radius geofenceProximityRadius/2 as a trigger to re-evaluate geofences in proximity.
- [Changed] Authorization refreshUrl will post as application/x-www-form-urlencoded instead of form/multipart
- [Changed] iOS geofencing mode will not engage Significant Location Changes API when total geofence count <= 18 in order to prevent new iOS 13 "Location summary" popup from showing frequent location access.
- [Fixed] Android:  Add hack for older devices to fix "GPS Week Rollover" bug where incorrect timestamp is recorded from GPS (typically where year is older by 20 years).
- [Fixed] When determining geofences within `geofenceProximityRadius`, add the `location.accuracy` as a buffer against low-accuracy locations.
- [Changed] Increase default `geofenceProximityRadius: 2000`.

## 1.5.0 - 2019-12-18
- [Changed] Upgrade to new Flutter "V2" Plugin API.  See [Upgrading pre 1.12 Android Projects](https://github.com/flutter/flutter/wiki/Upgrading-pre-1.12-Android-projects).  No extra steps required for "Android Headless Mode", it's all automatic now.
- [Changed] Modified Android Foreground Service intent to not restart activity on click.

## 1.4.5 - 2019-12-12
- [Changed] Upgrade iOS CocoaLumberjack dependency to ~>3.6.0 from ~>3.5.0.  It seems some other dependency out there is using CocaoLumberjack@3.6.0.
- [Changed] Fixed example app: flutter_map is messed up again.  Find another fork that works with lastest flutter api.

## 1.4.4 - 2019-12-12
- [Fixed] Previous Android version 1.4.3 was corrupted due to two copies of `tslocationmanager.aar` being deployed.

## 1.4.3 - 2019-12-09
- Rename folder docs -> help to satisfy dartdoc on pub.dev (API docs were missing).

## 1.4.2 - 2019-12-03
- [Fixed] iOS crash when launching first time `-[__NSDictionaryM setObject:forKey:]: object cannot be nil (key: authorization)'`
- [Changed] Remove Android warning `In order to enable encryption, you must provide the com.transistorsoft.locationmanager.ENCRYPTION_PASSWORD` when using `encrypt: false`.
- [Fixed] Added headless implementation for `geofenceschange` event.

## 1.4.1 - 2019-12-02
- [Fixed] Android bug rendering `Authorization.toJson` when no `Config.authorization` defined.

## 1.4.0 - 2019-12-02
- [Added] New `Config.authorization` option for automated authorization-token support.  If the SDK receives an HTTP response status `401 Unauthorized` and you've provided an `authorization` config, the plugin will automatically send a request to your configured `refreshUrl` to request a new token.  The SDK will take care of adding the required `Authorization` HTTP header with `Bearer accessToken`.  In the past, one would manage token-refresh by listening to the SDK's `onHttp` listener for HTTP `401`.  This can now all be managed by the SDK by providing a `Config.authorization`.
- [Added] Implemented strong encryption support via `Config.encrypt`.  When enabled, the SDK will encrypt location data in its SQLite datbase, as well as the payload in HTTP requests.  See API docs `Config.encrypt` for more information, including the configuration of encryption password.
- [Added] New JSON Web Token API for the Demo server at http://tracker.transistorsoft.com.  It's now easier than ever to configure the plugin to post to the demo server.  See API docs `Config.transistorAuthorizationToken`.  The old method using `Config.deviceParams` is now deprecated.
- [Added] New `DeviceInfo` module for providing simple device-info (`model`, `manufacturer`, `version`, `platform`).
- [Removed] The SDK no longer requires the dependency `device_info`.

## 1.3.3 - 2019-10-31
- [Added] New HTTP config `disableAutoSyncOnCellular`.  Set `true` to allow `autoSync` only when device is connected to Wifi.
- [Changed] Re-factor iOS HTTP Service to be more robust; Replace deprecated `NSURLConnection` with `NSURLSession`.

## 1.3.2 - 2019-10-24
- [Fixed] Resolve Dart analysis warnings related to `@deprecated`.

## 1.3.1 - 2019-10-23
- [Fixed] Android NPE
```
Caused by: java.lang.NullPointerException:
  at com.transistorsoft.locationmanager.service.TrackingService.b (TrackingService.java:172)
  at com.transistorsoft.locationmanager.service.TrackingService.onStartCommand (TrackingService.java:135)
```
- [Added] new `uploadLog` feature for uploading logs directly to a server.  This is an alternative to `emailLog`.
- [Changed] Migrated logging methods `getLog`, `destroyLog`, `emailLog` to new `Logger` module.  See docs for more information.  Existing log methods on `BackgroundGeolocation` are now `@deprecated`.
- [Changed] All logging methods (`getLog`, `emailLog` and `uploadLog`) now accept an optional `SQLQuery`.  Eg:
```dart
SQLQuery query = new SQLQuery(
  start: DateTime.parse('2019-10-23 09:00'),
  end: DateTime.parse('2019-10-23 19:00'),
  limit: 1000,
  order: SQLQuery.ORDER_ASC
);

String log = await Logger.getLog(query)
Logger.emailLog('foo@bar.com', query);
Logger.uploadLoad('http://your.server.com/logs', query);
```

## 1.3.0 - 2019-10-17
- [Fixed] Android: Fixed issue executing `#changePace` immediately after `#start`.
- [Fixed] Android:  Add guard against NPR in `calculateMedianAccuracy`
- [Added] Add new Geofencing methods: `#getGeofence(identifier)` and `#geofenceExists(identifier)`.
- [Fixed] iOS issue using `disableMotionActivityUpdates: false` with `useSignificantChangesOnly: true` and `reset: true`.  Plugin will accidentally ask for Motion Permission.
- [Fixed] Resolved a number of Android issues exposed by booting the app in [StrictMode](https://developer.android.com/reference/android/os/StrictMode).  This should definitely help alleviate ANR issues related to `Context.startForegroundService`.
- [Added] Android now supports `disableMotionActivityUpdates` for Android 10 which now requires run-time permission for "Physical Activity".  Setting to `true` will not ask user for this permission.  The plugin will fallback to using the "stationary geofence" triggering, like iOS.
- [Changed] Android:  Ensure all code that accesses the database is performed in background-threads, including all logging (addresses `Context.startForegroundService` ANR issue).
- [Changed] Android:  Ensure all geofence event-handling is performed in background-threads (addresses `Context.startForegroundService` ANR issue).
- [Added] Android: implement logic to handle operation without Motion API on Android 10.  v3 has always used a "stationary geofence" like iOS as a fail-safe, but this is now crucial for Android 10 which now requires run-time permission for "Physical Activity".  For those users who [Deny] this permission, Android will trigger tracking in a manner similar to iOS (ie: requiring movement of about 200 meters).  This also requires handling to detect when the device has become stationary.

## [1.2.4] - 2019-09-20
- [Fixed] flutter@1.9.1 deprecated a method `FlutterMain.findBundleAppPath(Context)`, replacing with a new signature the receives no `Context`.  Changing to the new signature breaks people using < flutter 1.9.1.  Will use old signature for now.
- [Fixed] Custom layouts were not working properly for older OS version < O.  Custom layout will use setBigContentLayout now.  The user will be able to expand the notification to reveal the custom layout.

## [1.2.3] - 2019-09-16
- [Changed] Bump background_fetch version to 0.3.0
- [Changed] Android:  move more location-handling code into background-threads to help mitigate against ANR referencing `Context.startForegroundService`
- [Changed] Android:  If BackgroundGeolocation adapter is instantiated headless and is enabled, force ActivityRecognitionService to start.
- [Added] Add `mock` to `locationTemplate` data.
- [Added] Android now adds 2 extra setup steps. (1) The plugin now hosts its own `proguard-rules.pro` which must be manually added to `app/build.gradle`.  (2)  The plugin now hosts its own custom gradle file which must also be manually `apply from` in your `app/build.gradle`.  This extra gradle file contains a simple method to strip the SDK's debug sound-effects from your release build (1.5M):

`android/app/build.gradle`

:open_file_folder: `android/app/build.gradle`:

```diff
// flutter_background_geolocation
+Project background_geolocation = project(':flutter_background_geolocation')
// 1.  Extra gradle file
+apply from: "${background_geolocation.projectDir}/background_geolocation.gradle"

android {
    .
    .
    .
    buildTypes {
        release {
            .
            .
            .
            minifyEnabled true
            // 2.  background_geolocation requires custom Proguard Rules when used with minifyEnabled
+           proguardFiles "${background_geolocation.projectDir}/proguard-rules.pro"
        }
    }
}
```

## [1.2.2] - 2019-09-05
- [Changed] Rebuild iOS `TSLocationManager.framework` with XCode 10 (previous build used XCode 11-beta6).  Replace `@available` macro with `SYSTEM_VERSION_GREATER_THAN_OR_EQUAL_TO`.
- [Fixed] iOS 13 preventSuspend was not working with iOS 13.  iOS has once again decreased the max time for UIApplication beginBackgroundTask from 180s down to 30s.
- [Fixed] Android `Geofences.extras` not being provided to `#onGeofencesChange` event (issue #110).
- [Fixed] iOS 10 provides `bool` attributes as `int` in `State`.  Check `runtimeType == int`.  Issue #111.
- [Changed] Upgrade `android-logback` dependency to `2.0.0`
- [Changed] Android: move some plugin initialization into background-threads (eg: `performLogCleanup`) to help mitigate against ANR "`Context.startForegroundService` did not then call `Service.startForeground`".

## [1.2.1] - 2019-08-22
- [Fixed] Android Initial headless events can be missed when app booted due to motion transition event.
- [Fixed] Android crash with EventBus `Subscriber already registered error`.
- [Fixed] iOS `Crash: [TSHttpService postBatch:error:] + 6335064 (TSHttpService.m:253)`

## [1.2.0] - 2019-08-17
- [Added] iOS 13 support.

## [1.1.0] - 2019-08-07
- [Fixed] Android Geofence `DWELL` transition (`notifyOnDwell: true`) not firing.
- [Fixed] iOS `logMaxDays` was hard-coded to `7`; Config option not being respected.
- [Added] Android `Q` support (API 29) with new location permission model `When In Use`.  Android now supports the config option `locationAuthorizationRequest` which was traditionally iOS-only.  Also, Android Q now requires runtime permission from user for `ACTIVITY_RECOGNITION`.
- [Changed] Another Android tweak to mitigate against error `Context.startForegroundService() did not then call Service.startForeground()`.
- [Changed] Add new Android gradle config parameter `appCompatVersion` to replace `supportLibVersion` for better AndroidX compatibility.  If `appCompatVersion` is not found, the plugin's gradle file falls back to old `supportLibVersion`.

## [1.0.12] - 2019-07-23
- [Fixed] Found a few more cases where Android callbacks are being executed in background-thread.  References issue #70.

## [1.0.11] - 2019-07-10
- [Fixed] Android issue running enabledchange event in background-thread with flutter 1.7

## [1.0.10] - 2019-06-25
- [Fixed] iOS / Android issues with odometer and `getCurrentPosition` when used with `maximumAge` constraint.  Incorrect, old location was being returned instead of latest available.
- [Fixed] Some Android methods were executing the callback in background-thread, exposed when using flutter dev channel (`#insertLocation`, `#getLocations`, `#getGeofences`, `#sync`).
- [Fixed] Add `intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)` to `DeviceSettings` request for Android 9 compatibility.
- [Changed] Tweaks to Android services code to help guard against error `Context.startForegroundService() did not then call Service.startForeground()`.
- [Fixed] iOS manual `sync` crash in simulator while executing callback when error response is returned from server.

## [1.0.9] - 2019-06-17
- [Fixed] Android bug with `getCurrentPosition` and `maximumAge`, Fixes #80.
- [Fixed] Odometer issues:  clear odometer reference location on `#stop`, `#startGeofences`.
- [Fixed] Odometer issues: Android must persist its odometer reference location since the foreground-service is no longer long-lived and the app may be terminated between motionchange events.
- [Fixed] Return `Service.START_REDELIVER_INTENT` from `HeartbeatService`.  Fixes #79 to prevent `null` Intent being delivered to `HeartbeatService`.
- [Added] Implement Android [LocationSettingsRequest](https://developer.android.com/training/location/change-location-settings#get-settings).  Determines if device settings is currently configured according to the plugin's desired-settings (eg: gps enabled, location-services enabled).  If the device settings differs, an automatic dialog will perform the required settings changes automatically when user clicks [OK].
- [Fixed] Android `triggerActivities` was not implemented refactor of `1.x`.

## [1.0.8] - 2019-06-04
- [Fixed] Android `destroyLocations` callback was being executed in background-thread.
- [Fixed] When Android geofence API receives a `GEOFENCE_NOT_AVAILABLE` error (can occur is Wifi is disabled), geofences must be re-registered.
- [Fixed] Android `Config.disableStopDetection` was not implemented.

## [1.0.7] - 2019-05-13
- [Fixed] Android issue with Firebase Adapter support not working when app is terminated.

## [1.0.6] - 2019-05-12
- [Added] New Android config `Config.scheduleUseAlarmManager` to force Android scheduler to use more precise `AlarmManager` instead of `JobScheduler`.
- [Added] Support for [background_geolocation_firebase](https://github.com/transistorsoft/flutter_background_geolocation_firebase) adapter.

## [1.0.5] - 2019-05-10
- [Changed] Rollback `android-permissions` version back to `0.1.8`.  It relies on `support-annotations@28`.  This isn't a problem if one simply upgrades their `targetSdkVersion` but the support calls aren't worth the hassle, since the latest version doesn't offer anything the plugin needs.

## [1.0.4] - 2019-05-09
- [Changed] Update docs.

## [1.0.3] - 2019-05-08
- [Fixed] Dart analysis warnings, re: initializing null values in new Notification class.

## [1.0.2] - 2019-05-08
- [Fixed] iOS: changing `pauseslocationUpdatesAutomatically` was not being applied.
- [Changed] `reset` parameter provided to `#ready` has now been default to `true`.  This causes too many support issues for people using the plugin the first time.
- [Fixed] Android threading issue where 2 distinct `SingleLocationRequest` were issued the same id.  This could result in the foreground service quickly starting/stopping until `locationTimeout` expired.
- [Fixed] Android issue where geofences could fail to query for new geofences-in-proximity after a restart.
- [Fixed] Android issues re-booting device with location-services disabled or location-authorization revoked.
- [Added] Implement support for [Custom Android Notification Layouts](/wiki/Android-Custom-Notification-Layout).
- [Fixed] Android bug where Service repeatedly stops / starts after rebooting device with plugin in *moving* state.
- [Fixed] Android scheduler bug.  When app is terminated & restarted during a scheduled ON period, tracking-service does not restart.
- [Fixed] Android headless `heartbeat` events were failing (incorrect `Context` was supplied to the event).

## [1.0.1] - 2019-04-09
- [Fixed] iOS: Incorrect return type BOOL from native method stopBackgroundTask.  Should have been int.
- [Changed] Add Geofence test panel in example Settings screen.  Allows to add a series of test-geofences along the iOS simulator Freeway Drive route.

## [1.0.0] - 2019-04-05
- [RELEASE] Release 1.0.0

## [1.0.0-rc.4] - 2019-03-31
- [Fixed] Android: Another `NullPointerException` with `Bundle#getExtras`.

## [1.0.0-rc.3] - 2019-03-29

- [Fixed] Android `NullPointerException` with `Bundle#getExtras` (#674).
- [Fixed] Android not persisting `providerchange` location when location-services re-enabled.

## [1.0.0-rc.2] - 2019-03-27

- [Fixed] An Android foreground-service is launched on first install and fails to stop.

## [1.0.0-rc.1] - 2019-03-25

### Breaking Changes

- [Changed] The license format has changed.  New `1.0.0` licenses are now available for customers in the [product dashboard](https://www.transistorsoft.com/shop/customers).

### Fixes

- [Fixed] iOS missing native `destroyLog` implementation (thanks to @joserocha3)
- [Fixed] Missing Dart implementation for `requestPermission` method (thanks to @joserocha3)
- [Fixed] Logic bugs in MotionActivity triggering between *stationary* / *moving* states.
- [Fixed] List.map Bug in Dart api `addGeofences`.

### New Features

- [Added] Android implementation for `useSignificantChangesOnly` Config option.  Will request Android locations **without the persistent foreground service**.  You will receive location updates only a few times per hour:
`useSignificantChangesOnly: true`:
![](https://dl.dropboxusercontent.com/s/wdl9e156myv5b34/useSignificantChangesOnly.png?dl=1)

`useSignificantChangesOnly: false`:
![](https://dl.dropboxusercontent.com/s/hcxby3sujqanv9q/useSignificantChangesOnly-false.png?dl=1)

- [Added] Android now implements a "stationary geofence", just like iOS.  It currently acts as a secondary triggering mechanism along with the current motion-activity API.  You will hear the "zap" sound effect when it triggers.  This also has the fortunate consequence of allowing mock-location apps (eg: Lockito) of being able to trigger tracking automatically.

- [Added] The SDK detects mock locations and skips trigging the `stopTimeout` system, improving location simulation workflow.
- [Added] Android-only Config option `geofenceModeHighAccuracy` for more control over geofence triggering responsiveness.  Runs a foreground-service during geofences-only mode (`#startGeofences`).  This will, of course, consume more power.
```dart
await BackgroundGeolocation.ready(Config
  geofenceModeHighAccuracy: true,
  desiredAccuracy: Config.DESIRED_ACCURACY_MEDIUM,
  locationUpdateInterval: 5000,
  distanceFilter: 50
));

BackgroundGeolocation.startGeofences();
```

- [Added] Android implementation of `startBackgroundTask` / `stopBackgroundTask`.  This implementation uses a foreground-service.  I've tried using Android's `JobService` but these tasks are queued by the OS and run only periodically.
```dart
  // an Android foreground-service has just launched (in addition to its persistent notification).
  int taskId = await BackgroundGeolocation.startBackgroundTask();

  // Do any work you like -- it's guaranteed to run, regardless of background/terminated.
  // Your task has exactly 30s to do work before the service auto-stops itself.

  // Execute an HTTP request to test an async operation.
  String url = "http://tracker.transistorsoft.com/devices?company_token=$_username";
  String result = await http.read(url).then((String result) {
    print("[http test] success: $result");
    // Terminate the foreground-service.
    BackgroundGeolocation.stopBackgroundTask(taskId);
  }).catchError((dynamic error) {
    print("[http test] failed: $error");
    // Always be sure to stop your tasks, just like iOS.
    BackgroundGeolocation.stopBackgroundTask(taskId);
  });
```
Logging for background-tasks looks like this (when you see an hourglass, a foreground-service is active)
```
 [BackgroundTaskManager onStartJob] ⏳ startBackgroundTask: 6
 .
 .
 .
 [BackgroundTaskManager$Task stop] ⏳ stopBackgroundTask: 6
```
- [Added] New custom Android debug sound FX.  More documentation will be added to the docs but here's a basic description from the code:
```java
    public static final String LOCATION_RECORDED        = OOOOIII;
    public static final String LOCATION_SAMPLE          = CLICK_TAP_DONE;
    public static final String LOCATION_ERROR           = DIGI_WARN;

    public static final String MOTIONCHANGE_FALSE       = MARIMBA_DROP;
    public static final String MOTIONCHANGE_TRUE        = CHIME_SHORT_CHORD_UP;
    public static final String STATIONARY_GEOFENCE_EXIT = ZAP_FAST;

    public static final String STOP_TIMER_ON            = CHIME_BELL_CONFIRM;
    public static final String STOP_TIMER_OFF           = BELL_DING_POP;

    public static final String HEARTBEAT                = PEEP_NOTE;

    public static final String GEOFENCE_ENTER           = BEEP_TRIP_UP_DRY;
    public static final String GEOFENCE_DWELL           = BEEP_TRIP_UP_ECHO;
    public static final String GEOFENCE_EXIT            = BEEP_TRIP_DRY;

    public static final String WARNING                  = DIGI_WARN;
    public static final String ERROR                    = MUSIC_TIMPANI_ERROR;
```

:warning: These debug sound FX consume about **1.4MB** in the plugin's `tslocationmanager.aar`.  These assets can easily be stripped in your `release` builds by adding the following gradle task to your `app/build.gradle` (I'm working on an automated solution within the context of the plugin's `build.gradle`; so far, no luck).  [Big thanks](https://github.com/transistorsoft/react-native-background-geolocation-android/issues/667#issuecomment-475928108) to @mikehardy.
```gradle
/**
 * Purge flutter_background_geolocation debug sounds from release build.
 */
def purgeBackgroundGeolocationDebugResources(applicationVariants) {
    applicationVariants.all { variant ->
        if (variant.buildType.name == 'release') {
            variant.mergeResources.doLast {
                delete(fileTree(dir: variant.mergeResources.outputDir, includes: ['raw_tslocationmanager*']))

            }
        }
    }
}

android {
    //Remove debug sounds from background_geolocation plugin
    purgeBackgroundGeolocationDebugResources(applicationVariants)

    compileSdkVersion rootProject.ext.compileSdkVersion
    .
    .
    .
}
```

### Removed
- [Changed] Removed Android config option `activityRecognitionInterval`.  The Android SDK now uses the more modern [ActivityTransistionClient](https://medium.com/life360-engineering/beta-testing-googles-new-activity-transition-api-c9c418d4b553) API which is a higher level wrapper for the traditional [ActivityReconitionClient](https://developers.google.com/android/reference/com/google/android/gms/location/ActivityRecognitionClient).  `AcitvityTransitionClient` does not accept a polling `interval`, thus `actiivtyRecognitionInterval` is now unused.  Also, `ActivityTransitionClient` emits similar `on_foot`, `in_vehicle` events but no longer provides a `confidence`, thus `confidence` is now reported always as `100`.  If you've been implementing your own custom triggering logic based upon `confidence`, it's now pointless.  The `ActivityTransitionClient` will open doors for new features based upon transitions between activity states.
```
╔═════════════════════════════════════════════
║ Motion Transition Result
╠═════════════════════════════════════════════
╟─ 🔴  EXIT: walking
╟─ 🎾  ENTER: still
╚═════════════════════════════════════════════
```

### Maintenance
- [Changed] Update `android-permissions` dependency to `0.1.8`.
