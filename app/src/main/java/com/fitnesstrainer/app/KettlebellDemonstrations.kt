package com.fitnesstrainer.app

private val singleBell = DemoEquipment.KETTLEBELL
private val doubleBell = DemoEquipment.DOUBLE_KETTLEBELL

private fun DemoPose.grip(elbow: DemoPoint, hand: DemoPoint, otherElbow: DemoPoint, otherHand: DemoPoint = hand) =
    copy(arm = limb(elbow, hand), farArm = limb(otherElbow, otherHand))

private fun DemoPose.rack(hand: DemoPoint, elbow: DemoPoint, otherElbow: DemoPoint) =
    grip(elbow, hand, otherElbow).copy(bellAboveGrip = true)

private val tall = pose(p(50, 16), p(50, 28), p(56, 44), p(50, 57), p(50, 53), p(59, 70), p(62, 87),
    limb(p(41, 70), p(38, 87))).grip(p(56, 44), p(50, 57), p(44, 44))
private val rack = tall.rack(p(50, 38), p(62, 47), p(38, 47))
private val press = tall.grip(p(56, 15), p(50, 10), p(44, 15)).copy(bellAboveGrip = true)
private val reach = tall.grip(p(62, 32), p(72, 34), p(57, 32))
private val hinge = pose(p(65, 37), p(58, 46), p(52, 60), p(47, 71), p(36, 60), p(53, 72), p(48, 87),
    limb(p(45, 72), p(37, 87))).grip(p(52, 60), p(47, 71), p(50, 60))
private val swing = tall.grip(p(65, 32), p(77, 34), p(61, 32))
private val catchLeft = tall.grip(p(62, 45), p(45, 57), p(37, 45), p(36, 34))
    .copy(loadGrip = p(36, 34), bellAboveGrip = true)
private val oneArmSwing = tall.grip(p(62, 37), p(75, 36), p(38, 44), p(30, 48))
private val oneArmHinge = hinge.grip(p(52, 60), p(47, 71), p(42, 47), p(30, 54))
private val squat = pose(p(52, 37), p(50, 48), p(56, 62), p(50, 79), p(50, 72), p(65, 68), p(62, 87),
    limb(p(35, 68), p(38, 87))).grip(p(56, 62), p(50, 79), p(44, 62))
private val gobletSquat = squat.rack(p(53, 56), p(64, 63), p(43, 63))
private val highPull = tall.grip(p(68, 35), p(50, 44), p(32, 35))
private val doubleHang = hinge.grip(p(61, 59), p(58, 72), p(49, 59), p(43, 71))
private val doubleRack = tall.grip(p(63, 41), p(64, 31), p(37, 41), p(36, 31)).copy(bellAboveGrip = true)
private val doublePress = tall.grip(p(65, 17), p(66, 7), p(35, 17), p(34, 7)).copy(bellAboveGrip = true)
private val doublePull = tall.grip(p(69, 32), p(63, 41), p(31, 32), p(37, 41))
private val passFront = hinge.grip(p(53, 61), p(53, 73), p(50, 60), p(34, 64))
private val passBehind = hinge.grip(p(51, 61), p(40, 72), p(43, 62), p(39, 73))
private val leftHinge = hinge.grip(p(50, 56), p(33, 56), p(53, 60), p(45, 71)).copy(loadGrip = p(45, 71))
private val leftSwing = tall.grip(p(63, 45), p(72, 50), p(34, 35), p(22, 37)).copy(loadGrip = p(22, 37))
private val rowPull = hinge.grip(p(45, 42), p(46, 54), p(48, 45))

private val forwardLunge = pose(p(58, 39), p(56, 50), p(62, 61), p(59, 55), p(50, 69), p(69, 67), p(69, 87),
    limb(p(37, 85), p(26, 87))).rack(p(59, 55), p(63, 64), p(51, 63))
private val forwardStep = rack.copy(leg = limb(p(61, 68), p(69, 87)), farLeg = limb(p(38, 70), p(32, 87)))
private val crossLunge = forwardLunge.copy(head = p(49, 36), shoulder = p(49, 47), hip = p(45, 66),
    leg = limb(p(39, 65), p(36, 87)), farLeg = limb(p(55, 81), p(66, 87)))
    .rack(p(49, 52), p(61, 61), p(38, 60))
private val halfKneel = forwardLunge.copy(hip = p(50, 66), leg = limb(p(68, 67), p(68, 87)),
    farLeg = limb(p(48, 86), p(33, 86)))
private val chopLow = halfKneel.grip(p(48, 61), p(34, 70), p(38, 61)).copy(bellAboveGrip = false)
private val chopHigh = halfKneel.rack(p(71, 46), p(69, 56), p(58, 58))

private fun DemoPose.haloLeft() =
    rack(p(head.x - 12, head.y + 1), p(head.x + 4, head.y + 1), p(head.x - 18, head.y + 12))

