# Dozy mobile

The Android application hosts shared Compose Multiplatform screens and navigation.
The iOS framework exposes an embeddable controller; this repository has no Xcode host.

Open `mobile/` in Android Studio, or build it from the repository root with:

```sh
./mobile/gradlew -p mobile --no-daemon :androidApp:assembleDebug
```

The screen uses local images from `design/images` and the bundled Nunito Sans, Playfair Display, and JetBrains Mono variable fonts. Their SIL Open Font License files are included under `androidApp/src/main/res/raw/licenses`.

Shared app colors, typography, shapes, and the 8 dp spacing scale live in `shared/src/commonMain/kotlin/com/dozy/mobile/ui/theme`.

## Shared debug signing

Every debug build uses the checked-in `signing/debug.keystore`, resolved from the
mobile Gradle project root regardless of the shell's working directory. Local,
Orbit/Codex, and future CI builds therefore share one signing identity without
creating a user debug keystore or changing `ANDROID_USER_HOME` or `GRADLE_USER_HOME`.

This is a **public test key, never a production signing key**. Its alias is
`androiddebugkey`; both the store and key passwords are `android`. Keep this file
stable: regenerating it changes the certificate. Release signing is unchanged;
production keys and passwords must stay outside Git and use CI secrets when
release distribution is introduced.

From the repository root, run tests and build the APK:

```sh
bash test-all
./mobile/gradlew -p mobile --no-daemon :androidApp:assembleDebug
```

The APK is `mobile/androidApp/build/outputs/apk/debug/androidApp-debug.apk`. Inspect the key and
APK certificates with the JDK's `keytool` and Android SDK's `apksigner` (adjust
the SDK path/build-tools version for your installation):

