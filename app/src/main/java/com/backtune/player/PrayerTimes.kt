package com.backtune.player

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

enum class Prayer { FAJR, DHUHR, ASR, MAGHRIB, ISHA }

/**
 * Prayer start times, calculated on the phone from the sun's position
 * (University of Islamic Sciences, Karachi: Fajr and Isha at 18 degrees).
 * Local mosques and calendars may add a few minutes; Settings has an offset.
 */
object PrayerTimes {

    private const val TWILIGHT_ANGLE = 18.0
    /** Sun's upper edge at the horizon, including refraction. */
    private const val HORIZON_ANGLE = 0.833

    fun forDate(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        zone: ZoneId,
        hanafiAsr: Boolean,
        offsetMinutes: Int = 0,
    ): Map<Prayer, ZonedDateTime> {
        val offsetHours = date.atTime(12, 0).atZone(zone).offset.totalSeconds / 3600.0
        // Solar position at local noon is accurate to well under a minute all day.
        val daysSinceJ2000 = date.toEpochDay() - 10957 - (longitude / 360.0)
        val meanAnomaly = fix(357.529 + 0.98560028 * daysSinceJ2000, 360.0)
        val meanLongitude = fix(280.459 + 0.98564736 * daysSinceJ2000, 360.0)
        val eclipticLongitude =
            fix(meanLongitude + 1.915 * dsin(meanAnomaly) + 0.020 * dsin(2 * meanAnomaly), 360.0)
        val obliquity = 23.439 - 0.00000036 * daysSinceJ2000
        val rightAscension =
            Math.toDegrees(atan2(dcos(obliquity) * dsin(eclipticLongitude), dcos(eclipticLongitude))) / 15.0
        val declination = Math.toDegrees(asin(dsin(obliquity) * dsin(eclipticLongitude)))
        var equationOfTime = meanLongitude / 15.0 - fix(rightAscension, 24.0)
        if (equationOfTime > 12) equationOfTime -= 24.0
        if (equationOfTime < -12) equationOfTime += 24.0
        val noon = 12 + offsetHours - longitude / 15.0 - equationOfTime

        /** Hours from noon until the sun is [angle] degrees below the horizon; null if it never is. */
        fun hoursFromNoon(angle: Double): Double? {
            val x = (-dsin(angle) - dsin(latitude) * dsin(declination)) / (dcos(latitude) * dcos(declination))
            return if (abs(x) > 1) null else Math.toDegrees(acos(x)) / 15.0
        }

        val shadow = if (hanafiAsr) 2.0 else 1.0
        val asrAltitude = Math.toDegrees(atan(1.0 / (shadow + dtan(abs(latitude - declination)))))
        val hours = mapOf(
            Prayer.FAJR to hoursFromNoon(TWILIGHT_ANGLE)?.let { noon - it },
            // A minute past the exact zenith.
            Prayer.DHUHR to noon + 1 / 60.0,
            Prayer.ASR to hoursFromNoon(-asrAltitude)?.let { noon + it },
            Prayer.MAGHRIB to hoursFromNoon(HORIZON_ANGLE)?.let { noon + it },
            Prayer.ISHA to hoursFromNoon(TWILIGHT_ANGLE)?.let { noon + it },
        )
        return hours.mapNotNull { (prayer, h) ->
            h?.let {
                val seconds = (it * 3600).toLong() + offsetMinutes * 60L
                prayer to LocalDateTime.of(date, java.time.LocalTime.MIDNIGHT).plusSeconds(seconds).atZone(zone)
            }
        }.toMap()
    }

    /** The prayer that started within the last [windowMs], if any. */
    fun startedWithin(times: Map<Prayer, ZonedDateTime>, nowMs: Long, windowMs: Long): Prayer? =
        times.entries.firstOrNull { nowMs - it.value.toInstant().toEpochMilli() in 0 until windowMs }?.key

    private fun dsin(d: Double) = sin(Math.toRadians(d))
    private fun dcos(d: Double) = cos(Math.toRadians(d))
    private fun dtan(d: Double) = tan(Math.toRadians(d))
    private fun fix(a: Double, mod: Double) = a - mod * floor(a / mod)
}

/** Places offered in Settings when the user would rather not share location. */
data class PrayerPlace(val name: String, val latitude: Double, val longitude: Double)

val PRAYER_PLACES = listOf(
    PrayerPlace("Dhaka", 23.8103, 90.4125),
    PrayerPlace("Chattogram", 22.3569, 91.7832),
    PrayerPlace("Khulna", 22.8456, 89.5403),
    PrayerPlace("Rajshahi", 24.3745, 88.6042),
    PrayerPlace("Barishal", 22.7010, 90.3535),
    PrayerPlace("Patuakhali", 22.3596, 90.3299),
    PrayerPlace("Sylhet", 24.8949, 91.8687),
    PrayerPlace("Rangpur", 25.7439, 89.2752),
    PrayerPlace("Mymensingh", 24.7471, 90.4203),
    PrayerPlace("Cumilla", 23.4607, 91.1809),
    PrayerPlace("Cox's Bazar", 21.4272, 92.0058),
    PrayerPlace("Jashore", 23.1664, 89.2081),
    PrayerPlace("Bogura", 24.8465, 89.3773),
)

fun Prayer.label(): Int = when (this) {
    Prayer.FAJR -> com.backtune.R.string.prayer_fajr
    Prayer.DHUHR -> com.backtune.R.string.prayer_dhuhr
    Prayer.ASR -> com.backtune.R.string.prayer_asr
    Prayer.MAGHRIB -> com.backtune.R.string.prayer_maghrib
    Prayer.ISHA -> com.backtune.R.string.prayer_isha
}
