@file:Suppress("LongMethod", "CyclomaticComplexMethod", "MaxLineLength")

package app.kinetic.workout.data.exercise

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup

/**
 * Audit of all 205 shipped definitions. Descriptions are original concise movement summaries.
 * Anatomical cross-checks: https://exrx.net/WeightExercises/LatissimusDorsi/BWUnderhandChinup,
 * CBFrontPulldown in the same directory, BackGeneral/BBBentOverRow,
 * DeltoidPosterior/DBRearLateralRaise, GluteusMaximus/BBHipThrust,
 * RectusAbdominis/BWCrunch, TibialisAnterior/BWReverseCalfRaise, and
 * HipAdductors/LVSeatedHipAdduction, HipFlexors/BWHangingLegRaise,
 * RectusAbdominis/BWSitUp, GluteusMaximus/BBDeadlift, Quadriceps/BBSquat,
 * Quadriceps/DBLunge, Hamstrings/BBStraightLegDeadlift, Hamstrings/BBGoodMorning;
 * butterfly stretch: https://exrx.net/Stretches/HipAdductors/SeatedGroin; also
 * https://exrx.net/Stretches/HipFlexors/KneelingHipFlexor and
 * https://exrx.net/Kinesiology/DeadliftVariations (sumo/adductor magnus), plus
 * https://github.com/yuhonas/free-exercise-db (muscle/force/mechanics, not copied instructions).
 * Frozen as the c914afd refresh baseline: do not edit tags here. When written, BACK covered
 * lats/rhomboids/teres and TRAPS the scapular retractors/depressors. The current taxonomy (LATS =
 * latissimus dorsi/teres major, BACK = rhomboids/middle-lower trapezius, TRAPS = upper trapezius,
 * LOWER_BACK = erectors) is applied afterwards by [BuiltInExerciseCorrections].
 * Tags describe meaningful targets/assistants, not every muscle with incidental EMG activity.
 * Empty secondary sets are intentional for isolated movements without a catalogued assistant.
 */
