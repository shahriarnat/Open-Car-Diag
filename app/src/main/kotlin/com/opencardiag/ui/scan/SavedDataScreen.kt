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
import com.opencardiag.ui.history.CodeHistoryCard
import com.opencardiag.ui.history.HistoryEvent
import com.opencardiag.ui.history.HistoryUiState
import com.opencardiag.ui.history.RecordingsCard
import com.opencardiag.ui.history.SavedTripsCard
import com.opencardiag.ui.theme.Spacing

/** Everything saved on the phone, opened from the connect screen: no car needed to look at it or share it. */
@Composable
fun SavedDataScreen(
    state: ScanUiState,
    history: HistoryUiState,
    onEvent: (ScanEvent) -> Unit,
    onHistoryEvent: (HistoryEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    Column(modifier = modifier.fillMaxSize()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = Spacing.sm, top = Spacing.sm)) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
        }
        ScanContent(state, isConnected = false, onEvent = onEvent) {
            CodeHistoryCard(history.checks, onHistoryEvent)
            SavedTripsCard(history.trips, onHistoryEvent)
            RecordingsCard(history.recordings, onHistoryEvent)
        }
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
