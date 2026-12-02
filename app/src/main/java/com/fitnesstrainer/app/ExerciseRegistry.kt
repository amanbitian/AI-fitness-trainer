package com.fitnesstrainer.app

internal enum class Tracking(val label: String) {
    REPS("Camera reps · Experimental"), HOLD("Camera hold · Experimental"),
    MANUAL("Manual logging only"), LEARN_ONLY("Learn only")
}

internal data class RepRange(val ready: Double, val target: Double, val inverted: Boolean = false) {
    fun input(angle: Double) = if (inverted) 180.0 - angle else angle
}

internal data class CameraSpec(
    val requiredJoints: String,
    val angleLabel: String,
    val stages: List<String>,
    val range: RepRange? = null,
    val calibrates: Boolean = false
)

internal data class Exercise(
    val id: String,
    val name: String,
    val category: String,
    val equipment: String,
    val instructions: List<String>,
    val tracking: Tracking = Tracking.MANUAL,
    val level: String = "Intermediate",
    val muscles: String = "",
    val camera: CameraSpec? = null,
    val alternative: String? = null,
    val progression: String? = null,
    val safety: String? = null,
    val version: Int = 1,
    val searchTerms: List<String> = emptyList()
)

private val lowerPhases = listOf("Starting position", "Ready", "Descending", "Bottom", "Ascending")
private val upperPhases = listOf("Starting position", "Ready", "Moving out", "End position", "Returning")
private val chairPhases = listOf("Seated setup", "Ready", "Standing up", "Standing", "Sitting down")

