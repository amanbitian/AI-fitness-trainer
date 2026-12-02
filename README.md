# Fitness AI

Fitness AI runs on Android 10 or later and works offline after installation. It requires no account.

- **Exercises** opens a searchable catalogue of 53 exercises and variants. Search by name or equipment. Kettlebell combinations also support common names such as “clean thruster.” Every exercise has an offline illustrated demo under **Watch demo** and under **Learn movement**, with pause and slow motion. Choose **Start live coaching** for supported exercises, allow camera access and set the phone where it can see you from the side. The rep counter updates after a complete movement cycle. Tap **Log reps** to save a set. You can also log sets manually. Learn and camera Practice are optional.
- **Tracking check** in **Practice with camera** compares a test set with your own rep count, timestamped observer marks, or a separate stopwatch for planks. You can export the check for review. See the [tracking evaluation protocol](docs/tracking-evaluation.md).
- **Plan** uses your goal, training experience, time, available dumbbells and preference for standing movements. It suggests sets, reps and rest times, and can increase the rep target after two qualifying sessions for the same exercise. Workout circuits offer optional templates with editable exercise order, rounds, reps, hold times, load and rest.
- **Food** accepts a camera photo or an image from the Android photo picker. A confident match opens a calorie and macro estimate for a reference serving. On a mixed plate, **Pick food in photo** lets you scan one area at a time. **Scan package** can look up a barcode or read a nutrition label offline. Review the result, choose your portion and log it to the local diary. See [offline food logging](docs/food-logging.md) for coverage and testing details.
- **Progress** shows locally saved workout history. Open a saved workout for set details or export your workout history as a JSON file. The migration preserves existing workouts and meals.
- **Watch data** in Progress imports records Samsung Health shares through Android Health Connect. Galaxy Wearable can keep the watch paired as usual. Open **Samsung Health → Settings → Health Connect**, allow Samsung Health to write the data you want, then use **Progress → Watch data → Connect Samsung Health** and allow Fitness AI to read it. Use **Sync now** to update your local copy.

Experimental camera coaching counts reps for bodyweight squats, bicep curls, push-ups, dumbbell rows, reverse lunges and chair sit-to-stands. It also times forearm planks. An installed offline English voice can read selected cues aloud. It checks selected visible movement features and pauses assessment when it cannot get a clear pose. The initial rules need validation with people and phone cameras across varied conditions. Food recognition returns an estimate for a single dish. The reference serving is a catalog value, and nutrition may vary by portion, recipe or brand.

The live preview updates at the analysis frame rate so the skeleton and image show the same instant. The overlay shows the joints used to assess the selected exercise. It hides uncertain joints and disappears when assessment pauses or frames stop arriving.

See [advanced coaching](docs/advanced-coaching.md) for the architecture, exercise capability matrix and test protocol.

## Build and check

Open the project in Android Studio with Android SDK 36 and JDK 17 or later. On Windows, run:

    .\gradlew.bat assembleDebug testDebugUnitTest lintDebug

The debug APK is produced at app/build/outputs/apk/debug/app-debug.apk. The app requests camera permission only for camera features and declares no Internet or microphone permission. Workout history, meal entries, and the training profile stay in the app's private storage.

To build a smaller debug APK for an ARM64 Android phone, run:

    .\gradlew.bat assembleDebug -PdeviceAbi=arm64-v8a

This keeps the universal APK intact and writes the phone build to `app/build/arm64-v8a/outputs/apk/debug/app-debug.apk`. Both packages include the same offline models and data. The ARM64 build requires a device with the `arm64-v8a` ABI.

Watch imports are read-only and stay in a separate private database. Available records depend on what Samsung Health shares, what the device measured and which Health Connect permissions you grant. Health Connect normally limits the initial read to recent history unless its optional older-history permission is available and allowed. The local archive keeps the source, record identifiers, timestamps and available measurements. **Clear local watch data** removes that copy. Watch imports stay in the local archive. Workout JSON files can be copied to a PC.

## Bundled model and data sources

- [Google MediaPipe Pose Landmarker](https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker), BlazePose GHUM Lite, asset version 1. SHA-256 59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbf6753c459690d574a
- [Google AIY Vision Food classifier](https://www.kaggle.com/models/google/aiy/tfLite/vision-classifier-food-v1/1), asset version 1, Apache 2.0. SHA-256 03dd6d9129501f97be00775d9e17b5d9ad13be730149352adb8f4ca953b7a650
- [USDA FoodData Central FNDDS 2021–2023](https://fdc.nal.usda.gov/download-datasets/) supplies calorie, macro and portion reference values for 5,431 catalog foods. To regenerate the bundled TSV, run `python tools/build_food_catalog.py <survey JSON ZIP> app/src/main/assets/food_catalog.tsv`.


