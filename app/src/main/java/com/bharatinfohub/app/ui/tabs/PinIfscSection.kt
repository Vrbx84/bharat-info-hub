package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.PinSubMode
import com.bharatinfohub.app.ui.theme.LocalResContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PinIfscSection(
    state: MainUiState,
    viewModel: MainViewModel
) {
    val res = LocalResContext.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FilterChip(
            selected = state.pinSubMode == PinSubMode.PIN_CODE,
            onClick = { viewModel.selectPinSubMode(PinSubMode.PIN_CODE) },
            label = { Text(res.getString(R.string.chip_pin_code)) }
        )
        FilterChip(
            selected = state.pinSubMode == PinSubMode.AREA_NAME,
            onClick = { viewModel.selectPinSubMode(PinSubMode.AREA_NAME) },
            label = { Text(res.getString(R.string.chip_pin_area)) }
        )
        FilterChip(
            selected = state.pinSubMode == PinSubMode.IFSC,
            onClick = { viewModel.selectPinSubMode(PinSubMode.IFSC) },
            label = { Text(res.getString(R.string.chip_ifsc)) }
        )
    }
}
