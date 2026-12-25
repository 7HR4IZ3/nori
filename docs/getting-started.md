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

## Windows and Linux

The desktop app is a Compose window (`desktopApp`) around the same `:shared` module, run by its own small Java runtime. People who use it don't need Java.

```bash
./gradlew :desktopApp:run     # run it on this computer (works on a Mac too, for development)
```

Set `NORI_HOME=/some/folder` to try it with a separate, empty profile.

**Portable builds, from any system:**

```bash
tools/desktop/package-portable.sh windows-x64    # desktopApp/build/dist/Nori-<version>-windows-x64.zip
tools/desktop/package-portable.sh linux-x64      # desktopApp/build/dist/Nori-<version>-linux-x64.tar.gz
```

The first run of each downloads that system's JDK (about 200 MB, checked against a pinned hash) to take the runtime and launcher from. With Node.js installed, `Nori.exe` also gets its icon.

- **Windows:** unpack the zip and start `Nori.exe`. It isn't signed, so SmartScreen warns the first time: **More info → Run anyway**.
- **Linux:** unpack and start `bin/Nori`. `./add-to-menu.sh` adds it to the applications menu. A build made on Linux opens in about half the time from the second start on: it keeps the classes it loaded in `lib/app/nori.jsa`. Without write access to that folder it just starts at the normal speed.

**Installers** can only be built on the system they are for:

```bash
./gradlew :desktopApp:packageDistributionForCurrentOS    # .msi on Windows, .deb and .rpm on Linux
```

To try a change you do not need a package: `./gradlew :desktopApp:createDistributable` makes the same program unpacked. For a local `.rpm`, put `XDG_CONFIG_HOME="$PWD/tools/desktop"` before the command to use much faster compression (rpm 6 and later; leave it out for packages you give to others).

They are written to `desktopApp/build/compose/binaries/main/`. Linux needs `fakeroot` and `rpm`. Point `JAVA_HOME` at a [Temurin](https://adoptium.net) JDK 21 there: the installer carries parts of the JDK it is built with, and one from a rolling distribution (Arch, CachyOS) makes an installer that won't start on older systems. Gradle doesn't notice when you switch JDK, so delete `desktopApp/build/compose` first. Without those machines, run the **Desktop installers** workflow on GitHub (`.github/workflows/desktop.yml`, started by hand); the files are attached to the run.

The version is set in `desktopApp/build.gradle.kts`. Raise it for every release, or Windows won't replace the installed one.

## Tests

```bash
./gradlew :shared:testDebugUnitTest        # JVM/Android unit tests
./gradlew :shared:desktopTest              # same tests on the desktop target, plus its own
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