internal val exercises = listOf(
    Exercise("squat", "Bodyweight squat", "LOWER BODY", "Bodyweight", listOf(
        "Stand with your feet comfortably apart.", "Bend your knees and hips together within your comfortable range.",
        "Stand back up with control."
    ), Tracking.REPS, "Beginner", "Quadriceps and glutes", CameraSpec(
        "Shoulder, hip, knee and ankle on one side", "Knee angle", lowerPhases, RepRange(153.0, 106.0), true
    ), "Chair sit-to-stand", "Assisted squat or deeper bodyweight squat within a comfortable range"),
    Exercise("curl", "Bicep curl", "UPPER BODY", "Dumbbells", listOf(
        "Stand tall with weights at your sides.", "Bend your elbows to lift the weights without swinging.",
        "Lower slowly and repeat with control."
    ), Tracking.REPS, "Beginner", "Biceps and forearms", CameraSpec(
        "Shoulder, elbow, wrist and hip on one side", "Elbow angle", upperPhases, RepRange(150.0, 76.0), true
    ), "Practice the movement without weight", "Use a slightly heavier dumbbell once you can control each rep"),
    Exercise("pushup", "Push-up", "UPPER BODY", "Bodyweight", listOf(
        "Place your hands under or slightly wider than your shoulders.", "Lower with control while keeping your body aligned.",
        "Press back up. Use a stable elevated surface if needed."
    ), Tracking.REPS, "Beginner", "Chest, triceps and shoulders", CameraSpec(
        "Shoulder, elbow, wrist, hip and ankle on one side", "Elbow angle", lowerPhases, RepRange(149.0, 102.0), true
    ), "Incline push-up on a stable surface", "Standard floor push-up with a controlled pause"),
    Exercise("row", "Dumbbell row", "UPPER BODY", "Dumbbells", listOf(
        "Support yourself and hinge comfortably at the hips.", "Draw the weight toward your hip without twisting.",
        "Lower under control and repeat on the other side."
    ), Tracking.REPS, "Beginner", "Upper back and biceps", CameraSpec(
        "Shoulder, elbow, wrist and hip on one side", "Elbow angle", upperPhases, RepRange(143.0, 96.0)
    ), "Use a lighter weight and support your free hand"),
    Exercise("lunge", "Reverse lunge", "LOWER BODY", "Bodyweight", listOf(
        "Stand tall and step one foot back.", "Lower only as far as feels comfortable, keeping your balance.",
        "Push through your front foot to return, then switch sides."
    ), Tracking.REPS, "Beginner", "Quadriceps, glutes and hamstrings", CameraSpec(
        "Shoulders, hips, knees and ankles with both feet visible", "Knee bend", lowerPhases, RepRange(150.0, 108.0)
    ), "Hold a stable support or try a chair sit-to-stand"),
    Exercise("chair", "Chair sit-to-stand", "MOBILITY", "Stable chair", listOf(
        "Choose a stable chair that cannot slide and sit with your feet planted.",
        "Lean forward slightly and stand within your comfortable range.",
        "Sit back down under control. A camera rep ends when you return to the seat."
    ), Tracking.REPS, "Beginner", "Quadriceps and glutes", CameraSpec(
        "Shoulder, hip, knee and ankle on one side", "Knee angle", chairPhases, RepRange(70.0, 32.0, inverted = true)
    ), "Use a higher chair or stable hand support"),
    Exercise("plank", "Forearm plank", "CONDITIONING", "Bodyweight", listOf(
        "Place your forearms on the floor and extend your legs.", "Find a comfortable line through shoulders, hips and ankles.",
        "Hold while breathing steadily. Lower to your knees whenever you need to stop."
    ), Tracking.HOLD, "Beginner", "Trunk, shoulders and glutes", CameraSpec(
        "Shoulder, elbow, hip and ankle on one side", "Body alignment", listOf("Positioning", "Holding", "Paused")
    ), "Hold from your knees"),
    guide("deep_squat", "Deep squat", "LOWER BODY", "Bodyweight", "Quadriceps and glutes",
        "Use a comfortable stance.", "Lower gradually within your own range.", "Stand up with control.",
        alternative = "Bodyweight squat"),
    guide("floor_stand", "Floor sit-to-stand", "MOBILITY", "Bodyweight", "Hips, legs and trunk",
        "Sit on a clear floor.", "Shift through a comfortable crouched or kneeling position.", "Stand with control.",
        alternative = "Supported floor sit-to-stand"),
    guide("floor_supported", "Supported floor sit-to-stand", "MOBILITY", "Stable support", "Hips, legs and trunk",
        "Set a stable support within reach.", "Use it as you move from sitting into a comfortable kneeling or crouched position.", "Stand with control.",
        alternative = "Chair sit-to-stand"),
    guide("assisted_squat", "Assisted squat", "MOBILITY", "Stable support", "Quadriceps and glutes",
        "Hold a fixed support lightly.", "Lower within a comfortable range.", "Stand without pulling hard on the support.",
        alternative = "Chair sit-to-stand"),
    guide("bar_deadlift", "Barbell deadlift", "BARBELL", "Barbell", "Glutes, hamstrings and upper back",
        "Set up with the bar close to your legs.", "Stand by extending hips and knees together.", "Return the bar under control.",
        safety = "Practice technique with a coach and a manageable load."),
    guide("bar_row", "Barbell bent-over row", "BARBELL", "Barbell", "Upper back and biceps",
        "Hinge at the hips with the bar hanging below you.", "Draw it toward your torso.", "Lower with control.",
        alternative = "Supported dumbbell row"),
    guide("bar_clean", "Barbell clean", "BARBELL", "Barbell", "Legs, hips and upper back",
        "Learn the setup, pull, receiving position and standing recovery with a coach.",
        safety = "Olympic lift. Practice with qualified in-person instruction.", restricted = true),
    guide("bar_press", "Barbell overhead press", "BARBELL", "Barbell", "Shoulders and triceps",
        "Start with the bar at shoulder height.", "Press overhead within a comfortable range.", "Lower back to shoulder height with control."),
    guide("bar_push_press", "Barbell push press", "BARBELL", "Barbell", "Legs, shoulders and triceps",
        "Learn the dip, drive and overhead position with a coach.", safety = "Dynamic overhead lift. Use qualified instruction.", restricted = true),
    guide("bar_jerk", "Barbell jerk", "BARBELL", "Barbell", "Legs, shoulders and trunk",
        "Learn the dip, drive and receiving position with a coach.", safety = "Olympic lift. Practice with qualified in-person instruction.", restricted = true),
    guide("bar_back_squat", "Barbell back squat", "BARBELL", "Barbell and rack", "Quadriceps and glutes",
        "Set up in a rack with safeties.", "Squat within your comfortable range.", "Stand with control and re-rack when finished.", alternative = "Bodyweight squat"),
    guide("bar_front_squat", "Barbell front squat", "BARBELL", "Barbell and rack", "Quadriceps and trunk",
        "Set up with the bar supported at the front of your shoulders.", "Lower within your comfortable range.", "Stand up with control.", alternative = "Bodyweight squat"),
    guide("bar_lunge", "Barbell reverse lunge", "BARBELL", "Barbell and rack", "Quadriceps and glutes",
        "Set up in a stable stance.", "Step back and lower with control.", "Return to standing before changing sides.", alternative = "Bodyweight reverse lunge"),
    guide("bar_pushup", "Barbell-supported push-up", "BARBELL", "Barbell secured in a rack", "Chest, triceps and shoulders",
        "Use a bar that cannot roll or move in its supports.", "Lower your chest toward the bar under control.", "Press back up.", alternative = "Wall push-up"),
    guide("kb_swing", "Two-handed kettlebell swing", "KETTLEBELL", "Kettlebell", "Glutes, hamstrings and trunk",
        "Learn the hinge, hip drive and return phases with instruction before training.",
        safety = "Dynamic movement. Use qualified guidance before combining it with other exercises.", restricted = true),
    guide("kb_squat", "Kettlebell swing to squat", "KETTLEBELL", "Kettlebell", "Legs and trunk",
        "Learn the swing and squat separately before practicing this transition with a coach.",
        safety = "Dynamic combination. Practice the transition with in-person guidance.", restricted = true),
    guide("kb_lunge", "Kettlebell swing to reverse lunge", "KETTLEBELL", "Kettlebell", "Legs and trunk",
        "Learn the swing and reverse lunge separately before practicing the transition.",
        safety = "Dynamic combination. Use qualified in-person guidance.", restricted = true),
    guide("kb_toss", "Kettlebell toss-and-catch", "KETTLEBELL", "Kettlebell", "Whole body",
        "This advanced variation adds an airborne release and catch.",
        safety = "Requires qualified in-person instruction and clear space.", restricted = true),
    guide("plate_rotate", "Weighted plate rotation", "MOBILITY", "Weight plate", "Shoulders and trunk",
        "Hold a manageable plate with both hands.", "Move slowly through a comfortable rotation.", "Return to center before changing direction."),
    guide("plate_halo", "Weighted plate overhead halo", "MOBILITY", "Weight plate", "Shoulders and upper back",
        "Hold a manageable plate with both hands.", "Trace a small, comfortable circle around your head.", "Pause and reverse direction."),
    guide("mobility", "Unweighted mobility rotation", "MOBILITY", "Bodyweight", "Upper back and shoulders",
        "Stand comfortably or sit upright.", "Rotate slowly within your comfortable range.", "Return to center before changing sides."),
    guide("burpee", "Burpee", "CONDITIONING", "Bodyweight", "Whole body",
        "Bend down and place your hands on the floor.", "Step back into a plank, then step forward.", "Stand up. Keep the pace comfortable.",
        alternative = "Step-back burpee without a jump"),
    guide("jump_squat", "Jump squat", "CONDITIONING", "Bodyweight", "Quadriceps, glutes and calves",
        "Learn the transition from squat to jump and a controlled landing with instruction.",
        alternative = "Bodyweight squat", restricted = true),
    guide("climbers", "Mountain climbers", "CONDITIONING", "Bodyweight", "Trunk, shoulders and hips",
        "Start with hands on a stable surface.", "Bring one knee forward while supporting yourself with your arms.", "Return the foot and alternate legs."),
    guide("high_knees", "High knees", "CONDITIONING", "Bodyweight", "Hips and legs",
        "Stand on a clear surface.", "Lift one knee within a comfortable range.", "Lower it and alternate. March if you prefer a slower pace.")
) + kettlebellExercises

internal fun guide(
    id: String, name: String, category: String, equipment: String, muscles: String, vararg steps: String,
    alternative: String? = null, safety: String? = null, restricted: Boolean = false,
    searchTerms: List<String> = emptyList()
) = Exercise(
    id, name, category, equipment, steps.toList(),
    if (restricted) Tracking.LEARN_ONLY else Tracking.MANUAL,
    if (restricted) "Advanced" else "Intermediate", muscles, alternative = alternative, safety = safety,
    searchTerms = searchTerms
)

internal val exerciseDefinitions = exercises.associateBy { it.id }

