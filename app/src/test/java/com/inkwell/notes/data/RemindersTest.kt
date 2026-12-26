package com.inkwell.notes.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindersTest {

    private val now = 1_000_000L

    private fun task(dueAt: Long, done: Boolean = false) =
        TaskItem(id = "t1", title = "مهمة", dueAt = dueAt, done = done)

    @Test
    fun anOpenTaskInTheFutureGetsAnAlarm() {
        assertTrue(Reminders.shouldNotify(task(now + 60_000), now))
    }

    @Test
    fun aTaskThatIsAlreadyPastDoesNotGetANewAlarm() {
        assertFalse(Reminders.shouldNotify(task(now - 1), now))
    }

    @Test
    fun aDoneTaskDoesNotGetAnAlarm() {
        assertFalse(Reminders.shouldNotify(task(now + 60_000, done = true), now))
    }

    @Test
    fun aTaskWithNoTimeDoesNotGetAnAlarm() {
        assertFalse(Reminders.shouldNotify(task(0L), now))
    }
}
