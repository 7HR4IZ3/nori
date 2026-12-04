# Getting started

## Requirements

| Tool | Version | Notes |
|---|---|---|
| JDK | **21** | The system default may be newer; Gradle needs 21. |
| Android SDK | compile/target SDK 36, min SDK 26 | Set `sdk.dir` in `local.properties` (Android Studio does this). |
| Gradle | 8.14.3 | Provided by the wrapper (`./gradlew`). |
| Xcode | recent, iOS 16+ deployment target | iOS only. |
| [XcodeGen](https://github.com/yonaskolb/XcodeGen) | any recent | iOS only. The `.xcodeproj` is generated and git-ignored. |

Toolchain versions are pinned in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) (Kotlin 2.2.20, Compose Multiplatform 1.9.0, Ktor 3.2.3, Coil 3.3, Koin 4.1, AGP 8.11.1).

If your default JDK isn't 21:

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"   # macOS
```

## Android

```bash
./gradlew :androidApp:assembleDebug     # build an APK
./gradlew :androidApp:installDebug      # build and install on a connected device/emulator
```

The debug APK is written to `androidApp/build/outputs/apk/debug/`. Release builds have minification off for now.

## iOS

The Xcode project is described by [`iosApp/project.yml`](../iosApp/project.yml) and generated on demand.

```bash
cd iosApp
xcodegen generate
open iosApp.xcodeproj
```

Before running on a device:

1. In `project.yml`, change `DEVELOPMENT_TEAM` to your own team id, and `PRODUCT_BUNDLE_IDENTIFIER` if you need a unique id.
2. Pick your device or a simulator and press Run in Xcode.

The project has a pre-build script that runs `./gradlew :shared:embedAndSignAppleFrameworkForXcode`, which builds the Kotlin `Shared` framework and links it. It selects JDK 21 on its own.

**Free Personal Team limits:** no App Groups, so iOS home-screen widgets can't be built. Provisioning profiles expire after 7 days.

## Tests

```bash
./gradlew :shared:testDebugUnitTest        # JVM/Android unit tests
./gradlew :shared:iosSimulatorArm64Test    # same tests on the iOS simulator target (Apple silicon Mac)
```

The 68 tests cover the API client, the reader's spread layout and fold geometry, image-size headers, the MANGA Plus and WEBTOON parsers, aggregator fan-out and failure isolation, and AniList matching. Network access is mocked with Ktor's `MockEngine`, so the suite runs offline.

## Troubleshooting

| Symptom | Fix |
|---|---|
| Gradle fails with an odd class-version or "Unsupported class file" error | You're on the wrong JDK. Point `JAVA_HOME` at JDK 21. |
| `SDK location not found` | Create `local.properties` with `sdk.dir=/path/to/Android/sdk`. |
| iOS build can't find the `Shared` framework | Build via Xcode (the pre-build script produces it), or run `./gradlew :shared:embedAndSignAppleFrameworkForXcode` with Xcode's environment variables. |
| Xcode project missing | It's generated. Run `xcodegen generate` in `iosApp/`. |
| A source shows "Offline" in **You → Sources** | Sources are unofficial or rate-limited. Use **Check now**, and see [Sources](sources.md#source-health-and-fallback). |
