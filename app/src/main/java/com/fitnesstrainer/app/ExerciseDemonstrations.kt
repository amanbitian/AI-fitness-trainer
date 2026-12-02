package com.fitnesstrainer.app

internal enum class DemoEquipment {
    NONE, CHAIR, SUPPORT, RACK, DUMBBELL, BARBELL, KETTLEBELL, DOUBLE_KETTLEBELL, KETTLEBELL_HANDLES, PLATE
}

internal data class DemoPoint(val x: Int, val y: Int)
internal data class DemoLimb(val bend: DemoPoint, val end: DemoPoint)

internal data class DemoPose(
    val head: DemoPoint,
    val shoulder: DemoPoint,
    val arm: DemoLimb,
    val hip: DemoPoint,
    val leg: DemoLimb,
    val farArm: DemoLimb? = null,
    val farLeg: DemoLimb? = null,
    val loadGrip: DemoPoint? = null,
    val bellAboveGrip: Boolean = false
)

internal data class DemoFrame(val label: String, val pose: DemoPose, val holdMs: Int = 440, val travelMs: Int = 620)
internal data class DemoSample(val current: DemoFrame, val next: DemoFrame, val fraction: Float) {
    val label get() = if (fraction > 0f) next.label else current.label
}

internal class ExerciseDemo(
    val frames: List<DemoFrame>,
    val equipment: DemoEquipment = DemoEquipment.NONE,
    private val restartAfterLast: Boolean = false
) {
    val lengthMs = frames.sumOf { it.holdMs + it.travelMs }

    fun sample(timeMs: Int): DemoSample {
        var elapsed = timeMs.mod(lengthMs)
        for ((index, current) in frames.withIndex()) {
            val length = current.holdMs + current.travelMs
            if (elapsed < length) {
                val next = frames.getOrNull(index + 1) ?: if (restartAfterLast) current else frames.first()
                val travel = ((elapsed - current.holdMs).toFloat() / current.travelMs).coerceIn(0f, 1f)
                val eased = travel * travel * (3f - 2f * travel)
                return DemoSample(current, next, eased)
            }
            elapsed -= length
        }
        error("Invalid demo duration")
    }
}

internal fun p(x: Int, y: Int) = DemoPoint(x, y)
internal fun limb(bend: DemoPoint, end: DemoPoint) = DemoLimb(bend, end)

// Coordinates in a schematic viewport. Each pose lists head, shoulder, elbow, hand, hip, knee and ankle.
internal fun pose(
    head: DemoPoint, shoulder: DemoPoint, elbow: DemoPoint, hand: DemoPoint,
    hip: DemoPoint, knee: DemoPoint, ankle: DemoPoint, farLeg: DemoLimb? = null
) = DemoPose(head, shoulder, limb(elbow, hand), hip, limb(knee, ankle), farLeg = farLeg)

internal fun step(label: String, pose: DemoPose, holdMs: Int = 440, travelMs: Int = 620) =
    DemoFrame(label, pose, holdMs, travelMs)

internal fun loop(vararg frames: DemoFrame, equipment: DemoEquipment = DemoEquipment.NONE) =
    ExerciseDemo(frames.toList(), equipment)

internal fun sequence(equipment: DemoEquipment, vararg frames: DemoFrame) =
    ExerciseDemo(frames.toList(), equipment, restartAfterLast = true)

private val standing = pose(p(53, 14), p(50, 26), p(50, 42), p(52, 56), p(48, 53), p(49, 70), p(49, 86))
private val squat = pose(p(58, 31), p(53, 42), p(63, 48), p(75, 47), p(39, 64), p(56, 70), p(49, 86))
private val deep = pose(p(58, 47), p(52, 57), p(62, 61), p(73, 57), p(41, 76), p(58, 71), p(49, 86))
private val chairSeated = pose(p(51, 34), p(47, 44), p(57, 53), p(67, 51), p(38, 65), p(56, 67), p(54, 86))
private val chairStanding = pose(p(56, 14), p(53, 26), p(58, 39), p(68, 43), p(53, 53), p(54, 70), p(54, 86))
private val lunge = pose(
    p(58, 32), p(54, 43), p(47, 53), p(44, 63), p(51, 67), p(68, 68), p(67, 86),
    limb(p(39, 84), p(25, 86))
)
private val lungeReady = standing.copy(leg = limb(p(67, 70), p(67, 86)), hip = p(57, 53), farLeg = limb(p(62, 70), p(63, 86)),
    head = p(63, 14), shoulder = p(60, 26), arm = limb(p(59, 43), p(60, 57)))
