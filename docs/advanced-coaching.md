# Advanced coaching in Fitness AI

## App changes

Fitness AI already had CameraX, a bundled MediaPipe Lite pose model, a synchronized live preview, manual set logging, a personalised planner, a local food diary and a separate Health Connect archive. The coaching update extends the existing Kotlin, Compose and SQLite implementation.

```mermaid
flowchart LR
  A["CameraX analyzer worker"] --> B["Bundled MediaPipe pose model"]
  B --> C["Framing and landmark checks"]
  C --> D["Projected joint angles and visible alignment"]
  D --> E["Rep phases, hold timer or range practice"]
  F["Versioned exercise registry"] --> D
  F --> E
  E --> G["Live preview and optional offline voice"]
  E --> H["Set metrics on explicit log"]
  I["Manual set and circuit controls"] --> H
  H --> J["Private workout database"]
  J --> K["Progress, session summaries and JSON export"]
```

### Code and data

| Area | Files and behavior |
| --- | --- |
| Catalogue | `ExerciseRegistry.kt` defines a stable ID, version, equipment, difficulty, muscles, instructions, optional alternatives and tracking mode. A camera definition specifies working joints, phases, the measured joint and a rep threshold when applicable. |
| Camera | `LiveTraining.kt`, `PoseFrameBuffers.kt` and `PoseFrameLayout.kt` run the bundled model on a worker and align the overlay with the analyzed image. CameraX keeps the latest queued frame. Still frames expire, and ambiguous or missing body landmarks pause assessment. |
| Coaching | `MovementCoach.kt` evaluates visible 2D joint features. The rep engine holds stable starting, target and return phases, with temporal smoothing and reset on tracking loss. The plank timer measures continuous observed alignment. |
| Practice | `PoseSessionCoach.kt` gates range calibration on a slow, visible round trip and limits adjustment relative to the versioned default. Settings are per exercise on the device. |
| Learn and voice | `ExerciseDemonstrations.kt` and `KettlebellDemonstrations.kt` define original illustrated movement phases for all 53 exercises, including Learn-only lifts. `ExerciseLearn.kt` plays them offline with pause and slow motion. They are available in **Watch demo** and **Learn movement**. `OfflineSpeech.kt` uses an installed offline English voice when the user enables it. |
| Circuit setup | `WorkoutCircuits.kt` supplies editable ordered templates and workload settings. The user confirms each transition. Learn-only steps appear in the editor and are omitted from runnable steps. |
| Data and export | `MainActivity.kt` keeps the set and meal tables and adds two coaching tables through SQLite migration. `WorkoutAnalytics.kt` shows recorded measures and lets users create a workout JSON file with the Android file picker. |

The workout database preserves the existing set and meal records. `coach_sets` adds the exercise ID, definition version, optional manually entered load, hold time and camera metrics. `coach_sessions` adds elapsed time, optional exertion and a user-reported discomfort flag. Tracking confidence and coverage describe the evidence available. Progress shows observed range, tempo and cues when those fields were captured. Historical or manual sets can have unavailable camera metrics. Clearing workout history clears workout metadata and sets. The watch archive has its existing separate controls.

Frame processing, practice, and workout logging stay on-device. The camera feature retains frames in memory for live analysis and preview. Workout export contains session and set data and excludes camera frames, landmark streams, meals and watch records.

## Exercise capabilities

