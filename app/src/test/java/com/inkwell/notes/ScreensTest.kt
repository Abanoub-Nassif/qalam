package com.inkwell.notes

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.inkwell.notes.data.TaskItem
import com.inkwell.notes.ui.AppState
import com.inkwell.notes.ui.AssistantScreen
import com.inkwell.notes.ui.EditorScreen
import com.inkwell.notes.ui.HomeScreen
import com.inkwell.notes.ui.InkwellTheme
import com.inkwell.notes.ui.MinutesScreen
import com.inkwell.notes.ui.ReadingScreen
import com.inkwell.notes.ui.RecordScreen
import com.inkwell.notes.ui.ScheduleScreen
import com.inkwell.notes.ui.SettingsScreen
import com.inkwell.notes.ui.TemplatesScreen
import org.junit.Rule
import org.junit.Test

/**
 * Renders every screen at the size of the phone he actually uses: 720x1600 pixels, which is
 * 360x800 dp at 2x. Arabic is right-to-left, so the layout is rendered that way too.
 */
class ScreensTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(
            screenWidth = 720,
            screenHeight = 1600,
            xdpi = 320,
            ydpi = 320,
            density = Density.XHIGH,
        ),
        showSystemUi = false,
    )

    private fun state(): AppState {
        val s = AppState(paparazzi.context)
        val note = s.newNote("اجتماع الإدارة")
        note.transcript = "اتكلمنا عن الخطة الجديدة للمنتج ومواعيد التسليم، واتفقنا على مراجعة كل أسبوع."
        s.saveNote(note)
        s.upsertTask(TaskItem(id = "t1", title = "مراجعة الخطة مع الفريق", dueAt = System.currentTimeMillis(), focus = true))
        s.upsertTask(TaskItem(id = "t2", title = "تجهيز العرض", dueAt = System.currentTimeMillis()))
        return s
    }

    /** Screens that open a file picker need a registry owner; nothing is launched while rendering. */
    private class IdleRegistryOwner : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) = Unit
        }
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        paparazzi.snapshot(name) {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalActivityResultRegistryOwner provides IdleRegistryOwner(),
            ) {
                InkwellTheme { content() }
            }
        }
    }

    @Test
    fun home() {
        val s = state()
        shoot("01-home") { HomeScreen(s) }
    }

    @Test
    fun editor() {
        val s = state()
        val note = s.notes.first()
        shoot("02-editor") { EditorScreen(s, note) }
    }

    @Test
    fun recorder() {
        val s = state()
        val note = s.notes.first()
        shoot("03-recorder") { RecordScreen(s, note) }
    }

    @Test
    fun minutes() {
        val s = state()
        val note = s.notes.first()
        shoot("04-minutes") { MinutesScreen(s, note) }
    }

    @Test
    fun assistant() {
        val s = state()
        val note = s.notes.first()
        shoot("05-assistant") { AssistantScreen(s, note) }
    }

    @Test
    fun schedule() {
        val s = state()
        shoot("06-schedule") { ScheduleScreen(s) }
    }

    @Test
    fun reading() {
        val s = state()
        shoot("07-reading") { ReadingScreen(s) }
    }

    @Test
    fun templates() {
        val s = state()
        shoot("08-templates") { TemplatesScreen(s) }
    }

    @Test
    fun settings() {
        val s = state()
        shoot("09-settings") { SettingsScreen(s) }
    }
}
