package com.inkwell.notes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RecordingStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val id = "11111111-2222-3333-4444-555555555555"

    @Test
    fun theIndexNeverStoresAnAbsolutePath() {
        val a = tmp.newFolder("phone-a")
        val audio = File(a, "$id.aac").apply { writeBytes(ByteArray(64) { 1 }) }
        val store = RecordingStore(a)
        store.save(Recording(id = id, noteId = "n1", path = audio.absolutePath, createdAt = 1L, durationMs = 2L))

        val index = File(a, "recordings.json").readText()
        assertFalse(index.contains(a.absolutePath))
        assertTrue(index.contains("$id.aac"))
    }

    @Test
    fun pathsAreRebuiltOnTheDeviceTheBackupLandsOn() {
        val a = tmp.newFolder("phone-a2")
        val audio = File(a, "$id.aac").apply { writeBytes(ByteArray(64) { 1 }) }
        RecordingStore(a).save(Recording(id = id, noteId = "n1", path = audio.absolutePath, createdAt = 1L, durationMs = 2L))

        // The same two files, now on another phone.
        val b = tmp.newFolder("phone-b")
        File(a, "$id.aac").copyTo(File(b, "$id.aac"))
        File(a, "recordings.json").copyTo(File(b, "recordings.json"))

        val restored = RecordingStore(b).all()
        assertEquals(1, restored.size)
        assertTrue(restored[0].path.startsWith(b.absolutePath))
        assertTrue(File(restored[0].path).isFile)
    }

    @Test
    fun anIndexFromAnOlderBuildWithAnAbsolutePathStillResolves() {
        val b = tmp.newFolder("phone-c")
        File(b, "$id.aac").writeBytes(ByteArray(64) { 1 })
        File(b, "recordings.json").writeText(
            """[{"id":"$id","noteId":"n1","path":"/data/user/0/com.inkwell.notes/files/recordings/$id.aac","createdAt":1,"durationMs":2}]"""
        )

        val restored = RecordingStore(b).all()
        assertEquals(1, restored.size)
        assertEquals(File(b, "$id.aac").absolutePath, restored[0].path)
    }

    @Test
    fun anIndexWithAnUnsafeIdIsIgnored() {
        val b = tmp.newFolder("phone-d")
        File(b, "recordings.json").writeText(
            """[{"id":"../../evil","noteId":"n1","path":"../../evil.aac","createdAt":1,"durationMs":2}]"""
        )
        assertTrue(RecordingStore(b).all().isEmpty())
    }

    @Test
    fun deleteRemovesTheAudioItResolved() {
        val b = tmp.newFolder("phone-e")
        val audio = File(b, "$id.aac").apply { writeBytes(ByteArray(64) { 1 }) }
        val store = RecordingStore(b)
        store.save(Recording(id = id, noteId = "n1", path = audio.absolutePath, createdAt = 1L, durationMs = 2L))
        store.delete(store.all().first())
        assertFalse(audio.exists())
        assertTrue(store.all().isEmpty())
    }
}
