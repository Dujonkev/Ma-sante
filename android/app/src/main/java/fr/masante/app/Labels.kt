package fr.masante.app

import android.content.Context
import androidx.health.connect.client.records.ExerciseSessionRecord as E

object Labels {
    fun exercise(type: Int) = when (type) {
        E.EXERCISE_TYPE_RUNNING -> "Course"
        E.EXERCISE_TYPE_RUNNING_TREADMILL -> "Tapis de course"
        E.EXERCISE_TYPE_WALKING -> "Marche"
        E.EXERCISE_TYPE_HIKING -> "Randonnée"
        E.EXERCISE_TYPE_BIKING -> "Vélo"
        E.EXERCISE_TYPE_BIKING_STATIONARY -> "Vélo d'appartement"
        E.EXERCISE_TYPE_SWIMMING_POOL -> "Piscine"
        E.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Nage en eau libre"
        E.EXERCISE_TYPE_STRENGTH_TRAINING, E.EXERCISE_TYPE_WEIGHTLIFTING -> "Musculation"
        E.EXERCISE_TYPE_CALISTHENICS -> "Gymnastique"
        E.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "Fractionné"
        E.EXERCISE_TYPE_ELLIPTICAL -> "Elliptique"
        E.EXERCISE_TYPE_ROWING, E.EXERCISE_TYPE_ROWING_MACHINE -> "Rameur"
        E.EXERCISE_TYPE_STAIR_CLIMBING, E.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE -> "Escaliers"
        E.EXERCISE_TYPE_YOGA -> "Yoga"
        E.EXERCISE_TYPE_PILATES -> "Pilates"
        E.EXERCISE_TYPE_STRETCHING -> "Étirements"
        E.EXERCISE_TYPE_DANCING -> "Danse"
        E.EXERCISE_TYPE_SOCCER -> "Football"
        E.EXERCISE_TYPE_BASKETBALL -> "Basket"
        E.EXERCISE_TYPE_TENNIS -> "Tennis"
        E.EXERCISE_TYPE_BADMINTON -> "Badminton"
        E.EXERCISE_TYPE_BOXING -> "Boxe"
        E.EXERCISE_TYPE_MARTIAL_ARTS -> "Arts martiaux"
        E.EXERCISE_TYPE_ROCK_CLIMBING -> "Escalade"
        E.EXERCISE_TYPE_SKIING -> "Ski"
        E.EXERCISE_TYPE_SNOWBOARDING -> "Snowboard"
        else -> "Séance"
    }

    private val APPS = mapOf(
        "com.sec.android.app.shealth" to "Samsung Health",
        "com.xiaomi.wearable" to "Mi Fitness",
        "com.mi.health" to "Xiaomi Santé",
        "com.strava" to "Strava",
        "com.fitbit.FitbitMobile" to "Fitbit",
        "com.google.android.apps.fitness" to "Google Fit",
        "com.garmin.android.apps.connectmobile" to "Garmin Connect",
        "com.huami.watch.hmwatchmanager" to "Zepp",
        "android" to "Ce téléphone",
    )

    fun app(context: Context, pkg: String): String = APPS[pkg] ?: runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}