private val lungeStep = lungeReady.copy(farLeg = limb(p(37, 70), p(25, 86)))
private val floorSeat = pose(
    p(43, 51), p(39, 60), p(31, 73), p(28, 87), p(49, 86), p(65, 69), p(70, 86),
    limb(p(58, 77), p(75, 86))
)
private val halfKneel = pose(
    p(62, 36), p(58, 47), p(62, 59), p(70, 66), p(51, 67), p(68, 68), p(68, 86),
    limb(p(48, 87), p(34, 86))
)
private val riseFromFloor = pose(
    p(65, 28), p(60, 38), p(63, 49), p(73, 55), p(56, 62), p(67, 70), p(68, 86),
    limb(p(50, 76), p(46, 86))
)
private val floorStanding = lungeReady.copy(farLeg = limb(p(63, 70), p(63, 86)))
private val supportGrip = p(78, 56)

private val floorHand = p(76, 87)
private val pushStart = pose(p(80, 52), p(73, 60), p(75, 73), floorHand, p(50, 69), p(34, 78), p(17, 86))
private val pushBottom = pose(p(84, 73), p(77, 78), p(68, 72), floorHand, p(51, 81), p(34, 83), p(17, 86))
private val rackGrip = p(78, 55)
private val inclineStart = pose(p(71, 21), p(64, 30), p(70, 43), rackGrip, p(41, 55), p(28, 70), p(17, 83))
private val inclineBottom = pose(p(79, 40), p(70, 48), p(64, 61), rackGrip, p(44, 65), p(30, 74), p(17, 83))
private val forearmStart = pose(p(79, 56), p(71, 65), p(70, 86), p(84, 87), p(50, 74), p(38, 87), p(24, 83))
private val forearmHold = pose(p(79, 56), p(71, 65), p(70, 86), p(84, 87), p(48, 73), p(31, 79), p(16, 86))

private val rowHang = pose(p(74, 36), p(65, 46), p(65, 57), p(66, 70), p(40, 56), p(51, 70), p(47, 86))
private val rowPull = rowHang.copy(arm = limb(p(48, 42), p(54, 54)))
private val benchArm = limb(p(74, 55), p(81, 65))
private val deadliftSetup = pose(p(64, 41), p(57, 50), p(55, 67), p(51, 84), p(36, 62), p(54, 71), p(47, 86))
private val deadliftKnee = pose(p(65, 30), p(57, 40), p(57, 54), p(56, 69), p(39, 55), p(50, 71), p(47, 86))
private val deadliftStand = standing.copy(arm = limb(p(52, 43), p(54, 60)), leg = limb(p(48, 70), p(47, 86)))
private val barAtShoulders = standing.copy(arm = limb(p(60, 40), p(55, 27)))
private val frontRack = standing.copy(arm = limb(p(66, 31), p(55, 26)))
private val frontSquat = pose(p(54, 38), p(51, 48), p(68, 52), p(56, 48), p(43, 72), p(59, 71), p(49, 86))
private val backRack = standing.copy(arm = limb(p(38, 39), p(48, 26)))
private val cleanExtension = deadliftStand.copy(
    head = p(53, 11), shoulder = p(50, 23), arm = limb(p(54, 36), p(55, 52)),
    hip = p(49, 49), leg = limb(p(48, 67), p(47, 83))
)
private val overhead = standing.copy(arm = limb(p(49, 16), p(48, 6)))
private val dip = pose(p(53, 24), p(50, 36), p(60, 50), p(55, 37), p(48, 61), p(57, 73), p(49, 86))
private val drive = standing.copy(head = p(52, 11), shoulder = p(49, 23), arm = limb(p(59, 32), p(55, 13)),
    hip = p(48, 50), leg = limb(p(49, 68), p(49, 83)))
