package com.inkwell.notes

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.inkwell.notes.ui.InkwellApp
import com.inkwell.notes.ui.InkwellTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        setContent {
            InkwellTheme {
                InkwellApp()
            }
        }
    }
}