```sh
keytool -list -v -keystore mobile/signing/debug.keystore -alias androiddebugkey -storepass android
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs mobile/androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Both SHA-256 fingerprints must match (ignoring colons and letter case):
`1C:90:8D:4E:64:86:DB:C3:68:F7:56:4B:57:6D:B4:1B:DA:CA:17:D7:CB:79:75:B6:39:F1:A5:67:D5:40:37:96`.
A fresh checkout needs only the normal JDK/Android SDK setup; no existing user
debug keystore is needed.

A future Firebase App Distribution APK job should check out this file, run the
same `:androidApp:assembleDebug` task, and distribute the resulting debug APK. It should
use this existing debug signing configuration without generating or substituting
a key. No deployment workflow or Firebase distribution is configured here.

Updating an installed app also requires the same application ID (currently
`com.dozy.mobile`) and an appropriate `versionCode` (increment it for distributed
updates). An APK already installed with a different signing key may require a
one-time uninstall before installing this build; uninstalling removes its local data.

## KMP source ownership and validation

Versions are pinned in `gradle/libs.versions.toml`. Builds use JDK 21, Gradle
8.14.3 and AGP 8.13.2; Android emits JVM 17 bytecode (minSdk 26,
compileSdk 36, targetSdk 35). Preserve inherited `GRADLE_OPTS` and use
`--no-daemon` in task clones.

- `:shared/commonMain`: existing character, place and story domain models,
  validated inputs, errors, repository contracts and use cases, plus ApiConfig.
  Real repositories, DTOs, mapping, Ktor APIs, Room DAOs/entities/database and data
  Koin modules also live here. Repositories directly use DAOs and APIs.
  Packages and constructors are preserved. IDs remain unchanged. ID generators
  and StoryCompletionNotifier are injected contracts with Android implementations
  in `:androidApp`; iOS uses an explicitly unsupported notifier returning false.
- `:foundation/commonMain`: cancellation-safe runCatchingSuspend, Compose theme/spacing,
  MVI, UiText with Compose StringResource and resolver, and typed JSON state persistence.
  Lifecycle 2.10.0 and SavedState 1.4.0 provide supported multiplatform APIs.
- `:shared/androidMain`: the database builder keeps Android's existing `dozy.db`
  path. `:shared/iosMain`: Documents-directory Room builder and Darwin engine DI.
  Both platforms use bundled SQLite, generated Room constructors, and the same
  HTTP JSON configuration and 5000 ms request timeout. Koin closes the singleton
  database/client, and the client closes its owned engine.
- `:shared/commonMain`: all feature ViewModels, state, actions/effects, presentation
  mapping and feature Koin modules. `composeResources` owns screen strings/plurals,
  artwork and variable fonts; exported accessors use `com.dozy.mobile.resources`.
  Shared screens resolve these resources directly without duplicating the catalog.
- `:shared/commonMain`: all existing feature screens/components, Dozy theme and
  NavHost/NavController navigation (JetBrains Navigation Compose 2.9.2).
  Tab owners, saved scroll state, form drafts, return paths and reader settings
  retain the existing implementation. Route values are percent-encoded from UTF-8.
  Common insets, keyboard padding and back handlers adapt to the host.
- `:androidApp`: Application/Activity/manifest, ID generators,
  WorkManager, notification delivery, permission launcher and signing. MainActivity
  hosts `DozyApp`, forwards notification story IDs and passes narrow notification
  callbacks/capabilities. Scheduling and worker reconciliation remain Android-only.
- Remote avatars, place thumbnails and covers use Coil 3.3.0 with
  `coil-network-ktor3` and the injected Ktor 3.6.0 client/platform engine.
  Loading/errors retain the face placeholder and accessibility description;
  Unsupported URL schemes never reach the network. The image loader is registered by `imageModule` and
  receives a platform `PlatformContext`.
- Room creates `dozy.db` with the current schema. If an older development build
  left an incompatible database, clear the app's local data before running
  the new build. KSP generates the Room classes for Android and iOS.
- The future iOS host calls `initializeDozy(config, places, requestKeys)` once,
  then embeds `DozyViewController()` from `DozyShared`. The backend assigns new
  character and place IDs. Supply the localized bundled place catalog, story
  request-key generator, and API configuration at this boundary.
  Shared Navigation supplies route-scoped SavedStateHandles and ViewModel owners.
  StatePersistence retains its STATE key/JSON format; iOS has no cross-relaunch
  restoration guarantee. Do not register a global empty SavedStateHandle.
  iOS intentionally hides notification opt-in and background-delivery promises.
  Foreground refresh, retry and navigation work through the same shared use cases;
  UnsupportedStoryCompletionNotifier returns false. iOS has no background scheduler or push delivery.
  The host owns Koin startup/shutdown; do not initialize the global graph twice.
- `commonTest` in shared/foundation: portable domain/validation/coroutine tests.
  Repository, mapping, MockEngine, pure ViewModel/MVI and feature-graph
  lifetime/argument tests also run from commonTest.
  Shared `commonTest/kotlin/fixtures` is also a test source directory of `:androidApp`,
  so Android tests reuse domain and DAO fakes. Room reopen and
  mixed data/presentation integration tests remain Android-hosted;
  foundation SavedStateHandle tests remain in `androidHostTest`. Mixed form/reader
  recreation tests stay Android-hosted and reuse common fixtures.
  SharedResourcesTest checks Android loading, formatting, plurals and XML escapes.

From the repository root:

```sh
bash test-all
./mobile/gradlew -p mobile --no-daemon ktlintFormat
./mobile/gradlew -p mobile --no-daemon :androidApp:assembleDebug :androidApp:assembleRelease
./mobile/gradlew -p mobile --no-daemon :foundation:compileAndroidMain :shared:compileAndroidMain
./mobile/gradlew -p mobile --no-daemon :foundation:compileKotlinIosArm64 :foundation:compileKotlinIosSimulatorArm64 :shared:compileKotlinIosArm64 :shared:compileKotlinIosSimulatorArm64
./mobile/gradlew -p mobile --no-daemon :foundation:compileTestKotlinIosArm64 :foundation:compileTestKotlinIosSimulatorArm64 :shared:compileTestKotlinIosArm64 :shared:compileTestKotlinIosSimulatorArm64
./mobile/gradlew -p mobile --no-daemon :shared:linkDebugFrameworkIosArm64 :shared:linkDebugFrameworkIosSimulatorArm64
```

`test-all` runs backend tests, all app unit-test variants, and the foundation/shared
Android host tests (including common tests). For mobile only, use
`:androidApp:test :foundation:testAndroidHostTest :shared:testAndroidHostTest`.
Native compilation requires macOS with full Xcode 26.0 and its iOS SDK selected
through xcode-select, plus Kotlin/Native toolchain download access. Both libraries
set iOS deployment target 15.0. Shared publishes a static `DozyShared` framework;
there is no Xcode host, signing or simulator launch. The iOS controller factory
is compiled into the framework without building or running an iOS application.

## Characters API1

Character CRUD uses the shared `CharactersClients` container with persisted
owner IDentity. Saves/edits and deletion tombstones are durable before HTTP;
foreground sync retries pending mutations and refresh replaces only synced collection data.
Android generates avatars through API2. The backend returns a sample PNG and
validates character references against the shared owned asset registry.
Android loads places from the API and caches the catalogue and its thumbnail URLs
in Room.
See [CHARACTER_DATA.md](CHARACTER_DATA.md) for wire and synchronization semantics.

## Local fake story generation

API3/API5 integrate story submission, durable retry/progress, completion and immutable reading
through the shared SDK. See the [local Android demo](../README.md#local-android-demo) for the backend setup.
On Android and iOS, foreground sync restores pending character and place mutations
and story jobs from Room. It schedules each entry independently, shares a limit of
three concurrent sync requests, and persists the next attempt time and server
failure count. Connection failures are retried without consuming the server retry
budget. The Android WorkManager scheduler uses the same story retry state and
continues to deliver local completion notifications. Library refresh applies story summary changes and saves the new revision in a single Room transaction. The reader loads full story content on demand. Failed-job retry uses the shared SDK. See [the story contract](STORY_GENERATION_API.md).

Run the `debug` variant in Android Studio or build it with
`./mobile/gradlew -p mobile --no-daemon :androidApp:assembleDebug`. Debug uses
`http://10.0.2.2:8080` as its API base URL. Release uses the `dozy.apiBaseUrl`
Gradle property and requires HTTPS.

