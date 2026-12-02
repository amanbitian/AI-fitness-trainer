# Fitness AI performance audit and roadmap

## Scope

The audit uses the Pixel 10a Android emulator and the Fitness AI 0.4.5 debug builds. The emulator has camera support, but it has no paired Samsung wearable. UI tests use a separate app package for sample workouts and meals. Automated storage tests use temporary databases. The archive benchmark uses 600 synthetic workouts with 3,000 sets, including effort notes on half of the sessions. The paired benchmark runs five times per build after warm-up.

The app presents a synchronized analyzed camera frame and its pose overlay. It analyzes the latest available frame and reduces sampling during rest or severe thermal throttling. The shared Food classifier is kept open between scans while the Food tab is active. The ARM64 package includes local pose, food classification, barcode and label OCR models.

## Changes in 0.4.5

- Workout export reads one joined SQLite snapshot. It releases the database transaction before serializing the export. The existing JSON version and session/set fields still apply.
- Circuits that end without logging any sets no longer produce empty entries in the exported history. Explicit discomfort or exertion notes retain their export path.
- The visible rest countdown updates when the displayed second changes. Outside a workout or circuit step, the timer pauses its UI updates.

## Measurements

| Check | Result |
| --- | --- |
| Archive export to compact JSON in memory | Median fell from 93.9 ms to 20.3 ms for 600 synthetic workouts and 3,000 sets. |
| Grouped workout history query | Median was about 1.6 ms on the same archive. |
| App launch after force-stop | Median was 1.28 s on 0.4.4 and 1.47 s on 0.4.5 in two sets of five emulator launches. Physical-device runs are needed to check the difference. |
| Home memory | One emulator snapshot was about 80 MiB PSS on both builds. |
| Food classification | First run 329 ms, five repeats 8–11 ms on one synthetic image. The measurement excludes photo capture and decoding. |
| Live squat replay | One 60-frame window processed about 9.7 frames per second. Analyzer work was 26 ms p50 and 132 ms p95. Camera-mode memory was about 193 MiB PSS in one snapshot. |
| Debug APK size | 91.1 MiB ARM64 and 167.6 MiB universal. The packaged food model, native recognition libraries and debug code account for much of the size. |

The isolated UI copy saved a manual workout, showed the running rest countdown, opened the resulting history card, generated a plan, advanced a circuit and skipped rest. It saved a workout export through Android's file picker and the JSON contained both test sessions. A Sambar entry survived a force-stop. The exercise animation and Samsung Health connection screen opened. Recorded video fed into the emulator camera produced an automatically counted squat. The live flow logged it, skipped rest, and showed camera measurements in the saved workout. The Android suite ran in airplane mode and covered the archive migration and export, barcode and OCR image decoding, buffer handling, and Health Connect import logic with test data. The unit suite had 31 passing tests. The Android suite had 10 passing tests. Android lint completed.

## Remaining device checks

Repeat the benchmarks on physical Android phones. Measure startup, recent-frame delivery, long camera sessions, battery use, thermal behavior, and cold versus repeated scans. Use independently marked repetitions and form cues for any camera accuracy claim. Check Samsung Health permissions, duplicate imports and latest-data behavior with a paired wearable. The debug APK size is a separate concern from model latency. Benchmark a release build with code shrinking and per-ABI delivery against the same offline flows. [Android performance tools](https://developer.android.com/tools/dumpsys)

## Competitor ideas that fit local storage

| Priority | Product and documented feature | Fitness AI addition |
| --- | --- | --- |
| 1 | Hevy shows previous set values and supports reusable routines, per-set weight, reps, and effort. [Workout logging](https://www.hevyapp.com/features/track-workouts/) · [Previous values](https://help.hevyapp.com/hc/en-us/articles/34105442929943-Previous-Workout-Values-Vs-Routine-Values-How-to-Adjust-in-Settings) | Save routines on-device, show the last set beside the current set, and add edit or undo with optional effort per set. |
| 2 | MyFitnessPal groups repeated foods into saved meals and offers a recipe with serving sizes. [Saved meals](https://support.myfitnesspal.com/hc/en-us/articles/360032625331-Create-find-and-log-your-saved-meals) | Add recents and favorites, log a saved meal in one tap, and let users set their own calorie and protein goals. |
| 3 | Fitbod changes duration or equipment for a single session. Freeletics has a similar adapt-session action. [Fitbod session controls](https://help.fitbod.me/hc/en-us/articles/38318585683991-Customizing-Today-s-Workout) · [Freeletics adaptation](https://www.freeletics.com/en/blog/posts/quick-adapt/) | Add a quick “Adjust today” control, suggest equivalent substitutions, and explain whether a change came from time, equipment, or recent logged effort. |
| 4 | Hevy offers training statistics and exports suitable for a spreadsheet. [Progress statistics](https://help.hevyapp.com/hc/en-us/articles/35702030346903-Hevy-Statistics-Explained-Track-Your-Training-Progress-and-Muscle-Growth) · [Export](https://help.hevyapp.com/hc/en-us/articles/43708290987415-Exporting-Your-Data-from-Hevy) | Add per-exercise progress charts and personal records, food and workout CSVs, and a versioned local backup and restore for PC transfer. |
| 5 | Kemtai offers real-time camera cues and reports on observable range and symmetry. [Camera coaching](https://kemtai.com/fitness/) | Add a ready-to-start framing check and a short post-set cue summary. Expand camera coaching exercise by exercise after physical-phone validation. |
| 6 | Samsung Health displays sleep and activity data together. [Samsung Health](https://www.samsung.com/uk/apps/samsung-health/) | Add a weekly view for imported sleep, steps, resting heart rate and workouts with each metric's source and last sync. |

Saved routines and quick food logging are the first release candidates. They reuse data already stored on-device and improve repeat sessions. Exercise-specific progression and local CSV exports can build on those records.