private val splitJerk = pose(
    p(55, 24), p(51, 34), p(50, 21), p(50, 10), p(50, 59), p(66, 69), p(68, 86),
    limb(p(38, 73), p(27, 85))
)

private val bellHinge = pose(p(73, 40), p(65, 48), p(56, 62), p(43, 70), p(38, 60), p(53, 72), p(49, 86))
private val bellSwing = standing.copy(arm = limb(p(64, 32), p(77, 34)))
private val bellSettled = standing.copy(arm = limb(p(62, 42), p(61, 33)))
private val bellSquat = squat.copy(arm = limb(p(65, 55), p(63, 47)))
private val bellLunge = lunge.copy(arm = limb(p(66, 57), p(65, 48)))
private val bellRelease = standing.copy(arm = limb(p(64, 31), p(73, 25)), loadGrip = p(74, 12))
private val bellCatch = standing.copy(arm = limb(p(62, 39), p(70, 29)))

private val rotationCenter = pose(p(50, 15), p(50, 28), p(65, 41), p(53, 39), p(50, 53), p(61, 69), p(63, 86),
    limb(p(39, 69), p(37, 86))).copy(farArm = limb(p(35, 41), p(47, 39)))
private val rotationLeft = rotationCenter.copy(head = p(45, 15), shoulder = p(44, 27), arm = limb(p(46, 41), p(31, 38)),
    farArm = limb(p(27, 39), p(25, 36)))
private val rotationRight = rotationCenter.copy(head = p(55, 15), shoulder = p(56, 27), arm = limb(p(73, 39), p(75, 36)),
    farArm = limb(p(54, 41), p(69, 38)))
private val haloLeft = rotationCenter.copy(arm = limb(p(53, 18), p(36, 14)), farArm = limb(p(31, 26), p(31, 14)))
private val haloTop = rotationCenter.copy(arm = limb(p(68, 18), p(54, 7)), farArm = limb(p(32, 18), p(46, 7)))
private val haloRight = rotationCenter.copy(arm = limb(p(69, 26), p(69, 14)), farArm = limb(p(47, 18), p(64, 14)))

private val crouch = pose(p(68, 53), p(60, 63), p(69, 74), floorHand, p(39, 63), p(58, 78), p(53, 86),
    limb(p(54, 80), p(47, 86)))
private val stepBack = crouch.copy(farLeg = limb(p(28, 76), p(17, 86)))
private val climberLeft = pushStart.copy(leg = limb(p(61, 75), p(44, 81)), farLeg = pushStart.leg)
private val climberRight = pushStart.copy(farLeg = limb(p(61, 75), p(44, 81)))
private val airborne = pose(p(54, 10), p(51, 22), p(46, 35), p(41, 49), p(49, 49), p(51, 63), p(50, 78))
private val land = pose(p(57, 25), p(53, 37), p(63, 48), p(71, 47), p(43, 61), p(55, 71), p(49, 86))
private val marchBase = standing.copy(farLeg = limb(p(46, 70), p(45, 86)), farArm = limb(p(46, 44), p(43, 55)))
private val marchNear = marchBase.copy(leg = limb(p(68, 56), p(63, 73)), farArm = limb(p(56, 32), p(62, 24)))
private val marchFar = marchBase.copy(farLeg = limb(p(66, 56), p(61, 73)), arm = limb(p(59, 33), p(65, 24)))

