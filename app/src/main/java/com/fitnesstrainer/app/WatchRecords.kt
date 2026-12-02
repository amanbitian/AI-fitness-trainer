package com.fitnesstrainer.app

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Device
import kotlin.reflect.KClass
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

internal const val SAMSUNG_HEALTH = "com.sec.android.app.shealth"

internal enum class WatchKind(val label: String, val type: KClass<out Record>) {
    STEPS("Steps", StepsRecord::class),
    EXERCISE("Workouts", ExerciseSessionRecord::class),
    HEART_RATE("Heart rate", HeartRateRecord::class),
    SLEEP("Sleep", SleepSessionRecord::class),
    DISTANCE("Distance", DistanceRecord::class),
    ACTIVE_ENERGY("Active calories", ActiveCaloriesBurnedRecord::class),
    TOTAL_ENERGY("Total calories burned", TotalCaloriesBurnedRecord::class),
    SPEED("Speed", SpeedRecord::class),
    POWER("Power", PowerRecord::class),
    VO2_MAX("VO₂ max", Vo2MaxRecord::class),
    WEIGHT("Weight", WeightRecord::class),
    BODY_FAT("Body fat", BodyFatRecord::class),
    HEIGHT("Height", HeightRecord::class),
    BASAL_RATE("Basal metabolic rate", BasalMetabolicRateRecord::class),
    BLOOD_OXYGEN("Blood oxygen", OxygenSaturationRecord::class),
    BLOOD_PRESSURE("Blood pressure", BloodPressureRecord::class),
    BLOOD_GLUCOSE("Blood glucose", BloodGlucoseRecord::class),
    RESTING_HEART_RATE("Resting heart rate", RestingHeartRateRecord::class),
    RESPIRATORY_RATE("Respiratory rate", RespiratoryRateRecord::class),
    NUTRITION("Samsung nutrition", NutritionRecord::class);

    val permission: String get() = HealthPermission.getReadPermission(type)
}

internal data class WatchEntry(
    val kind: WatchKind,
    val id: String,
    val origin: String,
    val startMillis: Long,
    val endMillis: Long?,
    val startOffsetSeconds: Int?,
    val endOffsetSeconds: Int?,
    val modifiedMillis: Long,
    val recordingMethod: Int,
    val deviceType: Int?,
    val manufacturer: String?,
    val deviceModel: String?,
    val clientId: String?,
    val clientVersion: Long,
    val title: String,
    val summary: String,
    val payload: String
)

