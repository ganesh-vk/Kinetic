@file:Suppress("LongMethod", "MagicNumber", "MaxLineLength")

package app.kinetic.workout.data.exercise

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ForceType
import app.kinetic.workout.domain.model.MechanicsType
import app.kinetic.workout.domain.model.MuscleGroup

internal object BuiltInExerciseExpansion {
    val exercises = listOf(
        // Chest
        exercise("smith-bench-press", "Smith Machine Bench Press", "Smith Bench Press", primary = MuscleGroup.CHEST, equipment = Equipment.SMITH_MACHINE, secondary = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS)),
        exercise("smith-incline-press", "Smith Machine Incline Press", "Incline Smith Press", primary = MuscleGroup.CHEST, equipment = Equipment.SMITH_MACHINE, secondary = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS)),
        exercise("decline-dumbbell-press", "Decline Dumbbell Press", "Decline DB Bench Press", primary = MuscleGroup.CHEST, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.TRICEPS)),
        exercise("dumbbell-floor-press", "Dumbbell Floor Press", "DB Floor Press", primary = MuscleGroup.CHEST, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.TRICEPS)),
        exercise("barbell-floor-press", "Barbell Floor Press", "Floor Press (Barbell)", primary = MuscleGroup.CHEST, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.TRICEPS)),
        exercise("machine-chest-press", "Machine Chest Press", "Seated Chest Press", primary = MuscleGroup.CHEST, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.TRICEPS)),
        exercise("plate-loaded-chest-press", "Plate-Loaded Chest Press", "Hammer Strength Chest Press", primary = MuscleGroup.CHEST, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.TRICEPS)),
        exercise("low-high-cable-fly", "Low-to-High Cable Fly", "Low Cable Crossover", primary = MuscleGroup.CHEST, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("high-low-cable-fly", "High-to-Low Cable Fly", "High Cable Crossover", primary = MuscleGroup.CHEST, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("dumbbell-squeeze-press", "Dumbbell Squeeze Press", "Hex Press", primary = MuscleGroup.CHEST, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.TRICEPS)),
        exercise("dumbbell-pullover", "Dumbbell Pullover", "DB Pullover", primary = MuscleGroup.CHEST, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.BACK)),
        exercise("weighted-push-up", "Weighted Push-up", "Loaded Push-up", primary = MuscleGroup.CHEST, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS)),

        // Back
        exercise("chest-supported-dumbbell-row", "Chest-Supported Dumbbell Row", "Incline DB Row", primary = MuscleGroup.BACK, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("chest-supported-machine-row", "Chest-Supported Machine Row", "Machine Chest-Supported Row", primary = MuscleGroup.BACK, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("single-arm-cable-row", "Single-Arm Cable Row", "One-Arm Cable Row", primary = MuscleGroup.BACK, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("wide-grip-cable-row", "Wide-Grip Cable Row", "Wide Seated Row", primary = MuscleGroup.BACK, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.BICEPS, MuscleGroup.SHOULDERS)),
        exercise("straight-arm-pulldown", "Straight-Arm Pulldown", "Cable Pullover", primary = MuscleGroup.BACK, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("close-grip-lat-pulldown", "Close-Grip Lat Pulldown", "Close-Grip Pulldown", primary = MuscleGroup.BACK, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("neutral-grip-lat-pulldown", "Neutral-Grip Lat Pulldown", "Neutral Pulldown", primary = MuscleGroup.BACK, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("single-arm-lat-pulldown", "Single-Arm Lat Pulldown", "One-Arm Pulldown", primary = MuscleGroup.BACK, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("seal-row", "Seal Row", "Bench-Supported Barbell Row", primary = MuscleGroup.BACK, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("meadows-row", "Meadows Row", "Landmine Row", primary = MuscleGroup.BACK, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("inverted-row", "Inverted Row", "Body Row", primary = MuscleGroup.BACK, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("assisted-pull-up", "Assisted Pull-up", "Machine-Assisted Pull-up", primary = MuscleGroup.BACK, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("weighted-pull-up", "Weighted Pull-up", "Loaded Pull-up", primary = MuscleGroup.BACK, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.BICEPS)),
        exercise("rack-pull", "Rack Pull", "Block Pull", primary = MuscleGroup.BACK, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.TRAPS)),

        // Shoulders and traps
        exercise("seated-barbell-press", "Seated Barbell Shoulder Press", "Seated Barbell OHP", primary = MuscleGroup.SHOULDERS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.TRICEPS)),
        exercise("push-press", "Push Press", "Barbell Push Press", primary = MuscleGroup.SHOULDERS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.TRICEPS, MuscleGroup.QUADS), category = ExerciseCategory.OLYMPIC_WEIGHTLIFTING),
        exercise("single-arm-landmine-press", "Single-Arm Landmine Press", "One-Arm Landmine Press", primary = MuscleGroup.SHOULDERS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.CHEST, MuscleGroup.TRICEPS)),
        exercise("machine-lateral-raise", "Machine Lateral Raise", "Lateral Raise Machine", primary = MuscleGroup.SHOULDERS, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION),
        exercise("leaning-dumbbell-lateral-raise", "Leaning Dumbbell Lateral Raise", "Leaning Side Raise", primary = MuscleGroup.SHOULDERS, equipment = Equipment.DUMBBELL, mechanics = MechanicsType.ISOLATION),
        exercise("cable-front-raise", "Cable Front Raise", "Front Cable Raise", primary = MuscleGroup.SHOULDERS, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("reverse-pec-deck", "Reverse Pec Deck", "Rear Delt Machine Fly", primary = MuscleGroup.SHOULDERS, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION),
        exercise("reverse-cable-fly", "Reverse Cable Fly", "Cable Rear Delt Fly", primary = MuscleGroup.SHOULDERS, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("dumbbell-y-raise", "Dumbbell Y-Raise", "Incline Y Raise", primary = MuscleGroup.SHOULDERS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.TRAPS), mechanics = MechanicsType.ISOLATION),
        exercise("cable-y-raise", "Cable Y-Raise", "Cable Y Raise", primary = MuscleGroup.SHOULDERS, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.TRAPS), mechanics = MechanicsType.ISOLATION),

        // Arms and forearms
        exercise("spider-curl", "Spider Curl", "Spider Biceps Curl", primary = MuscleGroup.BICEPS, equipment = Equipment.DUMBBELL, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("bayesian-cable-curl", "Bayesian Cable Curl", "Behind-the-Body Cable Curl", primary = MuscleGroup.BICEPS, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("barbell-drag-curl", "Barbell Drag Curl", "Drag Curl", primary = MuscleGroup.BICEPS, equipment = Equipment.BARBELL, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("reverse-barbell-curl", "Reverse Barbell Curl", "Pronated Barbell Curl", primary = MuscleGroup.FOREARMS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.BICEPS), mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("zottman-curl", "Zottman Curl", "Dumbbell Zottman Curl", primary = MuscleGroup.BICEPS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.FOREARMS), mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("cross-body-hammer-curl", "Cross-Body Hammer Curl", "Pinwheel Curl", primary = MuscleGroup.BICEPS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.FOREARMS), mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("cable-preacher-curl", "Cable Preacher Curl", "Preacher Curl (Cable)", primary = MuscleGroup.BICEPS, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("machine-biceps-curl", "Machine Biceps Curl", "Biceps Curl Machine", primary = MuscleGroup.BICEPS, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("jm-press", "JM Press", "Barbell JM Press", primary = MuscleGroup.TRICEPS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.CHEST)),
        exercise("tate-press", "Tate Press", "Dumbbell Tate Press", primary = MuscleGroup.TRICEPS, equipment = Equipment.DUMBBELL, mechanics = MechanicsType.ISOLATION),
        exercise("single-arm-triceps-pushdown", "Single-Arm Triceps Pushdown", "One-Arm Cable Pushdown", primary = MuscleGroup.TRICEPS, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("reverse-grip-pushdown", "Reverse-Grip Triceps Pushdown", "Underhand Pushdown", primary = MuscleGroup.TRICEPS, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("cross-body-cable-extension", "Cross-Body Cable Triceps Extension", "Cross-Body Triceps Extension", primary = MuscleGroup.TRICEPS, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("machine-triceps-extension", "Machine Triceps Extension", "Triceps Extension Machine", primary = MuscleGroup.TRICEPS, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION),
        exercise("barbell-wrist-curl", "Barbell Wrist Curl", "Wrist Curl (Barbell)", primary = MuscleGroup.FOREARMS, equipment = Equipment.BARBELL, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("reverse-wrist-curl", "Reverse Wrist Curl", "Wrist Extension Curl", primary = MuscleGroup.FOREARMS, equipment = Equipment.BARBELL, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("wrist-roller", "Wrist Roller", "Forearm Wrist Roller", primary = MuscleGroup.FOREARMS, equipment = Equipment.NONE, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("farmers-carry", "Farmer's Carry", "Farmer Walk", primary = MuscleGroup.FOREARMS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.TRAPS, MuscleGroup.ABS), force = ForceType.STATIC),

        // Legs and glutes
        exercise("belt-squat", "Belt Squat", "Hip Belt Squat", primary = MuscleGroup.QUADS, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("smith-back-squat", "Smith Machine Back Squat", "Smith Squat", primary = MuscleGroup.QUADS, equipment = Equipment.SMITH_MACHINE, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("pendulum-squat", "Pendulum Squat", "Pendulum Squat Machine", primary = MuscleGroup.QUADS, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("box-squat", "Box Squat", "Barbell Box Squat", primary = MuscleGroup.QUADS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS)),
        exercise("zercher-squat", "Zercher Squat", "Barbell Zercher Squat", primary = MuscleGroup.QUADS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.GLUTES, MuscleGroup.ABS)),
        exercise("overhead-squat", "Overhead Squat", "Barbell Overhead Squat", primary = MuscleGroup.QUADS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.GLUTES, MuscleGroup.SHOULDERS), category = ExerciseCategory.OLYMPIC_WEIGHTLIFTING),
        exercise("pistol-squat", "Pistol Squat", "Single-Leg Bodyweight Squat", primary = MuscleGroup.QUADS, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("heel-elevated-squat", "Heel-Elevated Squat", "Cyclist Squat", primary = MuscleGroup.QUADS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("lateral-lunge", "Lateral Lunge", "Side Lunge", primary = MuscleGroup.QUADS, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("curtsy-lunge", "Curtsy Lunge", "Cross-Back Lunge", primary = MuscleGroup.GLUTES, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.QUADS)),
        exercise("reverse-lunge", "Reverse Lunge", "Backward Lunge", primary = MuscleGroup.QUADS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("split-squat", "Split Squat", "Static Lunge", primary = MuscleGroup.QUADS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("smith-split-squat", "Smith Machine Split Squat", "Smith Split Squat", primary = MuscleGroup.QUADS, equipment = Equipment.SMITH_MACHINE, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("cable-lunge", "Cable Lunge", "Lunge (Cable)", primary = MuscleGroup.QUADS, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.GLUTES)),
        exercise("dumbbell-romanian-deadlift", "Dumbbell Romanian Deadlift", "Dumbbell RDL", primary = MuscleGroup.HAMSTRINGS, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK), force = ForceType.PULL),
        exercise("stiff-leg-deadlift", "Stiff-Leg Deadlift", "Barbell Stiff-Leg Deadlift", primary = MuscleGroup.HAMSTRINGS, equipment = Equipment.BARBELL, secondary = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK), force = ForceType.PULL),
        exercise("cable-pull-through", "Cable Pull-Through", "Rope Pull-Through", primary = MuscleGroup.GLUTES, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.HAMSTRINGS), force = ForceType.PULL),
        exercise("back-extension", "Back Extension", "Hyperextension", primary = MuscleGroup.LOWER_BACK, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS), force = ForceType.PULL),
        exercise("reverse-hyperextension", "Reverse Hyperextension", "Reverse Hyper", primary = MuscleGroup.GLUTES, equipment = Equipment.MACHINE, secondary = setOf(MuscleGroup.HAMSTRINGS, MuscleGroup.LOWER_BACK), force = ForceType.PULL),
        exercise("machine-hip-abduction", "Machine Hip Abduction", "Hip Abductor Machine", primary = MuscleGroup.GLUTES, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION),
        exercise("machine-hip-adduction", "Machine Hip Adduction", "Hip Adductor Machine", primary = MuscleGroup.QUADS, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),
        exercise("cable-hip-abduction", "Cable Hip Abduction", "Standing Cable Abduction", primary = MuscleGroup.GLUTES, equipment = Equipment.CABLE, mechanics = MechanicsType.ISOLATION),
        exercise("clamshell", "Clamshell", "Side-Lying Clamshell", primary = MuscleGroup.GLUTES, equipment = Equipment.BANDS, mechanics = MechanicsType.ISOLATION),
        exercise("fire-hydrant", "Fire Hydrant", "Quadruped Hip Abduction", primary = MuscleGroup.GLUTES, equipment = Equipment.BODYWEIGHT, mechanics = MechanicsType.ISOLATION),
        exercise("calf-press-leg-press", "Calf Press on Leg Press", "Leg Press Calf Raise", primary = MuscleGroup.CALVES, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION),
        exercise("tibialis-raise", "Tibialis Raise", "Toe Raise", primary = MuscleGroup.CALVES, equipment = Equipment.BODYWEIGHT, mechanics = MechanicsType.ISOLATION, force = ForceType.PULL),

        // Core
        exercise("sit-up", "Sit-up", "Bodyweight Sit-up", primary = MuscleGroup.ABS, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.OBLIQUES)),
        exercise("decline-sit-up", "Decline Sit-up", "Decline Bench Sit-up", primary = MuscleGroup.ABS, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.OBLIQUES)),
        exercise("reverse-crunch", "Reverse Crunch", "Lying Reverse Crunch", primary = MuscleGroup.ABS, equipment = Equipment.BODYWEIGHT, mechanics = MechanicsType.ISOLATION),
        exercise("dead-bug", "Dead Bug", "Dead Bug Exercise", primary = MuscleGroup.ABS, equipment = Equipment.BODYWEIGHT, force = ForceType.STATIC),
        exercise("bird-dog", "Bird Dog", "Quadruped Bird Dog", primary = MuscleGroup.ABS, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.LOWER_BACK, MuscleGroup.GLUTES), force = ForceType.STATIC),
        exercise("side-plank", "Side Plank", "Oblique Plank", primary = MuscleGroup.OBLIQUES, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.ABS), force = ForceType.STATIC, trackingType = ExerciseTrackingType.DURATION),
        exercise("hollow-body-hold", "Hollow Body Hold", "Hollow Hold", primary = MuscleGroup.ABS, equipment = Equipment.BODYWEIGHT, force = ForceType.STATIC, trackingType = ExerciseTrackingType.DURATION),
        exercise("pallof-press", "Pallof Press", "Cable Anti-Rotation Press", primary = MuscleGroup.OBLIQUES, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.ABS), force = ForceType.STATIC),
        exercise("cable-wood-chop", "Cable Wood Chop", "Cable Chop", primary = MuscleGroup.OBLIQUES, equipment = Equipment.CABLE, secondary = setOf(MuscleGroup.ABS)),
        exercise("captains-chair-knee-raise", "Captain's Chair Knee Raise", "Vertical Knee Raise", primary = MuscleGroup.ABS, equipment = Equipment.MACHINE, mechanics = MechanicsType.ISOLATION),
        exercise("dragon-flag", "Dragon Flag", "Dragon Flag Raise", primary = MuscleGroup.ABS, equipment = Equipment.BODYWEIGHT, secondary = setOf(MuscleGroup.OBLIQUES)),
        exercise("suitcase-carry", "Suitcase Carry", "Single-Arm Farmer Carry", primary = MuscleGroup.OBLIQUES, equipment = Equipment.DUMBBELL, secondary = setOf(MuscleGroup.FOREARMS), force = ForceType.STATIC),

        // Cardio
        durationExercise("walking", "Walking", "Outdoor Walk", primary = MuscleGroup.FULL_BODY, equipment = Equipment.NONE, category = ExerciseCategory.CARDIO),
        durationExercise("elliptical", "Elliptical Trainer", "Cross Trainer", primary = MuscleGroup.FULL_BODY, equipment = Equipment.MACHINE, category = ExerciseCategory.CARDIO),
        durationExercise("stair-climber", "Stair Climber", "Stair Machine", primary = MuscleGroup.QUADS, equipment = Equipment.MACHINE, category = ExerciseCategory.CARDIO),
        durationExercise("assault-bike", "Air Bike", "Assault Bike", primary = MuscleGroup.FULL_BODY, equipment = Equipment.MACHINE, category = ExerciseCategory.CARDIO),
        durationExercise("ski-erg", "Ski Erg", "SkiErg", primary = MuscleGroup.FULL_BODY, equipment = Equipment.MACHINE, category = ExerciseCategory.CARDIO),
        durationExercise("swimming", "Swimming", "Lap Swimming", primary = MuscleGroup.FULL_BODY, equipment = Equipment.NONE, category = ExerciseCategory.CARDIO),
        durationExercise("outdoor-cycling", "Outdoor Cycling", "Road Cycling", primary = MuscleGroup.QUADS, equipment = Equipment.NONE, category = ExerciseCategory.CARDIO),
        durationExercise("battle-ropes", "Battle Ropes", "Rope Waves", primary = MuscleGroup.FULL_BODY, equipment = Equipment.NONE, category = ExerciseCategory.CARDIO),
        durationExercise("sled-push", "Sled Push", "Prowler Push", primary = MuscleGroup.QUADS, equipment = Equipment.MACHINE, category = ExerciseCategory.STRONGMAN),

        // Mobility and stretching
        durationExercise("calf-stretch", "Calf Stretch", "Wall Calf Stretch", primary = MuscleGroup.CALVES, equipment = Equipment.NONE),
        durationExercise("chest-stretch", "Chest Stretch", "Doorway Chest Stretch", primary = MuscleGroup.CHEST, equipment = Equipment.NONE),
        durationExercise("lat-stretch", "Lat Stretch", "Kneeling Lat Stretch", primary = MuscleGroup.BACK, equipment = Equipment.NONE),
        durationExercise("triceps-stretch", "Triceps Stretch", "Overhead Triceps Stretch", primary = MuscleGroup.TRICEPS, equipment = Equipment.NONE),
        durationExercise("pigeon-stretch", "Pigeon Stretch", "Pigeon Pose", primary = MuscleGroup.GLUTES, equipment = Equipment.NONE),
        durationExercise("butterfly-stretch", "Butterfly Stretch", "Seated Groin Stretch", primary = MuscleGroup.QUADS, equipment = Equipment.NONE),
        durationExercise("childs-pose", "Child's Pose", "Child Pose", primary = MuscleGroup.BACK, equipment = Equipment.NONE),
        durationExercise("thoracic-rotation", "Thoracic Rotation", "Open Book Stretch", primary = MuscleGroup.BACK, equipment = Equipment.NONE),
    )

    private fun exercise(
        id: String,
        name: String,
        vararg aliases: String,
        primary: MuscleGroup,
        equipment: Equipment,
        secondary: Set<MuscleGroup> = emptySet(),
        mechanics: MechanicsType = MechanicsType.COMPOUND,
        force: ForceType? = null,
        category: ExerciseCategory = ExerciseCategory.STRENGTH,
        trackingType: ExerciseTrackingType = ExerciseTrackingType.WEIGHT_REPS,
    ) = Exercise(
        id = "builtin-$id",
        name = name,
        aliases = aliases.toList(),
        primaryMuscleGroup = primary,
        secondaryMuscleGroups = secondary,
        equipment = setOf(equipment),
        mechanicsType = mechanics,
        forceType = force ?: when (primary) {
            MuscleGroup.BACK, MuscleGroup.BICEPS, MuscleGroup.FOREARMS,
            MuscleGroup.HAMSTRINGS, MuscleGroup.LOWER_BACK -> ForceType.PULL
            else -> ForceType.PUSH
        },
        category = category,
        trackingType = trackingType,
    )

    private fun durationExercise(
        id: String,
        name: String,
        vararg aliases: String,
        primary: MuscleGroup,
        equipment: Equipment,
        category: ExerciseCategory = ExerciseCategory.STRETCHING,
    ) = exercise(
        id = id,
        name = name,
        aliases = aliases,
        primary = primary,
        equipment = equipment,
        mechanics = MechanicsType.ISOLATION,
        force = ForceType.STATIC,
        category = category,
    ).copy(
        defaultRestSeconds = 30,
        trackingType = ExerciseTrackingType.DURATION,
    )
}