internal val exerciseDemos = mapOf(
    "squat" to loop(step("Stand tall", standing), step("Lower with control", squat), step("Stand back up", standing)),
    "deep_squat" to loop(step("Start standing", standing), step("Begin the descent", squat),
        step("Pause at a comfortable depth", deep, 650), step("Stand back up", standing)),
    "chair" to loop(step("Sit with feet planted", chairSeated),
        step("Lean forward", chairSeated.copy(head = p(61, 37), shoulder = p(56, 46)), 260),
        step("Stand with control", chairStanding), step("Return to the seat", chairSeated), equipment = DemoEquipment.CHAIR),
    "assisted_squat" to loop(
        step("Hold the support lightly", standing.copy(arm = limb(p(64, 46), supportGrip))),
        step("Lower within your range", squat.copy(arm = limb(p(67, 52), supportGrip))),
        step("Stand back up", standing.copy(arm = limb(p(64, 46), supportGrip))), equipment = DemoEquipment.SUPPORT),
    "floor_stand" to loop(step("Sit on the floor", floorSeat), step("Shift to half kneeling", halfKneel),
        step("Rise through the lead foot", riseFromFloor), step("Stand tall", floorStanding),
        step("Return to half kneeling", halfKneel), step("Sit down", floorSeat)),
    "floor_supported" to loop(step("Sit beside a stable support", floorSeat), step("Use the support to come to half kneeling", halfKneel.copy(arm = limb(p(69, 55), supportGrip))),
        step("Rise with support", riseFromFloor.copy(arm = limb(p(66, 49), supportGrip))),
        step("Stand tall", floorStanding.copy(arm = limb(p(66, 45), supportGrip))),
        step("Return to half kneeling", halfKneel.copy(arm = limb(p(69, 55), supportGrip))),
        step("Sit down", floorSeat), equipment = DemoEquipment.SUPPORT),
    "curl" to loop(step("Weights down at your sides", standing),
        step("Bend your elbow", standing.copy(arm = limb(p(50, 43), p(62, 29)))),
        step("Lower the weight", standing), equipment = DemoEquipment.DUMBBELL),
    "pushup" to loop(step("Start with arms extended", pushStart), step("Lower your chest", pushBottom), step("Press up", pushStart)),
    "bar_pushup" to loop(step("Grip the secured bar", inclineStart), step("Lower toward the bar", inclineBottom),
        step("Press away from the bar", inclineStart), equipment = DemoEquipment.RACK),
    "row" to loop(step("Support yourself and hinge", rowHang.copy(farArm = benchArm)),
        step("Draw your elbow back", rowPull.copy(farArm = benchArm)), step("Lower the dumbbell", rowHang.copy(farArm = benchArm)),
        equipment = DemoEquipment.DUMBBELL),
    "lunge" to loop(step("Stand with feet together", lungeReady), step("Step back", lungeStep),
        step("Lower with control", lunge), step("Rise and return", lungeReady)),
    "plank" to loop(step("Set up on forearms and knees", forearmStart),
        step("Extend your legs and hold", forearmHold, 2000, 780), step("Lower to your knees", forearmStart)),
    "bar_deadlift" to loop(step("Set up with the bar close", deadliftSetup), step("Lift past the knees", deadliftKnee),
        step("Stand tall", deadliftStand), step("Guide the bar back down", deadliftKnee), step("Reset on the floor", deadliftSetup),
        equipment = DemoEquipment.BARBELL),
    "bar_row" to loop(step("Hinge with the bar hanging", rowHang), step("Draw the bar toward your torso", rowPull),
        step("Lower the bar", rowHang), equipment = DemoEquipment.BARBELL),
    "bar_clean" to sequence(DemoEquipment.BARBELL, step("Set up over the bar", deadliftSetup, 800),
        step("Pull the bar past the knees", deadliftKnee), step("Extend through the hips and knees", cleanExtension, 390, 490),
        step("Receive the bar on the front of your shoulders", frontSquat, 850), step("Stand to recover", frontRack, 1050)),
    "bar_press" to loop(step("Begin at shoulder height", barAtShoulders), step("Press overhead", overhead),
        step("Return to your shoulders", barAtShoulders), equipment = DemoEquipment.BARBELL),
    "bar_push_press" to sequence(DemoEquipment.BARBELL, step("Begin at your shoulders", barAtShoulders),
        step("Dip", dip), step("Drive up", drive, 370, 410), step("Finish overhead", overhead, 930)),
    "bar_jerk" to sequence(DemoEquipment.BARBELL, step("Begin at your shoulders", barAtShoulders),
        step("Dip", dip), step("Drive up", drive, 370, 410), step("Receive in a split stance", splitJerk, 810),
        step("Bring your feet back together", overhead, 930)),
    "bar_back_squat" to loop(step("Bar across your upper back", backRack),
        step("Lower with the bar balanced", squat.copy(arm = limb(p(42, 52), p(51, 40)))),
        step("Stand back up", backRack), equipment = DemoEquipment.BARBELL),
    "bar_front_squat" to loop(step("Bar supported at the front of your shoulders", frontRack),
        step("Lower with elbows up", frontSquat), step("Stand up with control", frontRack), equipment = DemoEquipment.BARBELL),
    "bar_lunge" to loop(
        step("Stand with the bar across your upper back", lungeReady.copy(arm = limb(p(48, 38), p(58, 25)))),
        step("Step back", lungeStep.copy(arm = limb(p(48, 38), p(58, 25)))),
        step("Lower through both knees", lunge.copy(arm = limb(p(44, 55), p(52, 42)))),
        step("Return to standing", lungeReady.copy(arm = limb(p(48, 38), p(58, 25)))), equipment = DemoEquipment.BARBELL),
    "kb_swing" to loop(step("Hinge as the bell passes between your legs", bellHinge),
        step("Stand as the bell swings forward", bellSwing), step("Let the bell return into the hinge", bellHinge),
        equipment = DemoEquipment.KETTLEBELL),
    "kb_squat" to sequence(DemoEquipment.KETTLEBELL, step("Start with a hip hinge", bellHinge),
        step("Swing forward", bellSwing), step("Settle the bell in front of your chest", bellSettled, 680),
        step("Lower into the squat", bellSquat), step("Stand and reset", bellSettled)),
    "kb_lunge" to sequence(DemoEquipment.KETTLEBELL, step("Start with a hip hinge", bellHinge),
        step("Swing forward", bellSwing), step("Settle the bell before stepping", bellSettled, 680),
        step("Step back into the lunge", bellLunge), step("Return to standing", bellSettled)),
    "kb_toss" to sequence(DemoEquipment.KETTLEBELL, step("Start from the hinge", bellHinge),
        step("Swing forward", bellSwing), step("Airborne release", bellRelease, 420, 550),
        step("Receive the bell", bellCatch, 900)),
    "plate_rotate" to loop(step("Hold the plate in front", rotationCenter), step("Turn to one side", rotationLeft),
        step("Return to center", rotationCenter), step("Turn to the other side", rotationRight), equipment = DemoEquipment.PLATE),
    "plate_halo" to loop(step("Start with the plate near your chest", rotationCenter),
        step("Bring the plate around one side", haloLeft), step("Guide the plate behind your head", haloTop),
        step("Bring it around the other side", haloRight), step("Return to the front", rotationCenter),
        step("Reverse around the other side", haloRight), step("Guide it behind your head", haloTop),
        step("Finish the circle", haloLeft), equipment = DemoEquipment.PLATE),
    "mobility" to loop(step("Start upright", rotationCenter), step("Rotate to one side", rotationLeft),
        step("Return to center", rotationCenter), step("Rotate to the other side", rotationRight)),
    "burpee" to loop(step("Start standing", standing), step("Place your hands down", crouch),
        step("Step one foot back", stepBack), step("Reach a high plank", pushStart),
        step("Step forward", stepBack), step("Bring both feet in", crouch), step("Stand tall", standing)),
    "jump_squat" to loop(step("Start in a squat", squat),
        step("Extend and leave the floor", airborne, 240, 470), step("Land and bend your knees", land),
        step("Reset before the next jump", standing)),
    "climbers" to loop(step("Start in a high plank", pushStart), step("Bring one knee forward", climberLeft),
        step("Return to plank", pushStart), step("Bring the other knee forward", climberRight)),
    "high_knees" to loop(step("Start standing", marchBase), step("Lift one knee", marchNear),
        step("Place the foot down", marchBase), step("Lift the other knee", marchFar))
) + kettlebellDemos
