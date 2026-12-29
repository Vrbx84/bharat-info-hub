package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.WeatherSubMode
import com.bharatinfohub.app.ui.components.NoticeBanner
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.theme.LocalResContext

@Composable
fun WeatherMandiSection(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val res = LocalResContext.current
    val selectedState = state.selectedState ?: return

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.weatherSubMode == WeatherSubMode.WEATHER,
            onClick = { viewModel.selectWeatherSubMode(WeatherSubMode.WEATHER) },
            label = { Text(res.getString(R.string.chip_weather)) }
        )
        FilterChip(
            selected = state.weatherSubMode == WeatherSubMode.MANDI,
            onClick = { viewModel.selectWeatherSubMode(WeatherSubMode.MANDI) },
            label = { Text(res.getString(R.string.chip_mandi)) }
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickerBox(
            modifier = Modifier.weight(1f),
            label = res.getString(R.string.label_state_ut_36),
            value = GeoRepository.displayName(selectedState, state.isHindi),
            onClick = {
                onOpenPicker(
                    PickerRequest(
                        title = res.getString(R.string.picker_state_ut),
                        items = state.states.map { GeoRepository.displayName(it, state.isHindi) },
                        matcher = { idx, label, filter ->
                            val st = state.states[idx]
                            label.contains(filter, ignoreCase = true) ||
                                st.nameEn.contains(filter, ignoreCase = true) ||
                                st.nameHi.contains(filter, ignoreCase = true)
                        },
                        onSelect = { idx -> viewModel.selectState(state.states[idx]) }
                    )
                )
            }
        )
        PickerBox(
            modifier = Modifier.weight(1f),
            label = res.getString(R.string.label_city_district),
            value = state.selectedDistrict,
            onClick = {
                onOpenPicker(
                    PickerRequest(
                        title = res.getString(R.string.picker_district),
                        items = selectedState.districts,
                        matcher = { idx, _, filter ->
                            GeoRepository.districtMatches(selectedState, selectedState.districts[idx], filter)
                        },
                        onSelect = { idx ->
                            val d = selectedState.districts[idx]
                            viewModel.selectDistrict(d)
                            if (state.weatherSubMode == WeatherSubMode.WEATHER) {
                                viewModel.updateQuery(d)
                            }
                        }
                    )
                )
            }
        )
    }

    if (state.weatherSubMode == WeatherSubMode.MANDI && state.mandiUsingSampleKey) {
        NoticeBanner(text = res.getString(R.string.mandi_sample_key_notice))
    }
}
