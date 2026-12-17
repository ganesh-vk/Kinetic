package app.kinetic.workout.data.exercise

import app.kinetic.workout.domain.model.*
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.mapper.toEntity

object BuiltInExerciseDatabase {
    val exercises: List<Exercise> by lazy {
        previousExercises.map { BuiltInExerciseCorrections.apply(BuiltInExerciseMetadata.complete(it)) }
    }

    /** Every catalog version written to installs: the raw seed and the c914afd-completed seed. */
    private val shippedBaselines: Map<String, List<ExerciseEntity>> by lazy {
        previousExercises.associate { it.id to listOf(it.toEntity(), BuiltInExerciseMetadata.complete(it).toEntity()) }
    }

    /** Refresh only fields still equal to a shipped baseline; user preferences/history are not catalog metadata. */
    internal fun refresh(existing: ExerciseEntity): ExerciseEntity {
        val baselines = shippedBaselines[existing.id] ?: return existing
        val previous = baselines.first()
        // A renamed/merged built-in may now represent a different user-defined movement.
        if (existing.name != previous.name || existing.aliasesJson != previous.aliasesJson) return existing
        val current = exercises.first { it.id == existing.id }.toEntity()
        fun <T> refreshed(field: (ExerciseEntity) -> T): T =
            if (baselines.any { field(it) == field(existing) }) field(current) else field(existing)
        return existing.copy(
            description = refreshed { it.description },
            primaryMuscleGroup = refreshed { it.primaryMuscleGroup },
            secondaryMuscleGroupsJson = refreshed { it.secondaryMuscleGroupsJson },
            equipmentJson = refreshed { it.equipmentJson },
            mechanicsType = refreshed { it.mechanicsType },
            forceType = refreshed { it.forceType },
            category = refreshed { it.category },
        )
    }