internal object BuiltInExerciseMetadata {
    fun complete(exercise: Exercise): Exercise {
        val id = exercise.id.removePrefix("builtin-")
        val described = exercise.copy(description = descriptions[id] ?: exercise.description)
        val audited = when (id) {
            "chin-ups", "pull-ups", "lat-pulldown", "close-grip-lat-pulldown",
            "neutral-grip-lat-pulldown", "single-arm-lat-pulldown", "assisted-pull-up", "weighted-pull-up" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.TRAPS),
            )
            "barbell-row", "pendlay-row", "t-bar-row", "meadows-row" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.TRAPS, MuscleGroup.LOWER_BACK),
            )
            "dumbbell-row", "seated-cable-row", "single-arm-cable-row", "wide-grip-cable-row",
            "chest-supported-dumbbell-row", "chest-supported-machine-row", "seal-row" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.TRAPS),
            )
            "inverted-row" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.TRAPS, MuscleGroup.ABS),
            )
            "reverse-fly", "reverse-pec-deck", "reverse-cable-fly" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.BACK, MuscleGroup.TRAPS),
            )
            "face-pull" -> described.copy(mechanicsType = MechanicsType.COMPOUND)
            "pec-deck-machine" -> described.copy(secondaryMuscleGroups = emptySet())
            "shrugs" -> described.copy(secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS))
            "barbell-deadlift" -> described.copy(
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.LOWER_BACK, MuscleGroup.TRAPS, MuscleGroup.FOREARMS),
            )
            "sumo-deadlift" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.LOWER_BACK, MuscleGroup.TRAPS, MuscleGroup.FOREARMS),
            )
            "rack-pull" -> described.copy(
                primaryMuscleGroup = MuscleGroup.LOWER_BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.TRAPS, MuscleGroup.FOREARMS),
            )
            "romanian-deadlift", "dumbbell-romanian-deadlift", "stiff-leg-deadlift" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK, MuscleGroup.FOREARMS),
            )
            "single-leg-deadlift" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK, MuscleGroup.ABS),
            )
            "decline-dumbbell-press", "dumbbell-floor-press", "barbell-floor-press",
            "machine-chest-press", "plate-loaded-chest-press", "dumbbell-squeeze-press" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS),
            )
            "low-high-cable-fly", "high-low-cable-fly" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS),
            )
            "dumbbell-pullover" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.BACK, MuscleGroup.TRICEPS),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
            )
            "straight-arm-pulldown" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS),
            )
            "weighted-push-up" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS, MuscleGroup.ABS),
            )
            "barbell-overhead-press" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.TRAPS, MuscleGroup.ABS),
            )
            "dumbbell-shoulder-press", "arnold-press", "machine-shoulder-press", "seated-barbell-press" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.TRAPS),
                description = if (id == "arnold-press") {
                    "Dumbbell shoulder press rotating from palms facing the body to palms facing forward."
                } else {
                    described.description
                },
            )
            "push-press" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.QUADS, MuscleGroup.GLUTES, MuscleGroup.TRAPS, MuscleGroup.ABS),
            )
            "single-arm-landmine-press" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.CHEST, MuscleGroup.TRICEPS, MuscleGroup.ABS),
            )
            "lateral-raise", "cable-lateral-raise", "machine-lateral-raise", "leaning-dumbbell-lateral-raise",
            "front-raise", "cable-front-raise" -> described.copy(secondaryMuscleGroups = setOf(MuscleGroup.TRAPS))
            "preacher-curl", "concentration-curl", "spider-curl", "bayesian-cable-curl",
            "barbell-drag-curl", "cable-preacher-curl", "machine-biceps-curl" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
            )
            "wrist-roller" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.WRIST_ROLLER),
            )
            "farmers-carry" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.TRAPS, MuscleGroup.ABS, MuscleGroup.OBLIQUES, MuscleGroup.QUADS, MuscleGroup.GLUTES),
                category = ExerciseCategory.STRONGMAN,
            )
            "suitcase-carry" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS, MuscleGroup.ABS, MuscleGroup.TRAPS, MuscleGroup.QUADS, MuscleGroup.GLUTES),
                category = ExerciseCategory.STRONGMAN,
            )
            "box-squat" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.LOWER_BACK),
            )
            "front-squat" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.ABS, MuscleGroup.LOWER_BACK, MuscleGroup.TRAPS),
            )
            "overhead-squat" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.SHOULDERS, MuscleGroup.TRAPS, MuscleGroup.ABS, MuscleGroup.LOWER_BACK),
            )
            "sissy-squat" -> described.copy(secondaryMuscleGroups = emptySet())
            "leg-curl-lying", "leg-curl-seated" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.CALVES),
            )
            "nordic-curl" -> described.copy(secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.CALVES))
            "glute-ham-raise" -> described.copy(
                description = "Knee flexion and hip extension on a glute-ham developer target the hamstrings and glutes.",
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.CALVES, MuscleGroup.LOWER_BACK),
            )
            "hip-thrust" -> described.copy(
                mechanicsType = MechanicsType.ISOLATION,
                secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS, MuscleGroup.QUADS),
            )
            "cable-kickback" -> described.copy(secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS))
            "machine-hip-adduction", "butterfly-stretch" -> described.copy(primaryMuscleGroup = MuscleGroup.ADDUCTORS)
            "tibialis-raise" -> described.copy(primaryMuscleGroup = MuscleGroup.TIBIALIS_ANTERIOR)
            "crunch", "cable-crunch", "reverse-crunch" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES),
                forceType = ForceType.PULL,
            )
            "sit-up", "decline-sit-up" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES, MuscleGroup.HIP_FLEXORS),
                forceType = ForceType.PULL,
            )
            "hanging-leg-raise" -> described.copy(
                description = "Raise the legs and curl the pelvis toward the ribs while hanging to train the abdominals and hip flexors.",
                secondaryMuscleGroups = setOf(MuscleGroup.HIP_FLEXORS, MuscleGroup.OBLIQUES, MuscleGroup.FOREARMS),
            )
            "captains-chair-knee-raise" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.HIP_FLEXORS, MuscleGroup.OBLIQUES),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
            )
            "dragon-flag", "russian-twist", "cable-wood-chop" -> described.copy(forceType = ForceType.PULL)
            "bicycle-crunch" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES, MuscleGroup.HIP_FLEXORS),
                forceType = ForceType.PULL,
            )
            "dead-bug", "hollow-body-hold" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES, MuscleGroup.HIP_FLEXORS),
            )
            "mountain-climber" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.HIP_FLEXORS),
            )
            "side-plank" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.ABS, MuscleGroup.GLUTES, MuscleGroup.SHOULDERS),
            )
            "bird-dog" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES, MuscleGroup.LOWER_BACK, MuscleGroup.GLUTES, MuscleGroup.SHOULDERS),
            )
            "ab-rollout" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES, MuscleGroup.BACK, MuscleGroup.SHOULDERS),
            )
            "thruster" -> described.copy(category = ExerciseCategory.STRENGTH)
            "clean-and-press" -> described.copy(
                secondaryMuscleGroups = described.secondaryMuscleGroups + setOf(MuscleGroup.TRICEPS, MuscleGroup.TRAPS, MuscleGroup.LOWER_BACK),
            )
            "snatch" -> described.copy(
                secondaryMuscleGroups = described.secondaryMuscleGroups + setOf(MuscleGroup.HAMSTRINGS, MuscleGroup.TRAPS, MuscleGroup.LOWER_BACK),
            )
            "kettlebell-swing" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK, MuscleGroup.ABS, MuscleGroup.FOREARMS),
            )
            "treadmill-run", "stationary-bike", "outdoor-cycling" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.CALVES),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                equipment = setOf(if (id == "outdoor-cycling") Equipment.BICYCLE else Equipment.MACHINE),
            )
            "walking" -> described.copy(
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.CALVES),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
            )
            "stair-climber", "sled-push" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.CALVES),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                equipment = if (id == "sled-push") setOf(Equipment.SLED) else described.equipment,
            )
            "elliptical", "assault-bike", "swimming", "battle-ropes" -> described.copy(
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                equipment = if (id == "battle-ropes") setOf(Equipment.BATTLE_ROPES) else described.equipment,
            )
            "jump-rope" -> described.copy(equipment = setOf(Equipment.JUMP_ROPE))
            "ski-erg" -> described.copy(
                secondaryMuscleGroups = setOf(MuscleGroup.BACK, MuscleGroup.TRICEPS, MuscleGroup.ABS),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
            )
            "hip-flexor-stretch" -> described.copy(
                primaryMuscleGroup = MuscleGroup.HIP_FLEXORS,
                secondaryMuscleGroups = emptySet(),
            )
            "thoracic-rotation" -> described.copy(forceType = ForceType.PULL)
            else -> described
        }
        // Adductor magnus meaningfully assists loaded hip extension, not only wide-stance adduction.
        // Do not blanket-tag abductors, isolated knee extensions/curls or static core work.
        return when (id) {
            "barbell-deadlift", "sumo-deadlift", "romanian-deadlift", "dumbbell-romanian-deadlift",
            "stiff-leg-deadlift", "good-morning", "barbell-back-squat", "front-squat", "goblet-squat",
            "leg-press", "hack-squat", "sumo-squat", "belt-squat", "smith-back-squat", "pendulum-squat",
            "box-squat", "zercher-squat", "overhead-squat", "pistol-squat", "heel-elevated-squat",
            "bulgarian-split-squat", "lunges", "step-ups", "lateral-lunge", "curtsy-lunge", "reverse-lunge",
            "split-squat", "smith-split-squat", "cable-lunge" -> audited.copy(
                secondaryMuscleGroups = audited.secondaryMuscleGroups + MuscleGroup.ADDUCTORS,
            )
            else -> audited
        }
    }

    private val descriptions = mapOf(
        "smith-bench-press" to "Flat bench press using a Smith machine targets the chest, triceps and front deltoids.",
        "smith-incline-press" to "Incline bench press on a Smith machine emphasizes the upper chest.",
        "decline-dumbbell-press" to "Dumbbell pressing on a declined bench emphasizes the lower chest.",
        "dumbbell-floor-press" to "Press dumbbells while lying on the floor, limiting the bottom range of the chest press.",
        "barbell-floor-press" to "Press a barbell from the floor with the upper arms resting briefly between repetitions.",
        "machine-chest-press" to "Seated machine pressing trains the chest with assistance from the triceps and front deltoids.",
        "plate-loaded-chest-press" to "Chest pressing on a plate-loaded machine follows its guided arm path.",
        "low-high-cable-fly" to "Bring low cable handles upward and together to emphasize the upper chest.",
        "high-low-cable-fly" to "Bring high cable handles downward and together to emphasize the lower chest.",
        "dumbbell-squeeze-press" to "Press two dumbbells together throughout a bench press to maintain chest tension.",
        "dumbbell-pullover" to "Lower a dumbbell behind the head and pull it over the chest, using the chest and lats.",
        "weighted-push-up" to "Push-ups with added resistance train the chest and triceps while the trunk stays braced.",
        "chest-supported-dumbbell-row" to "Row dumbbells with the chest supported on an incline bench to train the back without an unsupported hip hinge.",
        "chest-supported-machine-row" to "Row machine handles against a chest pad to train the back and scapular retractors.",
        "single-arm-cable-row" to "Pull a cable handle toward the torso with one arm, keeping the trunk controlled.",
        "wide-grip-cable-row" to "Row a wide cable handle toward the torso to emphasize the upper back and rear deltoids.",
        "straight-arm-pulldown" to "Pull a high cable handle toward the thighs with nearly straight elbows to isolate shoulder extension by the lats.",
        "close-grip-lat-pulldown" to "Pull a close-grip cable handle toward the upper chest to train the lats and elbow flexors.",
        "neutral-grip-lat-pulldown" to "Pull a cable handle downward with palms facing each other to train the lats and elbow flexors.",
        "single-arm-lat-pulldown" to "Pull a high cable handle downward with one arm to train each side of the lats.",
        "seal-row" to "Row a barbell while lying face down on a raised flat bench with the chest fully supported.",
        "meadows-row" to "Row the loaded end of a landmine barbell with one arm from a hinged stance.",
        "inverted-row" to "Pull the chest toward a fixed bar while maintaining a straight, braced body.",
        "assisted-pull-up" to "A counterweighted machine reduces bodyweight resistance during an overhand pull-up.",
        "weighted-pull-up" to "An overhand pull-up with added resistance trains the lats, elbow flexors and scapular muscles.",
        "rack-pull" to "Pull a barbell from elevated supports using hip extension and a braced back.",
        "seated-barbell-press" to "Press a barbell overhead from a seated position to train the deltoids and triceps.",
        "push-press" to "Use a short knee and hip drive to assist a barbell press overhead.",
        "single-arm-landmine-press" to "Press one end of an anchored barbell upward and forward with one arm.",
        "machine-lateral-raise" to "Raise the upper arms sideways against machine resistance to train the lateral deltoids.",
        "leaning-dumbbell-lateral-raise" to "Lean away from a support while raising a dumbbell sideways to train the lateral deltoid.",
        "cable-front-raise" to "Raise a low cable handle forward to train the anterior deltoid.",
        "reverse-pec-deck" to "Open the arms against a reverse fly machine to train the rear deltoids and scapular retractors.",
        "reverse-cable-fly" to "Pull crossed cable handles apart to train the rear deltoids and scapular retractors.",
        "dumbbell-y-raise" to "Raise dumbbells diagonally into a Y shape to train the deltoids and lower trapezius.",
        "cable-y-raise" to "Raise cable handles diagonally into a Y shape to train the deltoids and lower trapezius.",
        "spider-curl" to "Curl dumbbells with the chest supported and upper arms hanging forward to train the biceps.",
        "bayesian-cable-curl" to "Curl a low cable handle with the upper arm behind the torso to load the lengthened biceps.",
        "barbell-drag-curl" to "Curl a barbell close to the torso while allowing the elbows to travel backward.",
        "reverse-barbell-curl" to "Curl a barbell with an overhand grip to emphasize the brachioradialis and elbow flexors.",
        "zottman-curl" to "Curl dumbbells with palms up, then lower with palms down to train the biceps and forearms.",
        "cross-body-hammer-curl" to "Curl a dumbbell toward the opposite shoulder with a neutral grip.",
        "cable-preacher-curl" to "Curl a cable handle with the upper arms supported on a preacher pad.",
        "machine-biceps-curl" to "Flex the elbows against a guided curl machine to train the biceps.",
        "jm-press" to "Lower a barbell toward the upper chest with a narrow grip, combining a press and elbow extension.",
        "tate-press" to "Extend the elbows with dumbbells above the chest, keeping the upper arms flared.",
        "single-arm-triceps-pushdown" to "Extend one elbow downward against a high cable to isolate the triceps.",
        "reverse-grip-pushdown" to "Extend the elbows downward using an underhand cable grip to train the triceps.",
        "cross-body-cable-extension" to "Extend one elbow across the body against cable resistance to train the triceps.",
        "machine-triceps-extension" to "Extend the elbows against a guided machine to isolate the triceps.",
        "barbell-wrist-curl" to "Flex the wrists with a palms-up barbell grip and supported forearms.",
        "reverse-wrist-curl" to "Extend the wrists with a palms-down barbell grip and supported forearms.",
        "wrist-roller" to "Wind a weighted rope around a wrist-roller handle to train wrist flexors, extensors and grip.",
        "farmers-carry" to "Walk with a heavy dumbbell in each hand, maintaining grip and an upright, braced trunk.",
        "belt-squat" to "Squat with resistance suspended from a hip belt to train the quads and glutes.",
        "smith-back-squat" to "Squat with a Smith machine bar across the upper back to train the quads and glutes.",
        "pendulum-squat" to "Squat on a pivoting machine with the back supported to train the quads and glutes.",
        "box-squat" to "Squat to a box with a barbell on the back, then stand using the quads and glutes.",
        "zercher-squat" to "Squat while holding a barbell in the elbow creases and bracing the trunk.",
        "overhead-squat" to "Squat while stabilizing a barbell overhead to train the legs and overhead support.",
        "pistol-squat" to "Squat on one leg while holding the other leg forward to train unilateral leg strength.",
        "heel-elevated-squat" to "Squat with the heels raised and a dumbbell held in front to emphasize the quads.",
        "lateral-lunge" to "Step sideways and bend the leading knee to train the quads, glutes and inner thigh.",
        "curtsy-lunge" to "Step one leg diagonally behind the other and lower into a lunge to train the glutes and quads.",
        "reverse-lunge" to "Step backward and lower the rear knee while the front leg drives the return to standing.",
        "split-squat" to "Lower and raise the body in a stationary split stance while holding dumbbells.",
        "smith-split-squat" to "Perform a stationary split squat with resistance from a Smith machine bar.",
        "cable-lunge" to "Lunge against cable resistance to train the quads and glutes.",
        "dumbbell-romanian-deadlift" to "Hinge at the hips with dumbbells and softly bent knees to train the hamstrings and glutes.",
        "stiff-leg-deadlift" to "Hinge with a barbell and nearly straight knees to emphasize the hamstrings.",
        "cable-pull-through" to "Extend the hips against a cable pulled between the legs to train the glutes and hamstrings.",
        "back-extension" to "Raise the torso on a back-extension bench using controlled hip and spinal extension.",
        "reverse-hyperextension" to "Raise the legs behind the body with the torso supported to train hip extensors.",
        "machine-hip-abduction" to "Move the thighs outward against machine resistance to train the gluteal hip abductors.",
        "machine-hip-adduction" to "Bring the thighs together against machine resistance to train the inner-thigh adductors.",
        "cable-hip-abduction" to "Move one leg sideways against cable resistance to train the gluteal hip abductors.",
        "clamshell" to "Open the upper knee while side-lying with bent legs and a resistance band to train the gluteal hip rotators.",
        "fire-hydrant" to "Lift one bent knee sideways from all fours to train the gluteal hip abductors.",
        "calf-press-leg-press" to "Push a leg-press platform away by pointing the ankles while keeping the knees still.",
        "tibialis-raise" to "Keep the heels planted and raise the forefeet toward the shins to train the tibialis anterior.",
        "sit-up" to "Raise the torso from lying to sitting using trunk flexion and the hip flexors.",
        "decline-sit-up" to "Perform a sit-up on a declined bench using the abdominals and hip flexors.",
        "reverse-crunch" to "Curl the pelvis toward the ribs while lying down to train the abdominals.",
        "dead-bug" to "Alternate opposite arm and leg extensions while maintaining a braced trunk and steady pelvis.",
        "bird-dog" to "Extend an opposite arm and leg from all fours while keeping the trunk stable.",
        "side-plank" to "Hold the body sideways on one forearm to resist lateral trunk bending.",
        "hollow-body-hold" to "Hold the shoulders and legs off the floor while keeping the lower back supported and the abdominals braced.",
        "pallof-press" to "Press a cable handle away from the chest while resisting rotation of the trunk.",
        "cable-wood-chop" to "Pull a cable handle diagonally across the body using controlled trunk rotation.",
        "captains-chair-knee-raise" to "Raise the knees and curl the pelvis while the forearms support the body on a vertical knee-raise station.",
        "dragon-flag" to "Raise and lower a straight, braced body while the shoulders stay supported on a bench.",
        "suitcase-carry" to "Walk with a dumbbell in one hand while resisting sideways bending of the trunk.",
        "walking" to "Walk at a steady pace using the legs for propulsion and support.",
        "elliptical" to "Move the legs and handles through an elliptical trainer's guided cycle for low-impact cardio.",
        "stair-climber" to "Climb continuously on a stair machine to train leg-driven cardio endurance.",
        "assault-bike" to "Pedal and push-pull moving handles against an air bike's fan resistance.",
        "ski-erg" to "Pull overhead ergometer handles downward using the lats, triceps and trunk.",
        "swimming" to "Swim laps using coordinated arm strokes and leg kicks for whole-body cardio.",
        "outdoor-cycling" to "Pedal an outdoor bicycle using the quads, glutes, hamstrings and calves.",
        "battle-ropes" to "Create repeated waves in heavy anchored ropes using the arms and a braced trunk.",
        "sled-push" to "Drive a weighted sled forward using repeated leg extension and a braced upper body.",
        "calf-stretch" to "Hold a heel down while leaning forward to lengthen the calf muscles.",
        "chest-stretch" to "Hold an arm against a doorway and gently turn away to lengthen the chest.",
        "lat-stretch" to "Reach the arms forward on a support and sit the hips back to lengthen the lats.",
        "triceps-stretch" to "Hold a bent elbow overhead to lengthen the triceps.",
        "pigeon-stretch" to "Fold one leg in front and extend the other behind to stretch the front hip's gluteal rotators.",
        "butterfly-stretch" to "Sit with the soles together and let the knees move outward to stretch the inner-thigh adductors.",
        "childs-pose" to "Sit the hips toward the heels with the arms extended to gently lengthen the back and lats.",
        "thoracic-rotation" to "Rotate the upper trunk through an open-book stretch to improve thoracic mobility.",
    )
}
