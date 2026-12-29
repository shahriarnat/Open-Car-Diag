package com.opencardiag.ui.lights

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.opencardiag.R
import com.opencardiag.ui.Hint
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

/** The guide to dashboard lights; works without a car. [focus] is shown first and open. */
@Composable
fun LightGuideScreen(
    mil: MilReading,
    onBack: () -> Unit,
    onShowCodes: () -> Unit,
    modifier: Modifier = Modifier,
    focus: WarningLight? = null,
) {
    BackHandler(onBack = onBack)
    LightGuideContent(mil, onBack, onShowCodes, modifier, focus)
}

@Composable
fun LightGuideContent(
    mil: MilReading,
    onBack: () -> Unit,
    onShowCodes: () -> Unit,
    modifier: Modifier = Modifier,
    focus: WarningLight? = null,
) {
    val texts = rememberLightTexts()
    var query by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf<LampColor?>(null) }
    val found =
        remember(texts, query, color, focus) { texts.find(query, color).sortedByDescending { it == focus } }

    Box(modifier = modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = Spacing.maxContentWidth).fillMaxSize(),
            contentPadding = PaddingValues(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "title") { Title(onBack) }
            item(key = "stop_first") { StopFirst() }
            item(key = "search") { SearchField(query) { query = it } }
            item(key = "colors") { ColorFilter(texts.colors, color) { color = it } }
            items(found, key = { it.name }, contentType = { WarningLight::class }) { light ->
                texts[light]?.let { text ->
                    LightCard(light, text, texts, shownColor = color, startsOpen = light == focus) {
                        if (light == WarningLight.CHECK_ENGINE) MilStatus(mil, onShowCodes)
                    }
                }
            }
            if (found.isEmpty()) item(key = "none") { Text(stringResource(R.string.lights_none_found)) }
            item(key = "notes") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Hint(stringResource(R.string.lights_check_hint))
                    Hint(stringResource(R.string.lights_disclaimer))
                }
            }
        }
    }
}

@Composable
private fun Title(onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
        }
        Text(
            stringResource(R.string.lights_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun StopFirst() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
    ) {
        Row(modifier = Modifier.padding(Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Icon(painterResource(R.drawable.ic_warning), contentDescription = null)
            Text(stringResource(R.string.lights_stop_first), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.lights_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.lights_search_clear))
                }
            }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColorFilter(
    names: Map<String, String>,
    selected: LampColor?,
    onSelect: (LampColor?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            (listOf(null) + LampColor.entries).forEach { color ->
                FilterChip(
                    selected = selected == color,
                    onClick = { onSelect(color) },
                    label = { Text(color?.let { names[it.name] } ?: stringResource(R.string.lights_all_colors)) },
                    leadingIcon = color?.let { { LampDot(it) } },
                )
            }
        }
        Hint(stringResource(R.string.lights_colors_hint))
        Hint(stringResource(R.string.lights_display_hint))
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun LightGuidePreview() {
    OcdTheme { LightGuideContent(MilReading.ON, onBack = {}, onShowCodes = {}, focus = WarningLight.CHECK_ENGINE) }
}