internal fun watchEntry(kind: WatchKind, record: Record): WatchEntry? {
    val metadata = record.metadata
    if (metadata.dataOrigin.packageName != SAMSUNG_HEALTH || metadata.id.isBlank()) return null
    val time = recordTime(record) ?: return null
    val duration = time.end?.let { Duration.between(time.start, it).toMinutes() }
    val data = JSONObject()
    var title = kind.label
    val summary = when (record) {
        is StepsRecord -> {
            data.put("Steps", record.count)
            "%,d steps".format(record.count)
        }
        is DistanceRecord -> data.measure("Distance (m)", record.distance.inMeters, "m")
        is ActiveCaloriesBurnedRecord -> data.measure("Energy (kcal)", record.energy.inKilocalories, "kcal")
        is TotalCaloriesBurnedRecord -> data.measure("Energy (kcal)", record.energy.inKilocalories, "kcal")
        is WeightRecord -> data.measure("Weight (kg)", record.weight.inKilograms, "kg")
        is HeightRecord -> data.measure("Height (cm)", record.height.inMeters * 100, "cm")
        is BodyFatRecord -> data.measure("Body fat (%)", record.percentage.value, "%")
        is OxygenSaturationRecord -> data.measure("Blood oxygen (%)", record.percentage.value, "%")
        is BasalMetabolicRateRecord -> data.measure("Basal metabolic rate (kcal/day)", record.basalMetabolicRate.inKilocaloriesPerDay, "kcal/day")
        is RespiratoryRateRecord -> data.measure("Respiratory rate", record.rate, "breaths/min")
        is RestingHeartRateRecord -> {
            data.put("Beats per minute", record.beatsPerMinute)
            record.beatsPerMinute.toString() + " bpm"
        }
        is Vo2MaxRecord -> {
            data.put("Measurement method", record.measurementMethod)
            data.measure("VO₂ max (mL/min/kg)", record.vo2MillilitersPerMinuteKilogram, "mL/min/kg")
        }
        is BloodGlucoseRecord -> {
            data.put("Specimen source", record.specimenSource).put("Meal type", record.mealType)
                .put("Relation to meal", record.relationToMeal)
            data.measure("Blood glucose (mg/dL)", record.level.inMilligramsPerDeciliter, "mg/dL")
        }
        is BloodPressureRecord -> {
            val systolic = record.systolic.inMillimetersOfMercury
            val diastolic = record.diastolic.inMillimetersOfMercury
            data.put("Systolic (mmHg)", systolic).put("Diastolic (mmHg)", diastolic)
                .put("Body position", record.bodyPosition).put("Measurement location", record.measurementLocation)
            decimalWatch(systolic) + "/" + decimalWatch(diastolic) + " mmHg"
        }
        is HeartRateRecord -> data.samples(record.samples, { it.time.toString() }, { it.beatsPerMinute.toDouble() }, "bpm")
        is SpeedRecord -> data.samples(record.samples, { it.time.toString() }, { it.speed.inMetersPerSecond }, "m/s")
        is PowerRecord -> data.samples(record.samples, { it.time.toString() }, { it.power.inWatts }, "W")
        is SleepSessionRecord -> {
            title = record.title?.takeIf { it.isNotBlank() } ?: "Sleep session"
            record.notes?.let { data.put("Notes", it) }
            data.put("Sleep stages", JSONArray().apply {
                record.stages.forEach { stage ->
                    put(JSONObject().put("Start", stage.startTime.toString()).put("End", stage.endTime.toString())
                        .put("Stage", sleepStage(stage.stage)).put("Stage code", stage.stage))
                }
            })
            durationText(duration ?: 0) + " · " + record.stages.size + " stages"
        }
        is ExerciseSessionRecord -> {
            title = record.title?.takeIf { it.isNotBlank() } ?: exerciseName(record.exerciseType)
            data.put("Exercise type", record.exerciseType)
            record.notes?.let { data.put("Notes", it) }
            record.plannedExerciseSessionId?.let { data.put("Planned session ID", it) }
            data.put("Exercise segments", JSONArray().apply {
                record.segments.forEach { segment ->
                    put(JSONObject().put("Start", segment.startTime.toString()).put("End", segment.endTime.toString())
                        .put("Type", segment.segmentType).put("Repetitions", segment.repetitions))
                }
            })
            data.put("Laps", JSONArray().apply {
                record.laps.forEach { lap ->
                    put(JSONObject().put("Start", lap.startTime.toString()).put("End", lap.endTime.toString())
                        .put("Length (m)", lap.length?.inMeters))
                }
            })
            durationText(duration ?: 0)
        }
        is NutritionRecord -> {
            title = record.name?.takeIf { it.isNotBlank() } ?: "Nutrition entry"
            data.nutrition(record)
            record.energy?.let { decimalWatch(it.inKilocalories) + " kcal" } ?: "Nutrition details"
        }
        else -> return null
    }
    return WatchEntry(
        kind = kind, id = metadata.id, origin = metadata.dataOrigin.packageName,
        startMillis = time.start.toEpochMilli(), endMillis = time.end?.toEpochMilli(),
        startOffsetSeconds = time.startOffset?.totalSeconds,
        endOffsetSeconds = time.endOffset?.totalSeconds, modifiedMillis = metadata.lastModifiedTime.toEpochMilli(),
        recordingMethod = metadata.recordingMethod, deviceType = metadata.device?.type,
        manufacturer = metadata.device?.manufacturer, deviceModel = metadata.device?.model,
        clientId = metadata.clientRecordId, clientVersion = metadata.clientRecordVersion,
        title = title, summary = summary, payload = data.toString()
    )
}

private data class WatchTime(
    val start: Instant, val startOffset: ZoneOffset?,
    val end: Instant? = null, val endOffset: ZoneOffset? = null
)

private fun recordTime(record: Record): WatchTime? = when (record) {
    is StepsRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is DistanceRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is ActiveCaloriesBurnedRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is TotalCaloriesBurnedRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is HeartRateRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is SpeedRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is PowerRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is SleepSessionRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is ExerciseSessionRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is NutritionRecord -> WatchTime(record.startTime, record.startZoneOffset, record.endTime, record.endZoneOffset)
    is WeightRecord -> WatchTime(record.time, record.zoneOffset)
    is HeightRecord -> WatchTime(record.time, record.zoneOffset)
    is BodyFatRecord -> WatchTime(record.time, record.zoneOffset)
    is OxygenSaturationRecord -> WatchTime(record.time, record.zoneOffset)
    is BasalMetabolicRateRecord -> WatchTime(record.time, record.zoneOffset)
    is RespiratoryRateRecord -> WatchTime(record.time, record.zoneOffset)
    is RestingHeartRateRecord -> WatchTime(record.time, record.zoneOffset)
    is Vo2MaxRecord -> WatchTime(record.time, record.zoneOffset)
    is BloodGlucoseRecord -> WatchTime(record.time, record.zoneOffset)
    is BloodPressureRecord -> WatchTime(record.time, record.zoneOffset)
    else -> null
}

private fun JSONObject.measure(label: String, value: Double, unit: String): String {
    put(label, value)
    return decimalWatch(value) + " " + unit
}

private fun <T> JSONObject.samples(items: List<T>, time: (T) -> String, value: (T) -> Double, unit: String): String {
    val values = items.map(value)
    put("Sample unit", unit)
    put("Samples", JSONArray().apply {
        items.forEach { put(JSONObject().put("Time", time(it)).put("Value", value(it))) }
    })
    if (values.isEmpty()) return "No samples"
    return decimalWatch(values.average()) + " " + unit + " avg · " + items.size + " samples"
}

