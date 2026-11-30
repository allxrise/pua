package app.pua.feature.gym

/** Starter library; users add their own from the picker. */
val SEED_EXERCISES = listOf(
    "Bench Press" to ("Chest" to "Barbell"), "Incline Bench Press" to ("Chest" to "Barbell"),
    "Dumbbell Bench Press" to ("Chest" to "Dumbbell"), "Incline Dumbbell Press" to ("Chest" to "Dumbbell"),
    "Chest Fly" to ("Chest" to "Cable"), "Push-up" to ("Chest" to "Bodyweight"), "Dip" to ("Chest" to "Bodyweight"),
    "Squat" to ("Legs" to "Barbell"), "Front Squat" to ("Legs" to "Barbell"), "Leg Press" to ("Legs" to "Machine"),
    "Romanian Deadlift" to ("Legs" to "Barbell"), "Bulgarian Split Squat" to ("Legs" to "Dumbbell"),
    "Leg Extension" to ("Legs" to "Machine"), "Leg Curl" to ("Legs" to "Machine"), "Calf Raise" to ("Legs" to "Machine"),
    "Hip Thrust" to ("Glutes" to "Barbell"), "Lunge" to ("Legs" to "Dumbbell"),
    "Deadlift" to ("Back" to "Barbell"), "Pull-up" to ("Back" to "Bodyweight"), "Chin-up" to ("Back" to "Bodyweight"),
    "Lat Pulldown" to ("Back" to "Cable"), "Barbell Row" to ("Back" to "Barbell"), "Dumbbell Row" to ("Back" to "Dumbbell"),
    "Seated Cable Row" to ("Back" to "Cable"), "Face Pull" to ("Shoulders" to "Cable"),
    "Overhead Press" to ("Shoulders" to "Barbell"), "Dumbbell Shoulder Press" to ("Shoulders" to "Dumbbell"),
    "Lateral Raise" to ("Shoulders" to "Dumbbell"), "Rear Delt Fly" to ("Shoulders" to "Dumbbell"),
    "Barbell Curl" to ("Biceps" to "Barbell"), "Dumbbell Curl" to ("Biceps" to "Dumbbell"), "Hammer Curl" to ("Biceps" to "Dumbbell"),
    "Triceps Pushdown" to ("Triceps" to "Cable"), "Skull Crusher" to ("Triceps" to "Barbell"),
    "Overhead Triceps Extension" to ("Triceps" to "Cable"), "Close-Grip Bench Press" to ("Triceps" to "Barbell"),
    "Plank" to ("Core" to "Bodyweight"), "Hanging Leg Raise" to ("Core" to "Bodyweight"), "Cable Crunch" to ("Core" to "Cable"),
    "Shrug" to ("Back" to "Dumbbell"),
).map { (name, mq) -> Exercise(name = name, muscle = mq.first, equipment = mq.second) }
