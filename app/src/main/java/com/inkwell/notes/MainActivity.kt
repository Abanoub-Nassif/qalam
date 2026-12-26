package com.inkwell.notes

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import com.inkwell.notes.data.Backup
import com.inkwell.notes.ui.InkwellApp
import com.inkwell.notes.ui.InkwellTheme
import com.inkwell.notes.ui.RecoveryFailedScreen

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        // Notes are private: keep them out of the screenshot and the recents thumbnail.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        // A restore that was killed mid-swap left its old folders beside the live ones. If they
        // cannot be put back, the app stays closed: opening it would write into a mixed state.
        val failure = runCatching { Backup.recoverInterrupted(this) }.exceptionOrNull()
        setContent {
            InkwellTheme {
                var blocked by remember { mutableStateOf(failure) }
                val stuck = blocked
                if (stuck == null) {
                    InkwellApp()
                } else {
                    RecoveryFailedScreen(stuck.message) {
                        blocked = runCatching { Backup.recoverInterrupted(this@MainActivity) }.exceptionOrNull()
                    }
                }
            }
        }
    }
}
