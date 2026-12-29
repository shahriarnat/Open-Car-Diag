package com.opencardiag.ui.lights

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.ui.Hint
import com.opencardiag.ui.UrgencyBadge
import com.opencardiag.ui.theme.LampColors
import com.opencardiag.ui.theme.Spacing

private val LampColor.color: Color
    get() =
        when (this) {
            LampColor.RED -> LampColors.red
            LampColor.AMBER -> LampColors.amber
            LampColor.GREEN -> LampColors.green
            LampColor.BLUE -> LampColors.blue
        }

/** A lamp color as it looks in a cluster; decorative, the color's name is always next to it. */
@Composable
internal fun LampDot(color: LampColor) {
    Box(
        Modifier
            .size(16.dp)
            .background(LampColors.cluster, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .padding(4.dp)
            .background(color.color, CircleShape),
    )
}

/**
 * One light. What to do, what flashing means and what differs in some cars are never hidden behind a tap: each can say
 * when to stop.
 * [status] is what the car says about this light, if anything.
 */
@Composable
internal fun LightCard(
    light: WarningLight,
    text: LightText,
    texts: LightTexts,
    shownColor: LampColor?,
    startsOpen: Boolean,
    modifier: Modifier = Modifier,
    status: @Composable () -> Unit = {},
) {
    var open by rememberSaveable(light) { mutableStateOf(startsOpen) }
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            LightHeader(light, text, texts, shownColor)
            Text(text.meaning, style = MaterialTheme.typography.bodyMedium)
            TextBlock(R.string.light_action_title, text.action)
            TextBlock(R.string.light_flashing_title, text.flashing)
            TextBlock(R.string.light_cars_title, text.cars)
            status()
            if (open) {
                TextBlock(R.string.light_causes_title, text.causes)
                TextBlock(R.string.light_looks_title, text.looks)
                Hint(
                    stringResource(
                        when (light.source) {
                            LightSource.HANDBOOK -> R.string.light_source_handbook
                            LightSource.REPAIR_SITES -> R.string.light_source_sites
                        },
                    ),
                )
            }
            TextButton(onClick = { open = !open }) {
                Icon(
                    painterResource(if (open) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Text(
                    stringResource(if (open) R.string.light_less else R.string.light_more),
                    modifier = Modifier.padding(start = Spacing.sm),
                )
            }
        }
    }
}

@Composable
private fun LightHeader(
    light: WarningLight,
    text: LightText,
    texts: LightTexts,
    shownColor: LampColor?,
) {
    val lamp = shownColor?.takeIf { it in light.colors } ?: light.colors.firstOrNull()
    Row(
        // One node for TalkBack.
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.background(LampColors.cluster, MaterialTheme.shapes.medium).padding(Spacing.md),
        ) {
            Icon(
                painterResource(light.icon),
                text.looks,
                modifier = Modifier.size(40.dp),
                tint =
                    lamp?.color ?: LampColors.unknown,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(text.name, style = MaterialTheme.typography.titleMedium)
            if (light.colors.isNotEmpty()) {
                Text(
                    light.colors.mapNotNull { texts.colors[it.name] }.joinToString(" / "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            UrgencyBadge(
                light.urgency,
                light.urgency?.let { texts.urgencies[it.name] } ?: stringResource(R.string.light_information),
            )
        }
    }
}

@Composable
private fun TextBlock(
    @StringRes title: Int,
    text: String?,
) {
    if (text == null) return
    Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun MilStatus(
    mil: MilReading,
    onShowCodes: () -> Unit,
) {
    Column {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val on = mil == MilReading.ON
            Icon(
                painterResource(if (on) R.drawable.ic_warning else R.drawable.ic_info),
                contentDescription = null,
                tint = if (on) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Text(
                stringResource(
                    when (mil) {
                        MilReading.NOT_CONNECTED -> R.string.light_mil_connect
                        MilReading.UNREAD -> R.string.light_mil_unread
                        MilReading.OFF -> R.string.mil_off
                        MilReading.ON -> R.string.mil_on
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (mil != MilReading.NOT_CONNECTED) {
            TextButton(onClick = onShowCodes) { Text(stringResource(R.string.light_show_codes)) }
        }
    }
}
