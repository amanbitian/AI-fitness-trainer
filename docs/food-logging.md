# Offline food logging

In Fitness AI 0.4.4, **Choose photo** and **Take photo** analyze one dish at a time. Use **Pick food in photo** to draw a box around one item on a mixed plate. Review the suggestion and portion, log it, and repeat with another area of the same photo. Food capture uses a temporary app cache file and clears it after decoding. The diary stores the selected food, portion, calories and macros.

**Scan package** accepts a photo of a barcode or a Latin-script nutrition label. The offline starter catalog uses 334 USDA branded entries with a valid barcode and a gram-based serving. The entries in this release are listed for the US market. If the barcode has no match, photograph the nutrition panel, review the values and enter the amount eaten. **Save barcode for future scans** stores the confirmed product on the phone. Use the same pack for the barcode and label scans.

The label reader fills only the values it can interpret. It supports a clear per-100 g or gram-based serving column. When the photo leaves the table layout or units unclear, fill the remaining fields from the package. The nutrition estimate is scaled by the amount eaten. Bundled Google ML Kit models supply barcode and text recognition. [Barcode scanning](https://developers.google.com/ml-kit/vision/barcode-scanning/android) · [Text recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android)

## Catalog sources

- Generic dishes come from USDA FNDDS 2021–2023. The reviewed aliases increase the bundled classifier's unique direct matches from 96 to 127 of 2,023 labels. The static count measures the model-to-catalog mapping. Real-photo accuracy needs an image benchmark.
- Each packaged product retains its USDA food ID, brand or owner, and market. To rebuild a starter catalog, save USDA `foods/search` JSON responses for the `Branded` data type, then run `python tools/build_barcode_catalog.py <responses-directory> app/src/main/assets/barcode_catalog.tsv`. The app reads the bundled file locally. [FoodData Central data and licensing](https://fdc.nal.usda.gov/api-guide/)
- The India-specific Open Food Facts sample endpoint returned a service error during development. The current release uses USDA data and locally saved labels. The Indian Nutrient Databank is a candidate for additional recipes once its app redistribution terms are established. A locally trained model and automatic plate segmentation need representative training images with suitable rights. [Indian Nutrient Databank](https://www.anuvaad.org.in/indian-nutrient-databank/)

## Benchmark recognition and logging

Use the same independently labeled photos, reference portions, and Android phone for both apps. Weigh each portion and record reference calories from the exact package label or from a recipe using weighed ingredients. Include common dishes, unfamiliar dishes, mixed plates, and packaged products. Review the first three suggestions before manually correcting anything. Time the complete flow through logging the correct entry. Record photos with no suggestion as blank candidates.

Save a CSV with this header, using a common canonical food name for each accepted match and leaving missing numeric observations blank.

```csv
app,case_id,expected_food,candidate_1,candidate_2,candidate_3,reference_kcal,estimated_kcal,elapsed_ms
```

Run `python tools/score_food_trials.py <trials.csv>`. It compares shared case IDs, reports top-three matches, and summarizes calorie error and time with their sample counts. Run separate trials for serving-size estimates and supplied weights to tell which part contributed to the error. Keep evaluation photos separate from training photos. Measure cold and repeated scans individually when comparing inference speed.

On the Pixel 10a emulator in airplane mode, the classifier took 303 ms on its first 640 × 480 synthetic image and 10–11 ms on each of five repeats with the model held open. The test times model initialization and classification. It excludes the photo picker, image decoding and diary interaction. Emulator tests also decoded a sample EAN barcode and read a single-column nutrition panel with the bundled models.
