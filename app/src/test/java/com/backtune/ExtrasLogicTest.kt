package com.backtune

import com.backtune.alarm.AlarmClock
import com.backtune.alarm.AlarmConfig
import com.backtune.data.ContentFilter
import com.backtune.data.InsightsRepository
import com.backtune.data.model.ListenMoment
import com.backtune.player.AbRepeat
import com.backtune.player.AbSection
import com.backtune.player.Crossfader
import com.backtune.player.Prayer
import com.backtune.player.PrayerTimes
import com.backtune.ui.viewmodels.StorageViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

class ExtrasLogicTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")

    private fun minutes(t: ZonedDateTime) = t.hour * 60 + t.minute

    @Test
    fun `maghrib in Patuakhali is close to the published calendar`() {
        // A prayer app showed 5:14 PM, and calendars add up to 3 minutes for caution.
        val t = PrayerTimes.forDate(LocalDate.of(2026, 11, 26), 22.3596, 90.3299, dhaka, hanafiAsr = true)
        assertTrue("was ${t[Prayer.MAGHRIB]}", minutes(t.getValue(Prayer.MAGHRIB)) in (17 * 60 + 10)..(17 * 60 + 15))
    }

    @Test
    fun `prayers are in order all year and hanafi asr is later`() {
        for (day in 0L until 365L step 15) {
            val date = LocalDate.of(2027, 1, 1).plusDays(day)
            val hanafi = PrayerTimes.forDate(date, 23.8103, 90.4125, dhaka, hanafiAsr = true)
            val shafi = PrayerTimes.forDate(date, 23.8103, 90.4125, dhaka, hanafiAsr = false)
            val order = Prayer.entries.map { hanafi.getValue(it) }
            assertEquals(order.sorted(), order)
            assertTrue(hanafi.getValue(Prayer.ASR).isAfter(shafi.getValue(Prayer.ASR)))
            assertTrue(abs(minutes(hanafi.getValue(Prayer.DHUHR)) - 12 * 60) < 20)
        }
    }

    @Test
    fun `offset moves every prayer and far north may have no isha`() {
        val date = LocalDate.of(2027, 6, 21)
        val base = PrayerTimes.forDate(date, 23.8, 90.4, dhaka, true)
        val later = PrayerTimes.forDate(date, 23.8, 90.4, dhaka, true, offsetMinutes = 3)
        Prayer.entries.forEach { assertEquals(base.getValue(it).plusMinutes(3), later.getValue(it)) }
        assertNull(PrayerTimes.forDate(date, 65.0, 25.0, ZoneId.of("Europe/Helsinki"), true)[Prayer.ISHA])
    }

    @Test
    fun `a prayer counts as started only within the window`() {
        val times = PrayerTimes.forDate(LocalDate.of(2027, 1, 1), 23.8, 90.4, dhaka, true)
        val asr = times.getValue(Prayer.ASR).toInstant().toEpochMilli()
        assertEquals(Prayer.ASR, PrayerTimes.startedWithin(times, asr + 1_000, 60_000))
        assertNull(PrayerTimes.startedWithin(times, asr - 1, 60_000))
        assertNull(PrayerTimes.startedWithin(times, asr + 60_000, 60_000))
    }

    @Test
    fun `a-b marks start, end, then clears`() {
        val a = AbRepeat.next(null, "x", 5_000)
        assertEquals(AbSection("x", 5_000, null), a)
        val b = AbRepeat.next(a, "x", 9_000)
        assertEquals(AbSection("x", 5_000, 9_000), b)
        assertNull(AbRepeat.next(b, "x", 7_000))
        assertEquals(AbSection("x", 3_000, null), AbRepeat.next(a, "x", 3_000))
        assertEquals(AbSection("y", 1_000, null), AbRepeat.next(b, "y", 1_000))
    }

    @Test
    fun `a-b jumps back only past the end`() {
        val ab = AbRepeat()
        ab.mark("x", 5_000)
        assertNull(ab.jumpTarget(99_000))
        ab.mark("x", 9_000)
        assertNull(ab.jumpTarget(8_999))
        assertEquals(5_000L, ab.jumpTarget(9_000))
        ab.onTrackChanged("y")
        assertNull(ab.section.value)
    }

    @Test
    fun `crossfade keeps equal power`() {
        assertEquals(1f to 0f, Crossfader.gains(0, 6_000))
        assertEquals(0f to 1f, Crossfader.gains(6_000, 6_000))
        for (ms in 0L..6_000L step 500) {
            val (out, into) = Crossfader.gains(ms, 6_000)
            assertEquals(1f, out * out + into * into, 0.001f)
        }
    }

    @Test
    fun `alarm picks the next matching day`() {
        // A Friday.
        val now = ZonedDateTime.of(2027, 1, 1, 6, 0, 0, 0, dhaka)
        fun next(c: AlarmConfig) = AlarmClock.nextTrigger(c, now).toLocalDateTime().toString()
        assertEquals("2027-01-02T05:00", next(AlarmConfig(hour = 5)))
        assertEquals("2027-01-01T07:30", next(AlarmConfig(hour = 7, minute = 30)))
        assertEquals("2027-01-08T05:00", next(AlarmConfig(hour = 5, days = setOf(DayOfWeek.FRIDAY))))
        assertEquals("2027-01-03T05:00", next(AlarmConfig(hour = 5, days = setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY))))
        // Exactly now has already rung.
        assertEquals("2027-01-02T06:00", next(AlarmConfig(hour = 6)))
    }

    @Test
    fun `blocking a channel covers its topic channel but not others`() {
        val keys = setOf(ContentFilter.channelKey("Some Artist"), ContentFilter.videoKey("https://v/1"))
        assertFalse(ContentFilter.allows(keys, "https://v/2", "Some Artist - Topic"))
        assertFalse(ContentFilter.allows(keys, "https://v/1", "Other"))
        assertTrue(ContentFilter.allows(keys, "https://v/2", "Some Artist Fans"))
        assertTrue(ContentFilter.allows(keys, "https://v/2", ""))
    }

    @Test
    fun `listening is summed per calendar day`() {
        val now = ZonedDateTime.of(2027, 1, 7, 12, 0, 0, 0, dhaka)
        fun at(day: Int, hour: Int) = ZonedDateTime.of(2027, 1, day, hour, 0, 0, 0, dhaka).toInstant().toEpochMilli()
        val days = InsightsRepository.perDay(
            listOf(ListenMoment(at(7, 1), 100), ListenMoment(at(7, 11), 50), ListenMoment(at(6, 23), 7)),
            now.toInstant().toEpochMilli(),
            dhaka,
        )
        assertEquals(7, days.size)
        assertEquals(LocalDate.of(2027, 1, 1), days.first().first)
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 7L, 150L), days.map { it.second })
    }

    @Test
    fun `only old or finished-with downloads are suggested for removal`() {
        val day = 24L * 60 * 60 * 1000
        val now = 1000 * day
        assertFalse(StorageViewModel.suggestRemoval(now - 30 * day, null, now))
        assertTrue(StorageViewModel.suggestRemoval(now - 61 * day, null, now))
        assertFalse(StorageViewModel.suggestRemoval(now - 90 * day, now - 2 * day, now))
        assertTrue(StorageViewModel.suggestRemoval(now - 90 * day, now - 15 * day, now))
    }
}
