package com.inkwell.notes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RepeatTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int = 9): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, 0, 0)
        }.timeInMillis

    private fun dayOf(millis: Long): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return Triple(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun dailyMovesOneDayAndKeepsTheTime() {
        val start = at(2026, Calendar.MARCH, 10)
        val next = Repeat.next("DAILY", start)
        assertEquals(Triple(2026, Calendar.MARCH, 11), dayOf(next))
        val cal = Calendar.getInstance().apply { timeInMillis = next }
        assertEquals(9, cal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun weeklyMovesSevenDays() {
        val start = at(2026, Calendar.MARCH, 10)
        assertEquals(Triple(2026, Calendar.MARCH, 17), dayOf(Repeat.next("WEEKLY", start)))
    }

    @Test
    fun monthlyMovesAMonthAndClampsShortMonths() {
        assertEquals(Triple(2026, Calendar.APRIL, 10), dayOf(Repeat.next("MONTHLY", at(2026, Calendar.MARCH, 10))))
        // 31 January has no February twin, so the calendar clamps it to the last day.
        val clamped = dayOf(Repeat.next("MONTHLY", at(2026, Calendar.JANUARY, 31)))
        assertEquals(2026, clamped.first)
        assertEquals(Calendar.FEBRUARY, clamped.second)
        assertTrue(clamped.third == 28 || clamped.third == 29)
    }

    @Test
    fun noRepeatStaysWhereItIs() {
        val start = at(2026, Calendar.MARCH, 10)
        assertEquals(start, Repeat.next(Repeat.NONE, start))
    }

    @Test
    fun cyclingGoesThroughEveryKindAndBack() {
        var kind = Repeat.NONE
        val seen = mutableListOf(kind)
        repeat(Repeat.KINDS.size) {
            kind = Repeat.cycle(kind)
            seen.add(kind)
        }
        assertEquals(Repeat.NONE, kind)
        assertEquals(listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "NONE"), seen)
    }

    @Test
    fun aRepeatingTaskKeepsItsKindThroughTheCodec() {
        val task = TaskItem(id = "t1", title = "مراجعة", dueAt = 5L, repeat = "WEEKLY")
        val back = TaskCodec.fromJson(TaskCodec.toJson(listOf(task))).single()
        assertEquals("WEEKLY", back.repeat)
        assertEquals("مراجعة", back.title)
    }

    @Test
    fun anOldTaskFileReadsAsNotRepeating() {
        val back = TaskCodec.fromJson("""[{"id":"t1","title":"قديمة","dueAt":1}]""").single()
        assertEquals(Repeat.NONE, back.repeat)
    }
}