private fun DemoPose.haloBack() =
    rack(p(head.x, head.y - 3), p(head.x + 17, head.y + 3), p(head.x - 17, head.y + 3))

private fun DemoPose.haloRight() =
    rack(p(head.x + 13, head.y + 1), p(head.x + 17, head.y + 12), p(head.x - 3, head.y + 1))

private val seated = pose(p(49, 38), p(49, 49), p(61, 62), p(50, 56), p(48, 85), p(66, 84), p(83, 87),
    limb(p(31, 84), p(15, 87))).rack(p(50, 58), p(61, 65), p(36, 65))
private val kneeling = pose(p(50, 29), p(50, 41), p(60, 55), p(53, 66), p(49, 63), p(53, 87), p(32, 86),
    limb(p(48, 87), p(27, 86))).grip(p(60, 55), p(53, 66), p(42, 55))
private val kneelingRack = kneeling.rack(p(53, 49), p(61, 57), p(40, 56))
private val kneelingReach = kneeling.grip(p(62, 43), p(74, 43), p(58, 43))
private val kneelingPress = kneeling.grip(p(56, 28), p(50, 19), p(44, 28)).copy(bellAboveGrip = true)
private val kneelingBehind = kneeling.grip(p(46, 28), p(38, 42), p(42, 28)).copy(bellAboveGrip = false)

private val pushStart = pose(p(77, 49), p(70, 57), p(70, 70), p(70, 82), p(47, 68), p(31, 77), p(15, 87),
    limb(p(36, 78), p(21, 87))).grip(p(70, 70), p(70, 82), p(80, 70), p(83, 82))
private val pushLow = pushStart.copy(head = p(80, 66), shoulder = p(73, 71), hip = p(47, 80),
    leg = limb(p(31, 83), p(15, 87)), farLeg = limb(p(36, 84), p(21, 87)))
    .grip(p(64, 72), p(70, 82), p(86, 72), p(83, 82))
private val pushTap = pushStart.copy(farArm = limb(p(82, 68), p(70, 59)))
private val pushKnee = pushStart.copy(leg = limb(p(63, 73), p(47, 78)))
private val singleGrip = p(75, 82)
private val narrowStart = pushStart.grip(p(73, 69), singleGrip, p(78, 69)).copy(loadGrip = singleGrip)
private val narrowLow = pushLow.grip(p(64, 73), singleGrip, p(85, 73)).copy(loadGrip = singleGrip)
private val narrowStep = narrowStart.copy(leg = limb(p(61, 75), p(64, 87)), farLeg = limb(p(37, 78), p(23, 87)))
private val crossKnee = narrowStart.copy(farLeg = limb(p(65, 72), p(48, 79)))

private val floorSeat = pose(p(39, 49), p(36, 58), p(27, 72), p(22, 87), p(46, 84), p(65, 74), p(87, 87),
    limb(p(68, 75), p(91, 87))).grip(p(27, 72), p(22, 87), p(33, 73), p(29, 87)).copy(loadGrip = p(78, 82))
private val feetUp = floorSeat.copy(leg = limb(p(63, 64), p(77, 65)), farLeg = limb(p(65, 65), p(81, 65)))
private val feetOtherSide = floorSeat.copy(leg = limb(p(57, 74), p(68, 87)), farLeg = limb(p(58, 75), p(71, 87)))

