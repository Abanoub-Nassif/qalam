package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The AINOTE 2 tool shape: a thin ink icon with its name underneath, no pill, and the selected
 * tool shown by a quiet outline instead of a filled button. Groups are separated by a hairline.
 */
@Composable
fun ToolButton(
    icon: String,
    label: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    width: Dp = 52.dp,
    description: String? = null,
    onClick: () -> Unit,
) {
    val alpha = when {
        !enabled -> 0.25f
        selected -> 0.95f
        else -> 0.7f
    }
    Column(
        Modifier
            .width(width)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (selected) {
                    Modifier
                        .background(InkBlack.copy(alpha = 0.05f))
                        .border(1.dp, InkBlack.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            InkIcon(icon, size = 21.dp, alpha = alpha, description = description ?: label)
        }
        if (label != null) {
            Text(
                label,
                fontSize = 9.sp,
                color = InkBlack.copy(alpha = if (enabled) 0.75f else 0.3f),
                maxLines = 1,
            )
        }
    }
}

/** The hairline that separates tool groups, like the divider on the tablet's toolbar. */
@Composable
fun ToolDivider() {
    Box(Modifier.width(1.dp).height(30.dp).background(InkBlack.copy(alpha = 0.15f)))
}

/** A segmented control in the tablet's style: outlined, the active segment filled quietly. */
@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    androidx.compose.foundation.layout.Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, InkBlack.copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
    ) {
        options.forEachIndexed { index, option ->
            val active = index == selectedIndex
            Box(
                Modifier
                    .background(if (active) InkBlack.copy(alpha = 0.08f) else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    option,
                    fontSize = 11.sp,
                    color = InkBlack.copy(alpha = if (active) 0.9f else 0.55f),
                )
            }
        }
    }
}