API2 uses shared `CharacterAvatarsClients` and repository polling. See [character data](CHARACTER_DATA.md) and the root README for local development URLs and debug build configuration.

## Navigation and screen bindings

Foundation provides `Screen.Content()` and a typed `Navigator<Command>` queue.
Dozy registers concrete route entries and one `AppNavigator` in `navigationModule`.
`DozyApp` injects `AppScreens`, registers their Content methods with NavHost, and
runs the single navigation command collector. `NavigationHandler` owns routes,
back-stack changes and navigation results. The nested tab host owns tab selection;
it does not consume the application navigator.

Feature ViewModels receive AppNavigator through their constructors and emit
feature-specific Destination values from viewModelScope. They do not hold a
NavController or emit navigation through MVI effects. The latter remain available
for other transient UI events. Route entries resolve ViewModels in Content, where
the current back-stack owner supplies lifecycle and SavedStateHandle. Login uses
the existing host-owned ViewModel shared across its four screens.

New character and selected place results return to the story draft through its
SavedStateHandle and are cleared after consumption. Notification entry continues
to open Home and the requested reader. This in-memory navigator has one consumer
per application host; independent hosts must receive independent navigators.

## HTTP diagnostics

Use `DozyLog.d("MyTag") { "Message" }` from shared or platform code. The logger
also supports `i`, `w`, and `e`. Android uses the given tag in Logcat. The global
`-Pdozy.logging=false` switch disables all app logging, including HTTP diagnostics.
App logging defaults to on in Android debug and off in release. An iOS host can
control it with the `loggingEnabled` argument to `initializeDozy`.

Android debug builds log HTTP attempts by default. Release builds and the shared
`ApiConfig` default to off. Use `-Pdozy.httpLogging=false` to disable logging in a
debug build or `-Pdozy.httpLogging=true` to enable it explicitly for a diagnostic
build. iOS hosts can opt in with `ApiConfig(httpLoggingEnabled = true, ...)`.

Filter Android Logcat for the `DozyHttp` tag (`adb logcat -s DozyHttp:D`). Each attempt logs the method, URL without
query parameters, whether an authorization header is present, response status,
and elapsed time. Match requests and responses by the UUID in brackets. The client sends it as
`X-Request-ID` on every attempt, including when logging is disabled. Header
values and cookies are excluded. JSON bodies use the same ID. Auth request
bodies are omitted, credential fields are redacted, and binary or oversized
bodies are skipped. Lines starting with `auth` explain the refresh
decision and whether the client will retry the original request.
