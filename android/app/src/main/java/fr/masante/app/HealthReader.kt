package fr.masante.app

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass
import org.json.JSONArray
import org.json.JSONObject

/** Lit Health Connect et prépare le message envoyé à Home Assistant. */
class HealthReader(
    private val client: HealthConnectClient,
    private val source: String?,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    class Result(val message: JSONObject, val sources: Set<String>)

    private var granted = emptySet<String>()
    private val sources = mutableSetOf<String>()

    private fun can(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in granted

    suspend fun read(days: Int, now: Instant = Instant.now()): Result {
        granted = client.permissionController.getGrantedPermissions()
        val today = now.atZone(zone).toLocalDate()
        val first = today.minusDays(days - 1L)
        val from = first.atStartOfDay(zone).toInstant()
        val message = JSONObject()
            .put("type", "sync")
            .put("window_start", from.epochSecond)
            .put("days", days(first, today))
            .put("latest", latest(now))
        if (can(SleepSessionRecord::class)) message.put("sleep", sleep(first, from, now))
        if (can(HeartRateRecord::class)) message.put("hr_points", heartPoints(now))
        if (can(ExerciseSessionRecord::class)) message.put("workouts", workouts(from, now))
        return Result(message, sources)
    }

    /** Totaux par jour. Health Connect retire lui-même les doublons entre applis. */
    private suspend fun days(first: LocalDate, today: LocalDate): JSONObject {
        val out = JSONObject()
        val activity = mutableSetOf<AggregateMetric<*>>()
        if (can(StepsRecord::class)) activity += StepsRecord.COUNT_TOTAL
        if (can(DistanceRecord::class)) activity += DistanceRecord.DISTANCE_TOTAL
        if (can(ActiveCaloriesBurnedRecord::class)) activity += ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
        if (can(FloorsClimbedRecord::class)) activity += FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL
        if (can(ExerciseSessionRecord::class)) activity += ExerciseSessionRecord.EXERCISE_DURATION_TOTAL
        val body = mutableSetOf<AggregateMetric<*>>()
        if (can(TotalCaloriesBurnedRecord::class)) body += TotalCaloriesBurnedRecord.ENERGY_TOTAL
        if (can(HeartRateRecord::class)) body += setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX, HeartRateRecord.BPM_AVG)
        if (can(RestingHeartRateRecord::class)) body += RestingHeartRateRecord.BPM_AVG

        byDay(activity, first, today, origins()) { day, r ->
            sources += r.dataOrigins.map { it.packageName }
            out.day(day).apply {
                putOpt("steps", r[StepsRecord.COUNT_TOTAL])
                putOpt("distance_m", r[DistanceRecord.DISTANCE_TOTAL]?.inMeters?.round())
                putOpt("active_kcal", r[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.round())
                putOpt("floors", r[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL]?.round())
                putOpt("exercise_min", r[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes())
            }
        }
        byDay(body, first, today, emptySet()) { day, r ->
            out.day(day).apply {
                putOpt("total_kcal", r[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.round())
                putOpt("hr_min", r[HeartRateRecord.BPM_MIN])
                putOpt("hr_max", r[HeartRateRecord.BPM_MAX])
                putOpt("hr_avg", r[HeartRateRecord.BPM_AVG])
                putOpt("hr_rest", r[RestingHeartRateRecord.BPM_AVG])
            }
        }
        return out
    }

    private suspend fun byDay(
        metrics: Set<AggregateMetric<*>>,
        first: LocalDate,
        today: LocalDate,
        origins: Set<DataOrigin>,
        use: (LocalDate, AggregationResult) -> Unit,
    ) {
        if (metrics.isEmpty()) return
        val range = TimeRangeFilter.between(first.atStartOfDay(), today.plusDays(1).atStartOfDay())
        client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(metrics, range, Period.ofDays(1), origins))
            .forEach { use(it.startTime.toLocalDate(), it.result) }
    }

    private fun origins() = source?.let { setOf(DataOrigin(it)) } ?: emptySet()

    /** Une nuit par jour de réveil, prise dans une seule appli pour ne rien compter en double. */
    private suspend fun sleep(first: LocalDate, from: Instant, now: Instant): JSONObject {
        val out = JSONObject()
        val sessions = readAll(SleepSessionRecord::class, from.minus(Duration.ofDays(1)), now)
        sessions.groupBy { it.endTime.atZone(it.endZoneOffset ?: zone).toLocalDate() }
            .filterKeys { !it.isBefore(first) }
            .forEach { (day, all) ->
                val byApp = all.groupBy { it.metadata.dataOrigin.packageName }
                sources += byApp.keys
                val app = source?.takeIf { it in byApp }
                    ?: byApp.maxBy { (_, list) -> list.sumOf { Duration.between(it.startTime, it.endTime).seconds } }.key
                // Deux montres dans la même appli : la session la plus longue l'emporte.
                val chosen = mutableListOf<SleepSessionRecord>()
                byApp.getValue(app).sortedByDescending { Duration.between(it.startTime, it.endTime) }.forEach { s ->
                    if (chosen.none { it.startTime < s.endTime && s.startTime < it.endTime }) chosen += s
                }
                val main = chosen.first()
                val stages = JSONArray()
                chosen.forEach { s ->
                    if (s.stages.isEmpty()) stages.put(stage(s.startTime, s.endTime, "sleeping"))
                    s.stages.forEach { p -> stageName(p.stage)?.let { stages.put(stage(p.startTime, p.endTime, it)) } }
                }
                out.put(
                    day.toString(),
                    JSONObject().put("start", main.startTime.epochSecond).put("end", main.endTime.epochSecond)
                        .put("source", app).put("stages", stages),
                )
            }
        return out
    }

    private fun stage(start: Instant, end: Instant, name: String) =
        JSONArray().put(start.epochSecond).put(end.epochSecond).put(name)

    private fun stageName(type: Int) = when (type) {
        SleepSessionRecord.STAGE_TYPE_AWAKE,
        SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> "awake"
        SleepSessionRecord.STAGE_TYPE_LIGHT -> "light"
        SleepSessionRecord.STAGE_TYPE_DEEP -> "deep"
        SleepSessionRecord.STAGE_TYPE_REM -> "rem"
        SleepSessionRecord.STAGE_TYPE_SLEEPING -> "sleeping"
        else -> null
    }

    /** Moyenne par tranche de 10 minutes sur 24 h. */
    private suspend fun heartPoints(now: Instant): JSONArray {
        val out = JSONArray()
        client.aggregateGroupByDuration(
            AggregateGroupByDurationRequest(
                setOf(HeartRateRecord.BPM_AVG),
                TimeRangeFilter.between(now.minus(Duration.ofDays(1)), now),
                Duration.ofMinutes(10),
            ),
        ).forEach { slot ->
            slot.result[HeartRateRecord.BPM_AVG]?.let { out.put(JSONArray().put(slot.startTime.epochSecond + 300).put(it)) }
        }
        return out
    }

    private suspend fun latest(now: Instant): JSONObject {
        val out = JSONObject()
        fun put(key: String, value: Double, time: Instant) {
            out.put(key, JSONObject().put("v", value.round()).put("t", time.epochSecond))
        }
        last(HeartRateRecord::class, now)?.samples?.maxByOrNull { it.time }
            ?.let { put("heart_rate", it.beatsPerMinute.toDouble(), it.time) }
        last(HeartRateVariabilityRmssdRecord::class, now)?.let { put("hrv", it.heartRateVariabilityMillis, it.time) }
        last(OxygenSaturationRecord::class, now)?.let { put("spo2", it.percentage.value, it.time) }
        last(WeightRecord::class, now)?.let { put("weight", it.weight.inKilograms, it.time) }
        last(BodyFatRecord::class, now)?.let { put("body_fat", it.percentage.value, it.time) }
        last(BloodPressureRecord::class, now)?.let {
            put("bp_sys", it.systolic.inMillimetersOfMercury, it.time)
            put("bp_dia", it.diastolic.inMillimetersOfMercury, it.time)
        }
        last(RespiratoryRateRecord::class, now)?.let { put("resp", it.rate, it.time) }
        last(BodyTemperatureRecord::class, now)?.let { put("temp", it.temperature.inCelsius, it.time) }
        return out
    }

    private suspend fun <T : Record> last(type: KClass<T>, now: Instant): T? {
        if (!can(type)) return null
        val range = TimeRangeFilter.between(now.minus(Duration.ofDays(29)), now)
        return client.readRecords(ReadRecordsRequest(type, range, ascendingOrder = false, pageSize = 1)).records.firstOrNull()
    }

    private suspend fun workouts(from: Instant, now: Instant): JSONArray {
        val kept = mutableListOf<ExerciseSessionRecord>()
        // L'appli préférée passe d'abord ; une séance qui en recouvre une autre est un doublon.
        readAll(ExerciseSessionRecord::class, from, now)
            .sortedWith(compareBy({ it.metadata.dataOrigin.packageName != source }, { it.startTime }))
            .forEach { s ->
                sources += s.metadata.dataOrigin.packageName
                if (kept.none { it.startTime < s.endTime && s.startTime < it.endTime }) kept += s
            }
        val out = JSONArray()
        kept.sortedByDescending { it.startTime }.take(20).forEach { s ->
            val metrics = mutableSetOf<AggregateMetric<*>>()
            if (can(DistanceRecord::class)) metrics += DistanceRecord.DISTANCE_TOTAL
            if (can(ActiveCaloriesBurnedRecord::class)) metrics += ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
            if (can(HeartRateRecord::class)) metrics += HeartRateRecord.BPM_AVG
            val r = if (metrics.isEmpty() || !s.startTime.isBefore(s.endTime)) null
            else client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(s.startTime, s.endTime)))
            out.put(
                JSONObject().put("id", s.metadata.id).put("type", Labels.exercise(s.exerciseType))
                    .putOpt("title", s.title)
                    .put("start", s.startTime.epochSecond).put("end", s.endTime.epochSecond)
                    .put("source", s.metadata.dataOrigin.packageName)
                    .putOpt("distance_m", r?.get(DistanceRecord.DISTANCE_TOTAL)?.inMeters?.round())
                    .putOpt("kcal", r?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories?.round())
                    .putOpt("hr_avg", r?.get(HeartRateRecord.BPM_AVG)),
            )
        }
        return out
    }

    private suspend fun <T : Record> readAll(type: KClass<T>, from: Instant, to: Instant): List<T> {
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val page = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(from, to), pageToken = token))
            out += page.records
            token = page.pageToken?.takeIf { it.isNotEmpty() }
        } while (token != null)
        return out
    }

    private fun JSONObject.day(day: LocalDate): JSONObject =
        optJSONObject(day.toString()) ?: JSONObject().also { put(day.toString(), it) }

    private fun Double.round() = Math.round(this * 100) / 100.0

    companion object {
        const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

        val PERMISSIONS: Set<String> = listOf(
            StepsRecord::class, DistanceRecord::class, ActiveCaloriesBurnedRecord::class,
            TotalCaloriesBurnedRecord::class, FloorsClimbedRecord::class, ExerciseSessionRecord::class,
            SleepSessionRecord::class, HeartRateRecord::class, RestingHeartRateRecord::class,
            HeartRateVariabilityRmssdRecord::class, OxygenSaturationRecord::class, WeightRecord::class,
            BodyFatRecord::class, BloodPressureRecord::class, RespiratoryRateRecord::class, BodyTemperatureRecord::class,
        ).map { HealthPermission.getReadPermission(it) }.toSet()

        fun backgroundAvailable(client: HealthConnectClient) =
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
                HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }
}