internal fun watchSource(deviceType: Int?, manufacturer: String?, model: String?): String {
    val name = listOfNotNull(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ")
    return when {
        deviceType == Device.TYPE_WATCH && name.isNotBlank() -> "Watch · " + name
        deviceType == Device.TYPE_WATCH -> "Watch · Samsung Health"
        name.isNotBlank() -> "Samsung Health · " + name
        else -> "Samsung Health"
    }
}

private fun decimalWatch(value: Double) = if (value % 1.0 == 0.0) {
    "%.0f".format(Locale.getDefault(), value)
} else {
    "%.1f".format(Locale.getDefault(), value)
}

private fun durationText(minutes: Long): String =
    if (minutes >= 60) (minutes / 60).toString() + " h " + (minutes % 60) + " min" else "$minutes min"

private fun sleepStage(code: Int) = when (code) {
    SleepSessionRecord.STAGE_TYPE_AWAKE -> "Awake"
    SleepSessionRecord.STAGE_TYPE_SLEEPING -> "Sleeping"
    SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> "Out of bed"
    SleepSessionRecord.STAGE_TYPE_LIGHT -> "Light"
    SleepSessionRecord.STAGE_TYPE_DEEP -> "Deep"
    SleepSessionRecord.STAGE_TYPE_REM -> "REM"
    SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> "Awake in bed"
    else -> "Unspecified"
}

private fun exerciseName(type: Int) = when (type) {
    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walking"
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Running"
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Treadmill"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Cycling"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Stationary cycling"
    ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength training"
    ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Weightlifting"
    ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hiking"
    ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "Pool swim"
    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Open-water swim"
    else -> "Workout"
}

private fun JSONObject.nutrition(record: NutritionRecord) {
    put("Meal type", record.mealType)
    record.energy?.let { put("Energy (kcal)", it.inKilocalories) }
    record.energyFromFat?.let { put("Energy from fat (kcal)", it.inKilocalories) }
    record.biotin?.let { put("Biotin (g)", it.inGrams) }
    record.caffeine?.let { put("Caffeine (g)", it.inGrams) }
    record.calcium?.let { put("Calcium (g)", it.inGrams) }
    record.chloride?.let { put("Chloride (g)", it.inGrams) }
    record.cholesterol?.let { put("Cholesterol (g)", it.inGrams) }
    record.chromium?.let { put("Chromium (g)", it.inGrams) }
    record.copper?.let { put("Copper (g)", it.inGrams) }
    record.dietaryFiber?.let { put("Dietary Fiber (g)", it.inGrams) }
    record.folate?.let { put("Folate (g)", it.inGrams) }
    record.folicAcid?.let { put("Folic Acid (g)", it.inGrams) }
    record.iodine?.let { put("Iodine (g)", it.inGrams) }
    record.iron?.let { put("Iron (g)", it.inGrams) }
    record.magnesium?.let { put("Magnesium (g)", it.inGrams) }
    record.manganese?.let { put("Manganese (g)", it.inGrams) }
    record.molybdenum?.let { put("Molybdenum (g)", it.inGrams) }
    record.monounsaturatedFat?.let { put("Monounsaturated Fat (g)", it.inGrams) }
    record.niacin?.let { put("Niacin (g)", it.inGrams) }
    record.pantothenicAcid?.let { put("Pantothenic Acid (g)", it.inGrams) }
    record.phosphorus?.let { put("Phosphorus (g)", it.inGrams) }
    record.polyunsaturatedFat?.let { put("Polyunsaturated Fat (g)", it.inGrams) }
    record.potassium?.let { put("Potassium (g)", it.inGrams) }
    record.protein?.let { put("Protein (g)", it.inGrams) }
    record.riboflavin?.let { put("Riboflavin (g)", it.inGrams) }
    record.saturatedFat?.let { put("Saturated Fat (g)", it.inGrams) }
    record.selenium?.let { put("Selenium (g)", it.inGrams) }
    record.sodium?.let { put("Sodium (g)", it.inGrams) }
    record.sugar?.let { put("Sugar (g)", it.inGrams) }
    record.thiamin?.let { put("Thiamin (g)", it.inGrams) }
    record.totalCarbohydrate?.let { put("Total Carbohydrate (g)", it.inGrams) }
    record.totalFat?.let { put("Total Fat (g)", it.inGrams) }
    record.transFat?.let { put("Trans Fat (g)", it.inGrams) }
    record.unsaturatedFat?.let { put("Unsaturated Fat (g)", it.inGrams) }
    record.vitaminA?.let { put("Vitamin A (g)", it.inGrams) }
    record.vitaminB6?.let { put("Vitamin B6 (g)", it.inGrams) }
    record.vitaminB12?.let { put("Vitamin B12 (g)", it.inGrams) }
    record.vitaminC?.let { put("Vitamin C (g)", it.inGrams) }
    record.vitaminD?.let { put("Vitamin D (g)", it.inGrams) }
    record.vitaminE?.let { put("Vitamin E (g)", it.inGrams) }
    record.vitaminK?.let { put("Vitamin K (g)", it.inGrams) }
    record.zinc?.let { put("Zinc (g)", it.inGrams) }
}

