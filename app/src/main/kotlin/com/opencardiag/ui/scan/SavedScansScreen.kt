package com.opencardiag.ui.scan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.opencardiag.R
import com.opencardiag.core.obd.capture.ScanProgress
import com.opencardiag.ui.theme.Spacing

/** The saved scans, opened from the connect screen: no car needed to look at them or share them. */
@Composable
fun SavedScansScreen(
    state: ScanUiState,
    onEvent: (ScanEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    Column(modifier = modifier.fillMaxSize()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = Spacing.sm, top = Spacing.sm)) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
        }
        ScanContent(state, isConnected = false, onEvent = onEvent)
    }
}

/** A thin line under the tabs while a scan runs. */
@Composable
fun ScanProgressBar(progress: ScanProgress) {
    val label = stringResource(R.string.scan_running)
    LinearProgressIndicator(
        progress = { progress.fraction },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
    )
}
