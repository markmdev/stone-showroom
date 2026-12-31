# Stone Showroom

A kitchen buyer can slide the grain on the upright end of a life-size counter until a vein meets the stone on top. The fabricator gets a dated PDF showing both cuts on the original slab photograph.

Built for the PICO Space Program with Kotlin and PICO Spatial SDK 6.3.4. The desk runs in Shared Space. The island opens in a Mixed Stage with a second view of the slab beside it. One dynamic mesh shares a photo across the two faces. Pulling the end changes its texture coordinates while the cabinet, top and viewpoint stay fixed.

## Try one appointment

1. Open the sample and choose **View at full size**. A 2600 mm top and a 900 mm drop need 3510 mm in one row with a 10 mm gap. The 3200 × 1590 mm stock forces the second piece into another row.
2. Look down at the outside corner. In eye-and-hand mode, pinch the upright marble face and slide diagonally. Watch where the dark line crosses the joint. The dashed end outline moves on the board. Tap the photo to enlarge it.
3. **Save**, move again, then hold **Compare**. Release to see the trial. Choose **Done** and discard the change to keep the first cut, or save the new one.
4. Back at the desk, choose **Export PDF**, select a destination in the system picker and open the result. Reopen **Saved jobs** after relaunch to identify an appointment by ID and thumbnail.

For your own job, choose a face-up JPEG or PNG rectified and trimmed to the measured usable rectangle. Enter a slab ID, stock dimensions, top length, common depth, outside drop and shop gap. Drag either outline or type its upper-left X and Y. Both front edges face up in the plan. The top's right edge meets the end's left edge. New photos and changed measurements create separate jobs on save.

## Build, test and install

Use JDK 21, the Android SDK with platform 35, build tools 35.0.0 and platform tools, and a PICO OS 6 target (arm64-v8a headset or Mac emulator, or x86_64 Windows emulator). Set ANDROID_HOME to the SDK directory. The checked-in Gradle wrapper resolves the PICO BOM from the configured Volcengine repository. The first build needs network access.

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
./gradlew --stop
```

With a [PICO Emulator](https://developer.picoxr.com/document/spatial-toolkit/install-pico-emulator/) running, use [PICO CLI](https://developer.picoxr.com/document/pico-cli/quickstart-spatial/) 1.0.1. The development emulator was 6.3.1. Check that the only connected target is the intended emulator.

```sh
pico-cli emulator status
pico-cli app install app/build/outputs/apk/debug/app-debug.apk
pico-cli emulator input mode eye_hand
pico-cli app launch dev.nowotarski.stoneshowroom
```

The JVM tests exercise generated layouts, placement limits, exact decimal conversions, comparison, independent jobs, record migration and interrupted saves. CI builds the APK and runs those tests. Check rendering and file handoff separately in the emulator. To inspect an exported sheet, copy it from the chosen location and run these Poppler commands with its filename.

```sh
pdfinfo layout.pdf
pdftotext -layout layout.pdf -
pdftoppm -r 300 -png -singlefile layout.pdf sheet
```

## Agentic workflow

Codex used PICO CLI to drive eye-and-hand gestures, inspect actual emulator frames and check the exported document against the saved measurements. The first seven JVM tests passed while an asymmetric test chart still showed inverted rows and a yellow cast. In [ff2bf84 → af8d17d](https://github.com/markmdev/stone-showroom/compare/ff2bf84...af8d17d), Codex flipped the bitmap V coordinate and supplied white vertex colors. Replaying the same chart put TOP and END on their intended faces. A separate imported photograph then survived a drag, save, process restart and PDF export. All eight cut edges in that sheet measured within half a pixel of their expected positions at 300 dpi.

The buyer chooses the match by eye. The app uses no inference service. Private image copies and saved jobs stay on the device. Only the PDF goes to a destination you select.

## Measurement and scope

The layout uses decimal millimetres and exactly 25.4 mm per inch. Inch display values are rounded. The sheet includes the canonical millimetres. Clearance is the shortest distance between the rectangles, including diagonal corner gaps. The shop must verify the physical template, stock and machining allowances before cutting. Emulator checks cannot establish headset comfort or physical tracking precision.

The source code is [MIT licensed](LICENSE). The illustrative sample is a rotated crop of [PxHere 1062793](https://pxhere.com/en/photo/1062793), released under [CC0](https://creativecommons.org/publicdomain/zero/1.0/). The example dimensions are illustrative. The PDF uses unmodified [Noto Sans](https://github.com/notofonts/noto-fonts/tree/main/hinted/ttf/NotoSans) Regular and Bold under the [SIL Open Font License 1.1](app/src/main/assets/fonts/OFL.txt).
