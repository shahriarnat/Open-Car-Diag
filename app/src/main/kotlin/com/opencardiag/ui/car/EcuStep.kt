package com.opencardiag.ui.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.opencardiag.R
import com.opencardiag.core.obd.vehicle.Confidence
import com.opencardiag.core.obd.vehicle.IranianEcuCatalog
import com.opencardiag.ui.theme.LocalStatusColors
import com.opencardiag.ui.theme.Spacing

/**
 * The engine ECU of an Iranian car. "I don't know" comes first and detects automatically; every named ECU carries
 * its catalog confidence, since few are verified on a real car.
 */
@Composable
internal fun EcuStep(
    model: CarModel,
    onPick: (String?) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        CarPhoto(model.photo)
        Text(
            stringResource(R.string.car_ecu_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EcuRow(
            title = stringResource(R.string.ecu_unknown),
            subtitle = stringResource(R.string.ecu_unknown_desc),
            onClick = { onPick(null) },
        ) {
            Icon(
                painterResource(R.drawable.ic_car),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        model.ecuIds.mapNotNull(IranianEcuCatalog::byId).forEach { profile ->
            EcuRow(title = profile.ecuName, subtitle = null, onClick = { onPick(profile.id) }) {
                ConfidenceChip(profile.confidence)
            }
        }
    }
}

@Composable
private fun EcuRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            trailing()
        }
    }
}

/** A labelled badge for how sure the catalog is about an ECU profile. */
@Composable
internal fun ConfidenceChip(confidence: Confidence) {
    val status = LocalStatusColors.current
    val (label, container, content) =
        when (confidence) {
            Confidence.VERIFIED -> {
                Triple(R.string.confidence_verified, status.okContainer, status.onOkContainer)
            }

            Confidence.UNOFFICIAL -> {
                Triple(
                    R.string.confidence_unofficial,
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }

            Confidence.CONFLICTING -> {
                Triple(
                    R.string.confidence_conflicting,
                    MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.small) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        )
    }
}