| Exercise | App support | Evaluation |
| --- | --- | --- |
| Bodyweight squat | Camera reps, Learn, range practice and manual | Synthetic landmarks and recorded emulator camera replay |
| Bicep curl | Camera reps, arm position cue, Learn, range practice and manual | Synthetic rep phases and cue timing |
| Push-up | Camera reps, alignment cue, Learn, range practice and manual | Synthetic rep phases |
| Dumbbell row | Camera reps, elbow position cue, Learn and manual | Synthetic rep phases |
| Reverse lunge | Camera reps, stagger check and lead-side observation when visible, Learn and manual | Synthetic rep phases and stagger gate |
| Chair sit-to-stand | Camera reps, Learn and manual | Synthetic landmarks |
| Forearm plank | Camera hold, alignment cue, Learn and manual seconds | Synthetic landmarks and tracking interruption |
| Deep squat | Learn and manual | Demo playback and pause checked on the emulator |
| Floor sit-to-stand | Learn and manual | Guide and logging |
| Supported floor sit-to-stand | Learn and manual | Guide and logging |
| Assisted squat | Learn and manual | Guide and logging |
| Barbell deadlift | Learn and manual | Guide and logging |
| Barbell bent-over row | Learn and manual | Guide and logging |
| Barbell clean | Learn only | Demo phases and slow motion checked on the emulator |
| Barbell overhead press | Learn and manual | Guide and logging |
| Barbell push press | Learn only | Guide |
| Barbell jerk | Learn only | Guide |
| Barbell back squat | Learn and manual | Guide and logging |
| Barbell front squat | Learn and manual | Guide and logging |
| Barbell reverse lunge | Learn and manual | Guide and logging |
| Barbell-supported push-up | Animated demo, Learn and manual | Playback and manual entry checked on the emulator |
| Two-handed kettlebell swing | Learn only | Guide |
| Kettlebell swing to squat | Learn only | Guide |
| Kettlebell swing to reverse lunge | Learn only | Guide |
| Kettlebell toss-and-catch | Learn only | Guide |
| Bent-over row, seated halo, standing and kneeling curl to front raise, half-kneeling wood chop, kneeling curl and pullover, kneeling triceps extension, two push-up variations and seated leg raise | Animated demo and manual logging | Kettlebell and conditioning entries |
| Swing to opposite-hand clean, double swing to squat high pull, double clean/press/high pull/snatch, figure 8 to forward lunge, clean/squat/press, alternating gorilla swing, push-up to gorilla swing, clean and halo, halo to crossover lunge, American swing, and lunge with halo | Animated demo, Learn only | Kettlebell combination entries |
| Weighted plate rotation | Learn and manual | Guide and logging |
| Weighted plate overhead halo | Learn and manual | Guide and logging |
| Unweighted mobility rotation | Learn and manual | Guide and logging |
| Burpee | Learn and manual | Circuit emulator smoke test |
| Jump squat | Learn only | Guide |
| Mountain climbers | Learn and manual | Circuit transition emulator smoke test |
| High knees | Learn and manual | Guide and logging |

Every exercise in the table has an animated movement illustration. Camera, manual and Learn-only modes retain their respective entry points. Clean and jerk phases were checked against the International Weightlifting Federation's lift descriptions, and the kettlebell swing uses ACE's hinge-to-swing teaching sequence. [International Weightlifting Federation](https://iwf.sport/weightlifting_/the-two-lifts/) · [ACE two-handed kettlebell swing](https://www.acefitness.org/continuing-education/certified/january-2025/8788/the-ace-do-it-better-series-the-two-handed-kettlebell-swing/)

### Reference manifest

The written brief lists five recordings. The files were unavailable during implementation. Exercise identities, variations, timestamps, equipment and identification confidence are pending for all listed sources.

| Source | Review status |
| --- | --- |
| 1000769673.mp4 | Pending footage |
| 1000769674.mp4 | Pending footage |
| 1000769677.mp4 | Pending footage |
| 1000769680.mp4 | Pending footage |
| 1000769681.mp4 | Pending footage |

## Replay and performance

`ExerciseDemonstrationsTest.kt` checks that the animated demo catalogue matches the exercise registry and verifies playback sampling and advanced-lift loop behavior. `CoachingReplayTest.kt` exercises the production landmark measurement and coaching path with timestamped synthetic landmarks. `MovementAndPlanningTest.kt` covers legacy counts, incomplete cycles, occlusion, cue persistence and planner constraints. `LocalPerformanceDeviceTest.kt` checks the database upgrade, export, clearing and preview buffers. An Android emulator virtual camera can replay a local side-view video with `-camera-front videofile:your-clip.mp4` from the directory containing the file. Keep replay footage out of the APK.

Active camera sessions normally sample at least 75 ms apart. The interval increases to 150 ms when Android reports severe thermal throttling. Rest updates the preview at four frames per second at most and skips pose inference. The sampled preview and overlay share an analyzed frame. Enable emulator-only timing output with `adb shell setprop log.tag.FitnessTiming DEBUG` before starting coaching. The reported analyzer p50/p95 include conversion, pose inference and rule evaluation through enqueueing a result. They exclude camera delivery, UI rendering and audio.

A Pixel 10a emulator replay of a side-view squat clip advanced the counter from zero to eight and rendered the pose overlay in the same camera preview. Across nine 60-frame windows the analyzer processed about 10 frames per second, with p50 values of 18–24 ms and p95 values of 23–41 ms per window. A single in-workout memory sample was 186,957 KiB PSS (about 183 MiB). This replay tests the Android camera-to-overlay path with a recorded clip and provides a single emulator benchmark.

Physical-phone benchmarks and independently annotated multi-participant evaluation remain pending. This includes per-exercise accuracy and cue precision, camera-angle robustness, lead-side accuracy, end-to-end latency, CPU versus GPU, battery drain and sustained thermal performance. The brief's 98% rep accuracy and 95% cue precision are validation targets. The current build reports individual observed measures and omits a composite quality score. Equipment trajectory, ballistic or Olympic lift coaching, and fully automatic exercise switching remain unsupported.

