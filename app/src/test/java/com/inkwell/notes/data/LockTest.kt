package com.inkwell.notes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTest {

    @Test
    fun theRightPinMatchesAndAWrongOneDoesNot() {
        val salt = Lock.newSalt()
        val hash = Lock.hash("4821", salt)
        assertTrue(Lock.matches("4821", salt, hash))
        assertFalse(Lock.matches("4822", salt, hash))
        assertFalse(Lock.matches("", salt, hash))
    }

    @Test
    fun twoSaltsGiveTwoHashesForTheSamePin() {
        val first = Lock.hash("1234", Lock.newSalt())
        val second = Lock.hash("1234", Lock.newSalt())
        assertFalse(first == second)
        assertEquals(64, first.length)
    }

    @Test
    fun nothingMatchesWhenThereIsNoPin() {
        assertFalse(Lock.matches("1234", "", ""))
        assertFalse(Lock.matches("1234", Lock.newSalt(), ""))
    }

    @Test
    fun aDamagedStoredPinIsDetectedByItsValueNotJustItsShape() {
        val salt = Lock.newSalt()
        val good = "$salt:${Lock.hash("1234", salt)}"
        assertFalse(Lock.damaged(good))
        assertNotNull(Lock.parse(good))

        assertFalse(Lock.damaged(""))
        assertTrue(Lock.damaged("salt"))
        assertTrue(Lock.damaged("$salt:"))
        assertTrue(Lock.damaged("zzz:zzz"))
        assertTrue(Lock.damaged("$salt:" + "0".repeat(63)))
    }

    @Test
    fun onlyFourToEightDigitsAreAccepted() {
        assertTrue(Lock.acceptable("1234"))
        assertTrue(Lock.acceptable("12345678"))
        assertFalse(Lock.acceptable("123"))
        assertFalse(Lock.acceptable("123456789"))
        assertFalse(Lock.acceptable("12a4"))
    }
}