internal val kettlebellDemos = mapOf(
    "kb_opposite_clean" to sequence(singleBell,
        step("Hinge with one hand on the bell", oneArmHinge),
        step("Swing up and change hands", oneArmSwing.copy(farArm = limb(p(48, 40), p(72, 36)))),
        step("Finish at the opposite shoulder", catchLeft, 800)),
    "kb_swing_high_pull" to sequence(singleBell,
        step("Hinge", hinge), step("First swing", swing), step("Hinge again", hinge),
        step("Second swing", swing), step("Lower into a squat", squat),
        step("Rise and pull toward your chest", highPull, 750)),
    "kb_double_complex" to sequence(doubleBell,
        step("Set up with both bells", doubleHang), step("Clean to your shoulders", doubleRack),
        step("Press overhead", doublePress), step("Lower to your shoulders", doubleRack),
        step("Return to the hang", doubleHang), step("High pull", doublePull), step("Reset in the hang", doubleHang),
        step("Snatch to the overhead position", doublePress, 850), step("Return to your shoulders", doubleRack)),
    "kb_pushup_tap_knee" to loop(
        step("Set up on stable handles", pushStart), step("Lower into a push-up", pushLow), step("Press up", pushStart),
        step("Tap the opposite shoulder", pushTap), step("Return your hand", pushStart),
        step("Do a second push-up", pushLow), step("Press up", pushStart),
        step("Drive one knee forward", pushKnee), equipment = DemoEquipment.KETTLEBELL_HANDLES),
    "kb_figure8_lunge" to sequence(singleBell,
        step("Pass the bell between your legs", passFront), step("Receive it behind the leg", passBehind),
        step("Repeat toward the other leg", leftHinge), step("Bring it to your chest", rack),
        step("Step forward", forwardStep), step("Lower into a lunge", forwardLunge),
        step("Return to standing", rack)),
    "kb_clean_thruster" to sequence(singleBell,
        step("Set up over the bell", squat), step("Clean to chest height", rack),
        step("Lower into a squat", gobletSquat), step("Stand and press", press, 750),
        step("Return the bell to your chest", rack)),
    "kb_gorilla_swing" to loop(step("Hinge with the bell in one hand", oneArmHinge),
        step("Swing with one arm", oneArmSwing), step("Hinge and change hands", leftHinge),
        step("Swing with the other arm", leftSwing), equipment = singleBell),
    "kb_seated_halo" to loop(step("Sit tall with the bell near your chest", seated),
        step("Circle around one side", seated.haloLeft()), step("Guide it behind your head", seated.haloBack()),
        step("Finish around the other side", seated.haloRight()), step("Return to your chest", seated),
        step("Reverse around the other side", seated.haloRight()), step("Pass behind your head", seated.haloBack()),
        step("Finish the circle", seated.haloLeft()), equipment = singleBell),
    "kb_curl_raise" to loop(step("Start with the bell low", tall), step("Curl to your chest", rack),
        step("Reach forward with control", reach), step("Return to your chest", rack),
        step("Lower the bell", tall), equipment = singleBell),
    "kb_kneeling_curl_raise" to loop(step("Kneel tall with the bell low", kneeling),
        step("Curl to your chest", kneelingRack), step("Reach forward with control", kneelingReach),
        step("Return to your chest", kneelingRack), step("Lower the bell", kneeling), equipment = singleBell),
    "kb_bent_row" to loop(step("Hinge with the bell hanging", hinge),
        step("Draw the bell toward your ribs", rowPull), step("Lower the bell under control", hinge), equipment = singleBell),
    "kb_pushup_gorilla" to sequence(singleBell,
        step("Set up in a plank with the bell still", narrowStart), step("Do a push-up", narrowLow),
        step("Press up", narrowStart), step("Step your feet forward", narrowStep),
        step("Bring your feet under you", squat), step("Stand and settle your balance", tall),
        step("Start the hinge", oneArmHinge), step("Swing forward", oneArmSwing),
        step("Set the bell down with control", squat, 800)),
    "seated_lateral_raise" to loop(step("Start on one side of the marker", floorSeat),
        step("Lift both feet together", feetUp), step("Lower on the other side", feetOtherSide),
        step("Lift back over the marker", feetUp), equipment = singleBell),
    "kb_clean_halo" to sequence(singleBell, step("Hinge with the bell low", hinge),
        step("Clean the bell to your chest", rack), step("Circle around one side", rack.haloLeft()),
        step("Pass behind your head", rack.haloBack()), step("Finish the circle", rack.haloRight()),
        step("Return to your chest", rack)),
    "kb_halo_cross_lunge" to sequence(singleBell,
        step("Hold the bell at your chest", rack), step("Begin the halo", rack.haloLeft()),
        step("Pass behind your head", rack.haloBack()), step("Complete the circle", rack.haloRight()),
        step("Settle the bell at your chest", rack), step("Step diagonally back and lower", crossLunge),
        step("Return to standing", rack)),
    "kb_half_kneel_chop" to loop(step("Start low in half kneeling", chopLow),
        step("Move the bell up diagonally", chopHigh), step("Return to the low position", chopLow), equipment = singleBell),
    "kb_pushup_cross_knee" to loop(step("Set up on a stable base", narrowStart), step("Lower into a push-up", narrowLow),
        step("Press back to plank", narrowStart), step("Drive the knee toward the opposite elbow", crossKnee),
        step("Return to plank", narrowStart), equipment = singleBell),
    "kb_american_swing" to loop(step("Hinge with both hands on the bell", hinge),
        step("Swing through chest height", swing), step("Finish overhead with control", press),
        step("Return through chest height", swing), equipment = singleBell),
    "kb_kneeling_pullover" to loop(step("Start kneeling with the bell low", kneeling),
        step("Curl to your chest", kneelingRack), step("Guide the bell overhead", kneelingPress),
        step("Move it behind your head", kneelingBehind), step("Return overhead", kneelingPress),
        step("Return to your chest", kneelingRack), equipment = singleBell),
    "kb_kneeling_triceps" to loop(step("Kneel tall with the bell overhead", kneelingPress),
        step("Bend your elbows", kneelingBehind), step("Extend your elbows", kneelingPress), equipment = singleBell),
    "kb_lunge_halo" to sequence(singleBell,
        step("Hold the bell at your chest", rack), step("Step back into a lunge", halfKneel),
        step("Circle around one side", halfKneel.haloLeft()), step("Pass behind your head", halfKneel.haloBack()),
        step("Finish the circle", halfKneel.haloRight()), step("Settle the bell at your chest", halfKneel),
        step("Rise and reset", rack))
)