    // The shipped baseline is retained for non-destructive, field-by-field catalog refreshes.
    internal val previousExercises: List<Exercise> by lazy {
        val list = mutableListOf<Exercise>()

        // --- CHEST (10) ---
        list.add(
            Exercise(
                id = "builtin-bench-press-barbell",
                name = "Barbell Bench Press",
                aliases = listOf("Flat Bench Press", "Barbell Bench", "Flat Barbell Press"),
                description = "A classic compound chest exercise performed on a flat bench.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-incline-bench-press-barbell",
                name = "Incline Barbell Bench Press",
                aliases = listOf("Incline Bench Press", "Incline Barbell Bench", "Upper Chest Press"),
                description = "Pressing movement on an inclined bench targeting the upper chest.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-decline-bench-press-barbell",
                name = "Decline Barbell Bench Press",
                aliases = listOf("Decline Bench Press", "Decline Barbell Bench", "Lower Chest Press"),
                description = "Pressing movement on a declined bench targeting the lower chest.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-dumbbell-bench-press",
                name = "Dumbbell Bench Press",
                aliases = listOf("Flat Dumbbell Press", "Dumbbell Bench", "DB Bench Press"),
                description = "Pressing dumbbells from a flat bench for chest development.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-incline-dumbbell-press",
                name = "Incline Dumbbell Press",
                aliases = listOf("Incline DB Press", "Incline Dumbbell Bench Press", "DB Upper Chest Press"),
                description = "Dumbbell pressing on an inclined bench to target upper pectoral fibers.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-dumbbell-fly",
                name = "Dumbbell Fly",
                aliases = listOf("Flat DB Flye", "Dumbbell Chest Fly", "Flat Flyes"),
                description = "Isolation exercise for the chest simulating a hugging motion.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-cable-crossover",
                name = "Cable Crossover",
                aliases = listOf("Cable Flyes", "Standing Cable Crossover", "Chest Cables"),
                description = "An isolation chest exercise using cable stacks.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-pec-deck-machine",
                name = "Pec Deck Machine",
                aliases = listOf("Machine Fly", "Pec Deck Fly", "Chest Fly Machine"),
                description = "Machine-guided isolation exercise for the chest.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-push-ups",
                name = "Push-ups",
                aliases = listOf("Press-ups", "Bodyweight Pushups", "Classic Push-up"),
                description = "Fundamental bodyweight pushing movement for chest and core.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS, MuscleGroup.ABS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-dips-chest",
                name = "Dips (Chest)",
                aliases = listOf("Chest Dips", "Parallel Bar Dips (Chest)", "Lower Chest Dips"),
                description = "Leaning forward during parallel bar dips to target the chest.",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )

        // --- BACK (12) ---
        list.add(
            Exercise(
                id = "builtin-barbell-deadlift",
                name = "Barbell Deadlift",
                aliases = listOf("Deadlift", "Conventional Deadlift", "Barbell Pull"),
                description = "Powerlifting compound pull from the floor targeting the posterior chain.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 180
            )
        )
        list.add(
            Exercise(
                id = "builtin-romanian-deadlift",
                name = "Romanian Deadlift",
                aliases = listOf("RDL", "Barbell RDL", "Romanian Deadlift (Barbell)"),
                description = "Hip hinge deadlift variation emphasizing hamstrings and glutes.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK, MuscleGroup.BACK),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-sumo-deadlift",
                name = "Sumo Deadlift",
                aliases = listOf("Sumo Pull", "Sumo DL", "Wide Stance Deadlift"),
                description = "Deadlift with wide foot stance and narrow hand grip.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.BACK),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 180
            )
        )
        list.add(
            Exercise(
                id = "builtin-barbell-row",
                name = "Barbell Row",
                aliases = listOf("Bent Over Barbell Row", "BOR", "Barbell Rows"),
                description = "Classic compound pull for back thickness.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-pendlay-row",
                name = "Pendlay Row",
                aliases = listOf("Strict Barbell Row", "Floor Row", "Strict Row"),
                description = "Barbell row pulled strictly from a dead stop on the floor each rep.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.LOWER_BACK),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-dumbbell-row",
                name = "Dumbbell Row",
                aliases = listOf("One-Arm Dumbbell Row", "Single Arm DB Row", "DB Row"),
                description = "Single-arm back pulling movement using a dumbbell.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-t-bar-row",
                name = "T-Bar Row",
                aliases = listOf("Machine T-Bar Row", "Apparatus Row", "T Bar Pull"),
                description = "Bent-over row using a T-bar apparatus.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.LOWER_BACK),
                equipment = setOf(Equipment.MACHINE, Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-seated-cable-row",
                name = "Seated Cable Row",
                aliases = listOf("Cable Row", "Seated Row", "Horizontal Cable Pull"),
                description = "Back-pulling exercise on a seated cable machine.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-lat-pulldown",
                name = "Lat Pulldown",
                aliases = listOf("Cable Lat Pulldown", "Wide Grip Lat Pulldown", "Pulldown"),
                description = "Cable exercise pulling a bar down to target the latissimus dorsi.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.CABLE, Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-pull-ups",
                name = "Pull-ups",
                aliases = listOf("Wide Grip Pullup", "Bodyweight Pullups", "Bar Pull-up"),
                description = "Overhand vertical pulling bodyweight exercise.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-chin-ups",
                name = "Chin-ups",
                aliases = listOf("Underhand Chinup", "Chinups", "Bodyweight Chinup"),
                description = "Underhand vertical pulling exercise targeting lats and biceps.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-face-pull",
                name = "Face Pull",
                aliases = listOf("Cable Face Pull", "Rope Face Pull", "Rear Delt Pull"),
                description = "Pulling rope cable towards the face to target rear deltoids and upper back.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.BACK, MuscleGroup.TRAPS),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )

        // --- SHOULDERS (10) ---
        list.add(
            Exercise(
                id = "builtin-barbell-overhead-press",
                name = "Barbell Overhead Press",
                aliases = listOf("OHP", "Barbell Military Press", "Standing OHP"),
                description = "Vertical compound press from the chest to overhead.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.ABS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-dumbbell-shoulder-press",
                name = "Dumbbell Shoulder Press",
                aliases = listOf("DB Shoulder Press", "Dumbbell Overhead Press", "Seated DB Press"),
                description = "Seated or standing shoulder press using dumbbells.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-arnold-press",
                name = "Arnold Press",
                aliases = listOf("Arnold Dumbbell Press", "Rotating DB Press", "Arnold Shoulder Press"),
                description = "Dumbbell press with forearm rotation starting from a neutral grip.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-lateral-raise",
                name = "Lateral Raise",
                aliases = listOf("Dumbbell Lateral Raise", "Side Raise", "DB Lateral Raise"),
                description = "Dumbbell raise to the side targeting the lateral deltoids.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-front-raise",
                name = "Front Raise",
                aliases = listOf("Dumbbell Front Raise", "DB Front Raise", "Forward Raise"),
                description = "Raising dumbbells directly forward to target anterior deltoids.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-reverse-fly",
                name = "Reverse Fly",
                aliases = listOf("Dumbbell Reverse Fly", "Rear Delt Fly", "DB Reverse Fly"),
                description = "Bent-over lateral raises to target the posterior deltoids.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.BACK),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-upright-row",
                name = "Upright Row",
                aliases = listOf("Barbell Upright Row", "EZ-Bar Upright Row", "Upright Rows"),
                description = "Pulling weight vertically close to the body towards the chin.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.TRAPS, MuscleGroup.BICEPS),
                equipment = setOf(Equipment.BARBELL, Equipment.EZ_BAR),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-shrugs",
                name = "Shrugs",
                aliases = listOf("Barbell Shrugs", "Dumbbell Shrugs", "Trap Shrugs"),
                description = "Elevating shoulders to target the trapezius muscles.",
                primaryMuscleGroup = MuscleGroup.TRAPS,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BARBELL, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-cable-lateral-raise",
                name = "Cable Lateral Raise",
                aliases = listOf("Cable Side Raise", "One Arm Cable Lateral", "Side Cables"),
                description = "Lateral raise using a low cable pulley for constant tension.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-machine-shoulder-press",
                name = "Machine Shoulder Press",
                aliases = listOf("Shoulder Press Machine", "Seated Machine Press", "Overhead Press Machine"),
                description = "Guided pressing machine for shoulder development.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )

        // --- BICEPS (8) ---
        list.add(
            Exercise(
                id = "builtin-barbell-curl",
                name = "Barbell Curl",
                aliases = listOf("Barbell Bicep Curl", "Straight Bar Curl", "BB Curl"),
                description = "Classic underhand barbell bicep curling exercise.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 75
            )
        )
        list.add(
            Exercise(
                id = "builtin-ez-bar-curl",
                name = "EZ-Bar Curl",
                aliases = listOf("EZ Bicep Curl", "EZ Bar Curl", "Cambered Bar Curl"),
                description = "Bicep curl utilizing an EZ-bar to reduce wrist strain.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
                equipment = setOf(Equipment.EZ_BAR),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 75
            )
        )
        list.add(
            Exercise(
                id = "builtin-dumbbell-curl",
                name = "Dumbbell Curl",
                aliases = listOf("DB Bicep Curl", "Dumbbell Curls", "DB Curl"),
                description = "Underhand dumbbell curls alternating or together.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-hammer-curl",
                name = "Hammer Curl",
                aliases = listOf("Dumbbell Hammer Curl", "Neutral Grip Curl", "DB Hammer Curl"),
                description = "Bicep curl with neutral grip targeting the brachialis and forearms.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-preacher-curl",
                name = "Preacher Curl",
                aliases = listOf("EZ Preacher Curl", "Machine Preacher Curl", "Preacher Bicep Curl"),
                description = "Bicep curls performed on an angled bench support for strict form.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.EZ_BAR, Equipment.DUMBBELL, Equipment.MACHINE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-cable-curl",
                name = "Cable Curl",
                aliases = listOf("Cable Bicep Curl", "Standing Cable Curl", "Rope Bicep Curls"),
                description = "Bicep curling using a cable pulley machine.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-concentration-curl",
                name = "Concentration Curl",
                aliases = listOf("Dumbbell Concentration Curl", "DB Concentration Curl", "Single Arm Concentration Curl"),
                description = "Seated curl focusing on isolated peak squeeze by bracing elbow against inner thigh.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-incline-dumbbell-curl",
                name = "Incline Dumbbell Curl",
                aliases = listOf("Incline DB Curl", "Incline Bicep Curl", "Incline Curls"),
                description = "Seated incline bench bicep curl which puts the biceps on a greater stretch.",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 75
            )
        )

        // --- TRICEPS (8) ---
        list.add(
            Exercise(
                id = "builtin-triceps-pushdown",
                name = "Triceps Pushdown",
                aliases = listOf("Cable Tricep Pushdown", "Rope Pushdown", "Tricep Pressdown"),
                description = "Cable isolation exercise pushing down to extend the elbows.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-overhead-triceps-extension",
                name = "Overhead Triceps Extension",
                aliases = listOf("Dumbbell Overhead Tricep Extension", "DB Overhead Triceps", "French Press"),
                description = "Extending the elbows overhead with a dumbbell to target the long head of the triceps.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-skull-crushers",
                name = "Skull Crushers",
                aliases = listOf("Lying Triceps Extension", "EZ-Bar Skullcrushers", "French Press (Lying)"),
                description = "Lying elbow extension using an EZ-bar or dumbbells.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.EZ_BAR, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 75
            )
        )
        list.add(
            Exercise(
                id = "builtin-dips-triceps",
                name = "Dips (Triceps)",
                aliases = listOf("Tricep Dips", "Parallel Bar Dips (Triceps)", "Bench Dips"),
                description = "Vertical bodyweight pressing focusing on triceps by keeping body upright.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.CHEST),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-close-grip-bench-press",
                name = "Close-Grip Bench Press",
                aliases = listOf("CGBP", "Close Grip Bench", "Triceps Bench Press"),
                description = "Bench press with a narrow grip width to emphasize triceps over chest.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.CHEST, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-kickback",
                name = "Kickback",
                aliases = listOf("Dumbbell Triceps Kickback", "DB Tricep Kickback", "Kickbacks"),
                description = "Elbow extension backward while bent over to isolate the triceps.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-cable-overhead-extension",
                name = "Cable Overhead Extension",
                aliases = listOf("Overhead Cable Tricep Extension", "Cable French Press", "Cable Overhead Triceps"),
                description = "Elbow extension using a cable pulley in an overhead angle.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-diamond-push-ups",
                name = "Diamond Push-ups",
                aliases = listOf("Close Grip Pushup", "Triangle Pushup", "Diamond Pushup"),
                description = "Bodyweight push-ups with hands close together forming a diamond shape.",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                secondaryMuscleGroups = setOf(MuscleGroup.CHEST, MuscleGroup.SHOULDERS, MuscleGroup.ABS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )

        // --- QUADS (10) ---
        list.add(
            Exercise(
                id = "builtin-barbell-back-squat",
                name = "Barbell Back Squat",
                aliases = listOf("Squat", "Back Squat", "Barbell Squats"),
                description = "The foundational lower body compound squatting exercise.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.LOWER_BACK),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 150
            )
        )
        list.add(
            Exercise(
                id = "builtin-front-squat",
                name = "Front Squat",
                aliases = listOf("Barbell Front Squat", "Front Squat (Barbell)"),
                description = "Squatting with the barbell resting on the front shoulders to emphasize quads.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.ABS, MuscleGroup.BACK),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 150
            )
        )
        list.add(
            Exercise(
                id = "builtin-goblet-squat",
                name = "Goblet Squat",
                aliases = listOf("Dumbbell Goblet Squat", "Kettlebell Goblet Squat", "Goblet Squats"),
                description = "Holding a dumbbell or kettlebell at the chest while squatting.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.ABS),
                equipment = setOf(Equipment.DUMBBELL, Equipment.KETTLEBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-leg-press",
                name = "Leg Press",
                aliases = listOf("Sled Leg Press", "Machine Leg Press", "45 Degree Leg Press"),
                description = "Pushing a weighted sled with legs on a guided machine.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-leg-extension",
                name = "Leg Extension",
                aliases = listOf("Machine Leg Extension", "Quad Extension", "Seated Leg Extension"),
                description = "Seated isolation exercise extending the knees against resistance.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-bulgarian-split-squat",
                name = "Bulgarian Split Squat",
                aliases = listOf("Split Squat", "Rear Foot Elevated Split Squat", "BSS"),
                description = "Unilateral squatting with rear foot elevated on a bench.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.DUMBBELL, Equipment.BARBELL, Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-lunges",
                name = "Lunges",
                aliases = listOf("Dumbbell Lunges", "Walking Lunges", "Reverse Lunges"),
                description = "Stepping forward or backward and lowering hips.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.DUMBBELL, Equipment.BARBELL, Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 75
            )
        )
        list.add(
            Exercise(
                id = "builtin-step-ups",
                name = "Step-ups",
                aliases = listOf("Dumbbell Step-ups", "Box Step-ups", "Stepups"),
                description = "Stepping onto an elevated box or platform.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.DUMBBELL, Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 75
            )
        )
        list.add(
            Exercise(
                id = "builtin-hack-squat",
                name = "Hack Squat",
                aliases = listOf("Machine Hack Squat", "Hack Squat Machine"),
                description = "Guided machine squat with back supported at an angle.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-sissy-squat",
                name = "Sissy Squat",
                aliases = listOf("Bodyweight Sissy Squat", "Sissy Squats"),
                description = "Squatting with knees forward and torso leaning back to isolate quads.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES),
                equipment = setOf(Equipment.BODYWEIGHT, Equipment.NONE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )

        // --- HAMSTRINGS (6) ---
        list.add(
            Exercise(
                id = "builtin-leg-curl-lying",
                name = "Leg Curl (Lying)",
                aliases = listOf("Lying Leg Curl", "Prone Leg Curl", "Machine Leg Curl (Lying)"),
                description = "Lying isolation exercise curling legs against resistance to target hamstrings.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-leg-curl-seated",
                name = "Leg Curl (Seated)",
                aliases = listOf("Seated Leg Curl", "Seated Hamstring Curl", "Machine Leg Curl (Seated)"),
                description = "Seated isolation exercise curling legs down to target hamstrings.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-good-morning",
                name = "Good Morning",
                aliases = listOf("Barbell Good Morning", "Goodmornings"),
                description = "Barbell hip hinge movement targeting hamstrings and lower back.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = setOf(MuscleGroup.LOWER_BACK, MuscleGroup.GLUTES),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-nordic-curl",
                name = "Nordic Curl",
                aliases = listOf("Nordic Hamstring Curl", "Nordic Drop", "Inverse Leg Curl"),
                description = "Eccentric bodyweight hamstring exercise lowering torso from kneeling.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-glute-ham-raise",
                name = "Glute-Ham Raise",
                aliases = listOf("GHR", "Glute Ham Developer", "GHD Raise"),
                description = "Elbowing and hip extension movement on a GHD machine.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-single-leg-deadlift",
                name = "Single-Leg Deadlift",
                aliases = listOf("Single Leg RDL", "SLDL", "Single Leg Dumbbell Deadlift"),
                description = "Deadlift performed unilaterally on one leg to target hamstrings and balance.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.ABS),
                equipment = setOf(Equipment.DUMBBELL, Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 75
            )
        )

        // --- GLUTES (6) ---
        list.add(
            Exercise(
                id = "builtin-hip-thrust",
                name = "Hip Thrust",
                aliases = listOf("Barbell Hip Thrust", "Glute Thrust", "Hip Thrusts"),
                description = "Weighted hip extension bridging upper back on a bench.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.BARBELL, Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-glute-bridge",
                name = "Glute Bridge",
                aliases = listOf("Bodyweight Glute Bridge", "Lying Hip Extension", "Bridges"),
                description = "Hip extension from lying on the floor to contract glutes.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.BODYWEIGHT, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-cable-kickback",
                name = "Cable Kickback",
                aliases = listOf("Cable Glute Kickback", "Glute Kickbacks", "Standing Cable Kickback"),
                description = "Kicking leg backward against cable resistance to target glutes.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-frog-pump",
                name = "Frog Pump",
                aliases = listOf("Frog Bridges", "Glute Frog Pump"),
                description = "Glute bridge with soles of feet together and knees flared outward.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-sumo-squat",
                name = "Sumo Squat",
                aliases = listOf("Plie Squat", "Wide Stance Dumbbell Squat", "Sumo DB Squat"),
                description = "Squatting with wide stance and toes pointed outward to emphasize glutes and adductors.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.DUMBBELL, Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-donkey-kick",
                name = "Donkey Kick",
                aliases = listOf("Glute Kick", "Quadruped Hip Extension", "Donkey Kicks"),
                description = "Kicking leg up while on all fours to isolate the glutes.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )

        // --- CALVES (4) ---
        list.add(
            Exercise(
                id = "builtin-standing-calf-raise",
                name = "Standing Calf Raise",
                aliases = listOf("Standing Calf Raises", "Machine Standing Calf Raise", "Barbell Standing Calf Raise"),
                description = "Ankle extension raising heels while standing to target gastrocnemius.",
                primaryMuscleGroup = MuscleGroup.CALVES,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.MACHINE, Equipment.BARBELL, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-seated-calf-raise",
                name = "Seated Calf Raise",
                aliases = listOf("Seated Calf Raises", "Machine Seated Calf Raise", "Seated Calves"),
                description = "Plantar flexion raising heels while seated to target soleus.",
                primaryMuscleGroup = MuscleGroup.CALVES,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-donkey-calf-raise",
                name = "Donkey Calf Raise",
                aliases = listOf("Donkey Calf Raises", "Bent-Over Calf Raise"),
                description = "Calf raises performed while bent forward at the hips.",
                primaryMuscleGroup = MuscleGroup.CALVES,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.MACHINE, Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-single-leg-calf-raise",
                name = "Single-Leg Calf Raise",
                aliases = listOf("One Leg Calf Raise", "Unilateral Calf Raise"),
                description = "Performing standing calf raises on one leg at a time.",
                primaryMuscleGroup = MuscleGroup.CALVES,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.BODYWEIGHT, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )

        // --- ABS/CORE (8) ---
        list.add(
            Exercise(
                id = "builtin-crunch",
                name = "Crunch",
                aliases = listOf("Abdominal Crunch", "Ab Crunch", "Crunches"),
                description = "Lying abdominal contraction lifting upper shoulders off the ground.",
                primaryMuscleGroup = MuscleGroup.ABS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 45
            )
        )
        list.add(
            Exercise(
                id = "builtin-hanging-leg-raise",
                name = "Hanging Leg Raise",
                aliases = listOf("Hanging Knee Raise", "Leg Raises", "Hanging Leg Raises"),
                description = "Hanging from a bar and raising legs to target lower abs.",
                primaryMuscleGroup = MuscleGroup.ABS,
                secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-plank",
                name = "Plank",
                aliases = listOf("Prone Plank", "Forearm Plank", "Isometric Hold"),
                description = "Static core endurance hold in a push-up position on forearms.",
                primaryMuscleGroup = MuscleGroup.ABS,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.LOWER_BACK),
                equipment = setOf(Equipment.BODYWEIGHT, Equipment.NONE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 45,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )
        list.add(
            Exercise(
                id = "builtin-cable-crunch",
                name = "Cable Crunch",
                aliases = listOf("Kneeling Cable Crunch", "Rope Cable Crunch", "Weighted Crunch"),
                description = "Kneeling abdominal crunch pulling cable rope downward.",
                primaryMuscleGroup = MuscleGroup.ABS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-ab-rollout",
                name = "Ab Rollout",
                aliases = listOf("Ab Wheel Rollout", "Ab Roller", "Wheel Rollout"),
                description = "Kneeling and rolling out an ab wheel to extend the core.",
                primaryMuscleGroup = MuscleGroup.ABS,
                secondaryMuscleGroups = setOf(MuscleGroup.LOWER_BACK, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BODYWEIGHT, Equipment.NONE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 60
            )
        )
        list.add(
            Exercise(
                id = "builtin-russian-twist",
                name = "Russian Twist",
                aliases = listOf("Seated Twist", "Oblique Twist", "Russian Twists"),
                description = "Seated core rotation targeting the obliques.",
                primaryMuscleGroup = MuscleGroup.OBLIQUES,
                secondaryMuscleGroups = setOf(MuscleGroup.ABS),
                equipment = setOf(Equipment.BODYWEIGHT, Equipment.MEDICINE_BALL, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 45
            )
        )
        list.add(
            Exercise(
                id = "builtin-bicycle-crunch",
                name = "Bicycle Crunch",
                aliases = listOf("Bicycles", "Bicycle Crunches", "Air Bike"),
                description = "Lying crunch rotating opposite elbow to knee in a pedaling motion.",
                primaryMuscleGroup = MuscleGroup.ABS,
                secondaryMuscleGroups = setOf(MuscleGroup.OBLIQUES),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 45
            )
        )
        list.add(
            Exercise(
                id = "builtin-mountain-climber",
                name = "Mountain Climber",
                aliases = listOf("Mountain Climbers", "Climbers", "Ab Mountain Climber"),
                description = "Alternating driving knees forward from a push-up position.",
                primaryMuscleGroup = MuscleGroup.ABS,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.QUADS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 45
            )
        )

        // --- FULL BODY / COMPOUND (6) ---
        list.add(
            Exercise(
                id = "builtin-clean-and-press",
                name = "Clean and Press",
                aliases = listOf("Barbell Clean & Press", "Clean & Press"),
                description = "Olympic barbell lift pulling weight to shoulders and pressing overhead.",
                primaryMuscleGroup = MuscleGroup.FULL_BODY,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.QUADS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.OLYMPIC_WEIGHTLIFTING,
                defaultRestSeconds = 150
            )
        )
        list.add(
            Exercise(
                id = "builtin-snatch",
                name = "Snatch",
                aliases = listOf("Barbell Snatch", "Olympic Snatch"),
                description = "Lifting the barbell from the floor to overhead in a single fluid motion.",
                primaryMuscleGroup = MuscleGroup.FULL_BODY,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.QUADS, MuscleGroup.GLUTES, MuscleGroup.BACK),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.OLYMPIC_WEIGHTLIFTING,
                defaultRestSeconds = 180
            )
        )
        list.add(
            Exercise(
                id = "builtin-thruster",
                name = "Thruster",
                aliases = listOf("Barbell Thruster", "Dumbbell Thruster", "Squat Press"),
                description = "Combining a front squat and an overhead press in one movement.",
                primaryMuscleGroup = MuscleGroup.FULL_BODY,
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.SHOULDERS, MuscleGroup.GLUTES, MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.BARBELL, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.PLYOMETRIC,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-kettlebell-swing",
                name = "Kettlebell Swing",
                aliases = listOf("KB Swing", "Russian Kettlebell Swing", "Kettlebell Swings"),
                description = "Hip hinge swinging motion using a kettlebell.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.KETTLEBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 90
            )
        )
        list.add(
            Exercise(
                id = "builtin-turkish-get-up",
                name = "Turkish Get-Up",
                aliases = listOf("TGU", "Kettlebell Turkish Get-up", "Get-up"),
                description = "Lying on the floor and rising to standing while keeping a weight extended overhead.",
                primaryMuscleGroup = MuscleGroup.FULL_BODY,
                secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS, MuscleGroup.ABS, MuscleGroup.GLUTES),
                equipment = setOf(Equipment.KETTLEBELL, Equipment.DUMBBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRENGTH,
                defaultRestSeconds = 120
            )
        )
        list.add(
            Exercise(
                id = "builtin-burpee",
                name = "Burpee",
                aliases = listOf("Burpees", "Squat Thrust with Jump", "Bodyweight Burpee"),
                description = "Full body cardiorespiratory exercise moving from standing to plank to jump.",
                primaryMuscleGroup = MuscleGroup.FULL_BODY,
                secondaryMuscleGroups = setOf(MuscleGroup.CHEST, MuscleGroup.QUADS, MuscleGroup.ABS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.PLYOMETRIC,
                defaultRestSeconds = 60
            )
        )

        // --- CARDIO (4) ---
        list.add(
            Exercise(
                id = "builtin-treadmill-run",
                name = "Treadmill Run",
                aliases = listOf("Running", "Jogging", "Treadmill Jog"),
                description = "Running or jogging on a treadmill.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS, MuscleGroup.CALVES),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.CARDIO,
                defaultRestSeconds = 45,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )
        list.add(
            Exercise(
                id = "builtin-stationary-bike",
                name = "Stationary Bike",
                aliases = listOf("Cycling", "Spinning", "Exercise Bike"),
                description = "Pedaling on a stationary exercise bicycle.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS, MuscleGroup.CALVES),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.CARDIO,
                defaultRestSeconds = 45,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )
        list.add(
            Exercise(
                id = "builtin-rowing-machine",
                name = "Rowing Machine",
                aliases = listOf("Ergometer Rowing", "Erg Row", "Rowing"),
                description = "Cardio rowing motion engaging upper back, legs, and core.",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.BICEPS),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
                category = ExerciseCategory.CARDIO,
                defaultRestSeconds = 45,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )
        list.add(
            Exercise(
                id = "builtin-jump-rope",
                name = "Jump Rope",
                aliases = listOf("Skipping Rope", "Skipping", "Rope Jumping"),
                description = "Jumping repeatedly over a rotating skipping rope.",
                primaryMuscleGroup = MuscleGroup.CALVES,
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
                category = ExerciseCategory.CARDIO,
                defaultRestSeconds = 30,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )

        // --- STRETCHING (4) ---
        list.add(
            Exercise(
                id = "builtin-hamstring-stretch",
                name = "Hamstring Stretch",
                aliases = listOf("Lying Hamstring Stretch", "Toe Touch Stretch"),
                description = "Elongating the hamstring muscles static stretch.",
                primaryMuscleGroup = MuscleGroup.HAMSTRINGS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.NONE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRETCHING,
                defaultRestSeconds = 30,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )
        list.add(
            Exercise(
                id = "builtin-quad-stretch",
                name = "Quad Stretch",
                aliases = listOf("Standing Quad Stretch", "Quadricep Stretch"),
                description = "Pulling heel towards glute while standing to stretch the quadriceps.",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.NONE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRETCHING,
                defaultRestSeconds = 30,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )
        list.add(
            Exercise(
                id = "builtin-shoulder-stretch",
                name = "Shoulder Stretch",
                aliases = listOf("Cross-Body Shoulder Stretch", "Deltoid Stretch"),
                description = "Pulling arm across the body to stretch the deltoids.",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = emptySet(),
                equipment = setOf(Equipment.NONE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRETCHING,
                defaultRestSeconds = 30,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )
        list.add(
            Exercise(
                id = "builtin-hip-flexor-stretch",
                name = "Hip Flexor Stretch",
                aliases = listOf("Lunge Hip Flexor Stretch", "Kneeling Hip Stretch"),
                description = "Kneeling lunge pose pushing hips forward to stretch hip flexors.",
                primaryMuscleGroup = MuscleGroup.GLUTES,
                secondaryMuscleGroups = setOf(MuscleGroup.QUADS),
                equipment = setOf(Equipment.NONE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.STATIC,
                category = ExerciseCategory.STRETCHING,
                defaultRestSeconds = 30,
                trackingType = ExerciseTrackingType.DURATION,
            )
        )

        list + BuiltInExerciseExpansion.exercises
    }
}
