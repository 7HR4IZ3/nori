# Reader

## Modes

| Mode | Behaviour |
|---|---|
| **Scroll** | Vertical strip. Best for webtoons. **Seamless** (on by default) lets pages flow into one another and scroll freely. Turned off, each page sits apart with a gap and a swipe settles the next page in the middle of the screen, one page per swipe; tapping the page above or below brings it to the middle too. Pages taller than the screen scroll freely, and webtoon mode is always seamless. |
| **Swipe** | Paged, horizontal swipe. |
| **Flip** | Paper page-turn with corner curls (top and bottom corners), a straight crease from the middle, and hold-midway. Only offered when the pages fit the screen. |
| **Panels** | Pages turn like Swipe, one at a time, and each is read panel by panel: the camera glides from panel to panel with the rest of the page veiled. See [Panels mode](#panels-mode). |

## Layout options

- 1 or 2 pages at a time, side by side or stacked.
- Cover alone or paired with the next page.
- Left-to-right or right-to-left.
- Zoom, brightness, trim-margin sliders.
- Tap-to-turn zones: **Thirds**, **Edges** or **Off**. On Android, volume keys turn pages.
- Auto-hiding controls.

### Keyboard and mouse

On Windows and Linux:

| Key | What it does |
|---|---|
| Left / Right | Turn the page (or step a panel) in the direction the arrow points, whichever way the title reads |
| Page Down, Space / Page Up, Shift+Space | A screen down or up in Scroll; next or previous in the other modes |
| Down / Up | Scroll a little; next or previous in the other modes |
| Esc, Alt+Left, the mouse's Back button | Back |
| Home / End | First or last page of the chapter |
| +, −, 0 (with or without Ctrl) | Zoom in, zoom out, back to normal |
| Mouse wheel | Scroll; turns the page in the other modes |
| Two fingers sideways on a touchpad | Moves a zoomed page; never goes back |
| Ctrl+wheel | Zoom at the mouse |
| F, F11 | Full screen; Esc leaves it |
| Ctrl+K, Ctrl+F, / | Search |
| Ctrl+1 to Ctrl+6 | The pages in the sidebar, top to bottom |
| Ctrl+, | You (settings) |
| Ctrl+O | Import a CBZ, ZIP or PDF. Dropping files on the window does the same |
| Right click | The menu of a title or a chapter |
| F5, Ctrl+R | Reload the screen (Home, Explore, Updates, a title or a browse page) |

The same list is in the app under **You → Keyboard & mouse**. In the reader the controls appear when the mouse nears the top or bottom edge of the window.

There is no pull to the next chapter with a keyboard: one more press at the end of a chapter opens the next one (Space, Page Down or Down in Scroll).

A computer window is as wide as a phone on its side, but pages are shown whole there instead of filling the width (`LocalDesktop`). Scroll keeps its strip to a readable column in the middle. Only a real webtoon strip, more than about 2.4 times as tall as wide, scrolls inside Swipe and Panels.

### Options: defaults and per-title

The reader's options popup is capped at about half the screen and has three tabs: **Layout** (mode: Scroll, Swipe, Flip or Panels; direction; seamless (Scroll only); pages per view (not in Panels), arrangement, first page, tap zones, wide pages, webtoon mode), **Look** (theme, brightness, trim) and **Behavior** (auto-read speed, continuous, auto-next, reduce motion, volume keys). **Wide pages alone** is only offered with two pages per view, where it gives a two-page scan a view of its own instead of pairing it with a neighbour.

- **You → Reading** holds the **defaults**. They apply to every title that has no choices of its own.
- Changing an option **in the reader** stores it for **that title only** (`TitlePrefsStore`, `title-prefs.json`). Only the options you actually changed are stored, so the rest of the title keeps following the defaults, including when you change them later.
- Reduce motion and volume keys describe the device rather than the title, so they stay global even when changed from the reader.
- A title read incognito (Noir mode) keeps its choices in memory only; they are not written to disk.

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

### Panels mode

**Panels** is a reading mode of its own (next to Scroll, Swipe and Flip, remembered per title like the others). Pages turn like Swipe, one page per view, and each page is read one panel at a time:

- A page opens straight on its first panel: the camera frames it, zoomed to fit with a little room around it and always centred on the screen (even a panel at the very top or bottom of the page), and veils the rest of the page. Steps move panel to panel in reading order; the step after the last panel turns the page and lands on the next page's first panel (its panels are found in advance).
- Stepping back goes panel by panel, then to the previous page's last panel. Past the chapter's last panel, the next chapter opens.
- Tap the right or left third of the screen (mirrored for right-to-left), or swipe, to step. A tap in the middle shows the controls. The bottom bar's arrows, volume keys and auto-read step through panels too. Pinching still zooms freely; the next step frames the panel again.
- Pages where no panels are found (splash pages, title pages) are simply shown whole, and a strip much taller than the screen isn't guided.

The camera moves the point at the middle of the screen and the share of the page in view evenly, so it travels in a straight line between panels instead of zooming out and back in.

### Finding panels

Panels are found on the device by a small trained detector.

- **Android** runs **ShadowB**, a YOLO26-small segmentation model, as an int8 TFLite build with LiteRT (`shared/src/androidMain/resources/app/thraize/nori/models/panel_detector.tflite`, 11 MB). It looks at the page letterboxed to 1024 x 1024 on grey. The app reads only its box output (`YoloHead` in `PanelModel.kt`: boxes scoring 0.25 or more, then non-maximum suppression at IoU 0.7); the masks added nothing for rectangular panels. On the 16 pages of chapter 362 hand-annotated for tuning it finds about 87% of panels with about 89% of its boxes right (IoU 0.6), at roughly 0.6 s per page on a laptop CPU (not yet timed on a phone). Every page is analysed once per session and in advance of reading.
- **iOS** still runs the earlier 640 px model, YOLO26-nano fine-tuned on Manga109-s ([leoxs22/manga-panel-detector-yolo26n](https://huggingface.co/leoxs22/manga-panel-detector-yolo26n)), as a Core ML conversion (`iosApp/iosApp/PanelDetector.mlpackage`, 4.8 MB, compiled by Xcode). Moving it to ShadowB means a new Core ML export (image input, different output layout); it isn't done.

The model's side and score threshold are per platform (`MODEL_SIZE`, `MODEL_MIN_SCORE`); everything after the raw boxes is shared (`PanelDetections`): boxes below the threshold and specks are dropped, duplicate proposals merged, a box that is just a slice of a bigger panel folded into it, and the rest put in reading order (rows top to bottom, then columns, right to left for manga). A single box covering most of the page means a splash page: nothing to guide through. Each page is analysed once per session (`PanelCache`).

- **Spreads.** A page much wider than tall is two pages: it is also run through the model one half at a time (its panels are bigger to the model that way), the proposals are merged, and each page's panels are read in turn (the right page first for manga).
- **Slanted panels.** The model's boxes are upright rectangles, so panels divided by a slanted gutter come out as boxes that take slices of each other. `PanelShapes` looks for the gutter around the shared edge of each pair of neighbouring boxes: a straight line (up to a steep slant) that is uniformly paper or uniformly black, stays near that edge, and has panel content right at both sides (so a blank stretch inside a panel never counts). Both boxes are cut along it, and the camera and veil follow the real, slanted shape. Boxes that already meet at a level gutter are left alone.

- **Windows and Linux** have no model yet and always use the fallback below.

If the model can't run, the older gutter-based `PanelFinder` (recursive cuts along the page's gutters) is used instead; it handles bordered pages but not borderless art.

**Licence.** Both models derive from Ultralytics YOLO26 weights, which are AGPL-3.0 (the ShadowB checkpoint says so in its own metadata, even though its model card was read as MIT). The nano model was trained on Manga109-s, whose terms are for non-commercial use; ShadowB's training data is a custom set whose terms are not documented. Fine for a personal build; check all of it before distributing the app.

`PanelDetectionsTest` checks the shared cleanup against real outputs of the earlier 640 px model's two builds on four pages, and the raw-head decode on a small synthetic head; `PanelShapesTest` covers slanted gutters, level gutters, blank stretches and spread order.
