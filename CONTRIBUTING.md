# Contributing to Nori

Thanks for helping. This is a small project, so the process is light.

## Setup

Follow [docs/getting-started.md](docs/getting-started.md). You need JDK 21, the Android SDK, and (for iOS) Xcode and XcodeGen.

## Workflow

1. Branch from `main`: `git switch -c feature/short-name`.
2. Make a focused change. Don't mix refactors with behaviour changes.
3. Run the tests: `./gradlew :shared:testDebugUnitTest`, and `./gradlew :shared:desktopTest` if you touched anything the desktop app uses.
4. Open a pull request describing what changed and why. For UI changes, include screenshots from Android and, if you can, iOS.

## Code guidelines

- Kotlin official style (`kotlin.code.style=official`).
- Put code in `commonMain` unless it truly needs a platform API. Use `expect`/`actual` or a Koin-provided interface for the rest.
- Keep parsers and layout maths **pure** and unit-tested. Add a test with every parser or layout change, using saved responses and Ktor `MockEngine`, never live network calls.
- UI follows the existing design language: icon-first, minimal text, hairline borders, muted pastels, serif display type. Reuse components from `core/ui/components` and tokens from `core/ui/theme`.
- A source must never break the others. Fail soft, with timeouts, and don't let exceptions escape the source boundary.

## Adding a source

See [docs/sources.md](docs/sources.md#adding-a-source). Sources must:

- read only what an anonymous visitor can read, with no paywall, DRM or login circumvention,
- send an honest `User-Agent` and stay under conservative rate limits,
- credit the source in the app where its terms ask for it.

Don't propose sources that mainly serve unlicensed copies of licensed work.

## Reporting issues

Include the platform and OS version, the app version, which source was involved, and steps to reproduce. For a source that stopped working, say what the error shows in **You → Sources**.
