# Evaluating camera tracking

## Quick check on a phone

1. Install Fitness AI, grant camera permission and open a camera-supported exercise. Choose **Practice with camera**. Set the phone where it can see the working joints from the side.
2. Open **Tracking check**, tap **Start tracking check** and let the app see your starting position. Do a short set you can count independently. An observer can instead tap **Mark reference rep** at the end of every full rep. For forearm plank, measure the longest continuous hold with a separate stopwatch.
3. Tap **End tracking check** after settling at the end of the final rep or hold. With no observer marks, enter your manual count (including zero) or your stopwatch time. **Export tracking check** saves a JSON file through Android's file picker.

The quick count compares totals. A matched total can hide an extra event and a missed event in the same set. With observer marks, the app matches rep completions in time order, one camera event to one reference event, within ±750 ms. Precision is the fraction of camera detections matched. Recall is the fraction of reference reps matched. A missing denominator displays as unavailable. [Google's metric definitions](https://developers.google.com/machine-learning/crash-course/classification/accuracy-precision-recall)

Tracking coverage is the fraction of the test window for which consecutive, usable pose frames were observed. It includes setup, tracking gaps and the time until you end the check. Landmark confidence describes how confidently the model saw joints. Assess repetitions and form cues against independent labels.

## Repeatable evaluation

- For each exercise, collect several short sets across people and phones. Include standard side views, changes in lighting and speed, brief occlusion, and a no-movement interval. Keep a test group separate from recordings used to tune movement thresholds.
- Mark completed reps independently at the end of the exercise's return phase. Keep ref counts separate by exercise and condition, and record any exercise range calibration. Export the JSON for each run. If you need frame-by-frame review, make a separate, consented reference recording and synchronize it to the start of the check. Review ambiguous events with another observer.
- Report matched, extra and missed rep counts, precision, recall and tracking coverage. For forearm plank, record the time difference against the observer's longest continuous hold. Include zero-rep checks and report how often the app abstains when the required joints are outside the frame.
- For form cues, label each specific visible issue and its time interval in the independent recording. Compare those intervals to the exported camera cue times. Report false and missed cues separately by cue and exercise. To assess overlay placement, sample frames from an optional, consented screen recording of the in-app preview. Mark the joints by hand on the same images and compare their positions to the overlay, using torso length as a scale.

The export includes the app version, exercise and rule version, device model, Android version, camera facing when available, optional range adjustment, relative event times, counts, coverage and available camera metrics. The check stays in memory while Practice is open. Export saves the measurement data you see and the relative event times to a file you choose.

## Emulator versus phone

An emulator can supply a virtual scene, a webcam or a local video file as its camera input. Use a clip to reproduce a known sequence, then use physical phones to evaluate real camera behavior. [Android emulator camera options](https://developer.android.com/studio/run/emulator-commandline#common)

The 0.4.3 emulator smoke tests exported a zero-rep push-up check with the empty virtual scene and a timed rep detection from a recorded squat clip. A test observer mark exercised the comparison and export paths. Physical-phone accuracy and per-exercise form cue accuracy require the independent reference data above.
