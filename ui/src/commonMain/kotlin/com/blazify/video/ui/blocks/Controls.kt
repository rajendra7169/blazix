package com.blazify.video.ui.blocks

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes

/** A filter or choice. The chosen chip fills in, softly. */
@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Blazix.colors
    val fill by animateColorAsState(if (selected) colors.text else colors.surface, tween(BlazixMotion.QUICK_MS * 2))
    val ink by animateColorAsState(if (selected) colors.ground else colors.text, tween(BlazixMotion.QUICK_MS * 2))
    val edge by animateColorAsState(if (selected) colors.text else colors.line, tween(BlazixMotion.QUICK_MS * 2))
    val press = rememberPress()
    Box(
        modifier
            .height(40.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(fill)
            .border(1.dp, edge, BlazixShapes.pill)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .semantics { this.selected = selected; role = Role.Tab }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Blazix.type.label.copy(color = ink))
    }
}

/** The main action on a screen: an ember pill. */
@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    Box(
        modifier
            .height(44.dp)
            .pressScale(press)
            .clip(BlazixShapes.pill)
            .background(Blazix.colors.accent)
            .clickable(interactionSource = press, indication = null, onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Blazix.type.label.copy(color = Blazix.colors.onAccent))
    }
}

/** An on/off switch whose knob glides across and whose track warms to ember. */
@Composable
fun Toggle(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = Blazix.colors
    val track by animateColorAsState(if (checked) colors.accent else colors.line, tween(250))
    val knob by animateColorAsState(if (checked) colors.onAccent else colors.muted, tween(250))
    val shift by animateDpAsState(if (checked) 18.dp else 0.dp, tween(250, easing = BlazixMotion.easeOut))
    Box(modifier.width(44.dp).height(26.dp).clip(BlazixShapes.pill).background(track).padding(3.dp)) {
        Box(Modifier.offset(x = shift).size(20.dp).clip(CircleShape).background(knob))
    }
}

/** A setting: what it is, what it does, and its switch. The whole row is the target. */
@Composable
fun ToggleRow(title: String, help: String?, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize))
            help?.let { Text(it, style = Blazix.type.caption) }
        }
        Toggle(checked)
    }
}

/** A section's heading, with an optional link on the right such as "See all". */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(title, style = Blazix.type.heading, modifier = Modifier.weight(1f))
        action?.let {
            Text(it, style = Blazix.type.caption, modifier = Modifier.clickable(onClick = onAction).padding(vertical = 4.dp))
        }
    }
}
