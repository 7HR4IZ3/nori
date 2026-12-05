# Reader

## Modes

| Mode | Behaviour |
|---|---|
| **Scroll** | Continuous vertical strip. Best for webtoons. |
| **Swipe** | Paged, horizontal swipe. |
| **Flip** | Paper page-turn with corner curls (top and bottom corners), a straight crease from the middle, and hold-midway. Only offered when the pages fit the screen. |

## Layout options

- 1 or 2 pages at a time, side by side or stacked.
- Cover alone or paired with the next page.
- Left-to-right or right-to-left.
- Zoom, brightness, trim-margin sliders.
- Tap-to-turn zones: **Thirds**, **Edges** or **Off**. On Android, volume keys turn pages.
- Auto-hiding controls.

Mode, direction and spread choices are stored **per title** (`TitlePrefsStore`).

## Continuous, merged and automatic reading

- **Continuous** appends the next chapter's pages after the last page, so there is no chapter-end screen. It works in every mode (the reader keeps a list of segments, one per chapter).
- **Merge chapters** (on by default) folds chapters numbered 21, 21.1, 21.5... into one entry with a small note of the parts, and reads them as one run.
- **Auto-read** has a play button in the bottom bar and a speed slider in the options. Scroll mode glides at a steady speed, Swipe turns pages on a timer, and Flip uses the slower paper turn. Dragging the strip stops it in Scroll mode, and the screen stays awake while it runs.
- **Reader tint**: Paper, Sepia, Gray, Dim or System. System is paper by day and dim when the app is dark.
- **Download ahead** and **delete after reading** (in You) act as you read; imported files are never deleted that way.

From chapter selection you can mark chapters read, unread, or "read up to here".

## How pages are laid out

The spread and pairing model is a pure function in [`ReaderLayout.kt`](../shared/src/commonMain/kotlin/app/thraize/nori/feature/reader/ReaderLayout.kt) (tested in `ReaderLayoutTest` and `PageContextTest`). It takes page sizes and the user's options and returns the spreads to draw. Page sizes come from image headers (`ImageSizes.kt`), so layout doesn't wait for full decodes.

## The paper fold

[`PaperFold.kt`](../shared/src/commonMain/kotlin/app/thraize/nori/feature/reader/PaperFold.kt) holds the fold geometry: where the crease sits, how the curled flap is clipped and mirrored, and the shadow. The maths is separated from drawing and covered by `FoldGeometryTest`.

## Very tall pages

GPUs cap texture size, so pages taller than about 8000 px are not shrunk. They are shown in 4096 px bands decoded from the file (`TileDecoding`: Android `BitmapRegionDecoder`, iOS Skia). The band maths is unit-tested (`TileMathTest`). **Band decoding is not yet tested on a real device.**

## Page loading

```
ChapterSession   resolves the page list for a chapter (any source)
PageFetcher      downloads each page to a file, retries, reports to MD@Home where required
ReaderCache      temporary pages (OS may clear)
saved chapters   permanent folder under downloads/<mangaId>/
```

If a page fails, the fetcher refreshes the source's page URL and retries. If the whole chapter fails, the reader offers the same chapter on another source.
