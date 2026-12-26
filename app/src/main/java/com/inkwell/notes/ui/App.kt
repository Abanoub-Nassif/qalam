package com.inkwell.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class NavItem(val label: String, val screen: Screen, val icon: String)

private val NAV = listOf(
    NavItem("ملاحظات", Screen.Home, "notes"),
    NavItem("الجدول", Screen.Schedule, "calendar"),
    NavItem("قراءة", Screen.Reading, "book"),
    NavItem("قوالب", Screen.Templates, "pages"),
    NavItem("إعدادات", Screen.SettingsScreen, "settings"),
)

@Composable
fun InkwellApp() {
    val context = LocalContext.current
    val state = remember { AppState(context) }
    // A PIN keeps the app shut: on launch, and again every time it comes back from the background.
    var unlocked by remember { mutableStateOf(!state.settings.hasPin) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && state.settings.hasPin) {
                unlocked = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    androidx.compose.runtime.LaunchedEffect(unlocked) {
        if (unlocked) state.start()
    }

    if (!unlocked) {
        LockScreen(
            damaged = state.settings.pinDamaged,
            initialFails = state.settings.lockFails,
            initialUntil = state.settings.lockUntil,
            onWrong = { state.settings.noteWrongPin(System.currentTimeMillis()) },
            onUnlock = {
                state.settings.clearWrongPins()
                unlocked = true
            },
            onCheck = { pin -> state.settings.pinMatches(pin) },
        )
        return
    }

    BackHandler(enabled = state.screen != Screen.Home) {
        state.screen = Screen.Home
    }

    state.consentRequest?.let {
        GeminiConsentDialog(
            onAccept = { state.grantConsent() },
            onDismiss = { state.dismissConsent() },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Paper)) {
        val wide = maxWidth >= 620.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                NavRail(state)
                Box(Modifier.weight(1f).fillMaxHeight()) { Content(state) }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { Content(state) }
                BottomBar(state)
            }
        }
    }
}

@Composable
private fun Content(state: AppState) {
    when (val screen = state.screen) {
        Screen.Home -> HomeScreen(state)
        is Screen.Editor -> {
            val note = state.note(screen.noteId)
            if (note == null) HomeScreen(state) else EditorScreen(state, note)
        }
        is Screen.Recorder -> {
            val note = state.note(screen.noteId)
            if (note == null) HomeScreen(state) else RecordScreen(state, note)
        }
        is Screen.MinutesView -> {
            val note = state.note(screen.noteId)
            if (note == null) HomeScreen(state) else MinutesScreen(state, note)
        }
        is Screen.Assistant -> {
            val note = state.note(screen.noteId)
            if (note == null) HomeScreen(state) else AssistantScreen(state, note)
        }
        Screen.Schedule -> ScheduleScreen(state)
        Screen.Reading -> ReadingScreen(state)
        Screen.Templates -> TemplatesScreen(state)
        Screen.SettingsScreen -> SettingsScreen(state)
    }
}

@Composable
private fun NavRail(state: AppState) {
    Column(
        Modifier.width(96.dp).fillMaxHeight().background(PaperCard).padding(vertical = 24.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Inkwell", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkBlack,
            modifier = Modifier.padding(bottom = 12.dp))
        for (item in NAV) {
            val selected = state.screen::class == item.screen::class
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (selected) InkBlack.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { state.screen = item.screen },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    InkIcon(item.icon, size = 22.dp, alpha = if (selected) 0.95f else 0.5f)
                    Text(item.label, fontSize = 11.sp, color = InkBlack.copy(alpha = if (selected) 0.9f else 0.55f))
                }
            }
        }
    }
}

@Composable
private fun BottomBar(state: AppState) {
    Row(
        Modifier.fillMaxWidth().height(62.dp).background(PaperCard).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (item in NAV) {
            val selected = state.screen::class == item.screen::class
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable { state.screen = item.screen },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    InkIcon(item.icon, size = 22.dp, alpha = if (selected) 0.95f else 0.45f)
                    Text(item.label, fontSize = 10.sp, color = InkBlack.copy(alpha = if (selected) 0.95f else 0.45f))
                }
            }
        }
    }
}
