package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.UpSearchMode
import com.bharatinfohub.app.ui.components.ErrorBanner
import com.bharatinfohub.app.ui.components.NoticeBanner
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@Composable
fun LandRecordsSection(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    val selectedState = state.selectedState ?: return
    val isUp = GeoRepository.isUttarPradesh(selectedState.nameEn)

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
        if (isUp) {
            val upDist = state.upDistrict
            PickerBox(
                modifier = Modifier.weight(1f),
                label = res.getString(R.string.label_up_district_75),
                value = upDist?.let { if (state.isHindi) it.hi else it.en }.orEmpty(),
                onClick = {
                    val upState = state.states.firstOrNull { GeoRepository.isUttarPradesh(it.nameEn) }
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_district),
                            items = UpBhulekhNativeApi.districts.map { "${it.hi} (${it.en})" },
                            matcher = { idx, label, filter ->
                                val d = UpBhulekhNativeApi.districts[idx]
                                label.contains(filter, ignoreCase = true) ||
                                    (upState != null && GeoRepository.districtMatches(upState, d.en, filter))
                            },
                            onSelect = { idx -> viewModel.selectUpDistrict(UpBhulekhNativeApi.districts[idx]) }
                        )
                    )
                }
            )
        } else {
            PickerBox(
                modifier = Modifier.weight(1f),
                label = res.getString(R.string.label_district),
                value = state.selectedDistrict,
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_district),
                            items = selectedState.districts,
                            matcher = { idx, _, filter ->
                                GeoRepository.districtMatches(selectedState, selectedState.districts[idx], filter)
                            },
                            onSelect = { idx -> viewModel.selectDistrict(selectedState.districts[idx]) }
                        )
                    )
                }
            )
        }
    }

    if (isUp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickerBox(
                modifier = Modifier.weight(1f),
                label = res.getString(R.string.label_tehsil),
                enabled = !state.upTehsilsLoading && state.upTehsils.isNotEmpty(),
                value = when {
                    state.upTehsilsLoading -> res.getString(R.string.land_tehsils_loading, state.upTehsilsAttempt, state.upTehsilsMaxAttempts)
                    state.upTehsil != null -> if (state.isHindi) state.upTehsil.hi else state.upTehsil.en
                    else -> res.getString(R.string.label_not_available)
                },
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_tehsil),
                            items = state.upTehsils.map { "${it.hi} (${it.en})" },
                            onSelect = { idx -> viewModel.selectUpTehsil(state.upTehsils[idx]) }
                        )
                    )
                },
                endIcon = if (state.upTehsilsLoading) {
                    @Composable { 
                        androidx.compose.foundation.layout.Row(
                            modifier = androidx.compose.ui.Modifier.padding(end = 8.dp)
                        ) {
                            androidx.compose.foundation.layout.Box(
                                modifier = androidx.compose.ui.Modifier.size(16.dp),
                                contentAlignment = androidx.compose.ui.Alignment.Center
                            ) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = androidx.compose.ui.Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = p.accent
                                )
                            }
                        }
                    }
                } else null,
                trailingContent = if (state.upTehsilsError != null) {
                    @Composable {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { viewModel.loadUpTehsils(forceRefresh = true) },
                            modifier = androidx.compose.ui.Modifier.padding(start = 8.dp),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = androidx.compose.ui.graphics.Color.Transparent
                            )
                        ) {
                            Text(res.getString(R.string.label_retry), fontSize = 11.sp)
                        }
                    }
                } else null
            )
            PickerBox(
                modifier = Modifier.weight(1f),
                label = res.getString(R.string.label_village),
                enabled = !state.upVillagesLoading && state.upVillages.isNotEmpty(),
                value = when {
                    state.upVillagesLoading -> res.getString(R.string.land_villages_loading, state.upVillagesAttempt, state.upVillagesMaxAttempts)
                    state.upVillage != null -> if (state.isHindi) state.upVillage.hi else state.upVillage.en
                    state.upTehsil == null -> res.getString(R.string.label_select_parent_first, res.getString(R.string.label_tehsil))
                    else -> res.getString(R.string.label_not_available)
                },
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_village),
                            items = state.upVillages.map { "${it.hi} (${it.en})" },
                            onSelect = { idx -> viewModel.selectUpVillage(state.upVillages[idx]) }
                        )
                    )
                },
                endIcon = if (state.upVillagesLoading) {
                    @Composable {
                        androidx.compose.foundation.layout.Row(
                            modifier = androidx.compose.ui.Modifier.padding(end = 8.dp)
                        ) {
                            androidx.compose.foundation.layout.Box(
                                modifier = androidx.compose.ui.Modifier.size(16.dp),
                                contentAlignment = androidx.compose.ui.Alignment.Center
                            ) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = androidx.compose.ui.Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = p.accent
                                )
                            }
                        }
                    }
                } else null,
                trailingContent = if (state.upVillagesError != null) {
                    @Composable {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { viewModel.loadUpVillages(forceRefresh = true) },
                            modifier = androidx.compose.ui.Modifier.padding(start = 8.dp),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = androidx.compose.ui.graphics.Color.Transparent
                            )
                        ) {
                            Text(res.getString(R.string.label_retry), fontSize = 11.sp)
                        }
                    }
                } else null
            )
        }
        state.upTehsilsError?.let { err ->
            ErrorBanner(
                message = res.getString(R.string.error_up_tehsils, err),
                onRetry = { viewModel.loadUpTehsils(forceRefresh = true) }
            )
        }
        state.upVillagesError?.let { err ->
            ErrorBanner(
                message = res.getString(R.string.error_up_villages, err),
                onRetry = { viewModel.loadUpVillages(forceRefresh = true) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.upSearchMode == UpSearchMode.GATA,
                onClick = { viewModel.selectUpSearchMode(UpSearchMode.GATA) },
                label = { Text(res.getString(R.string.chip_gata)) }
            )
            FilterChip(
                selected = state.upSearchMode == UpSearchMode.KHATA,
                onClick = { viewModel.selectUpSearchMode(UpSearchMode.KHATA) },
                label = { Text(res.getString(R.string.chip_khata)) }
            )
            FilterChip(
                selected = state.upSearchMode == UpSearchMode.NAME,
                onClick = { viewModel.selectUpSearchMode(UpSearchMode.NAME) },
                label = { Text(res.getString(R.string.chip_name)) }
            )
        }
        OutlinedButton(
            onClick = { viewModel.openBhunaksha(state.query.trim()) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(res.getString(R.string.btn_up_bhunaksha), fontSize = 12.sp)
        }
    } else {
        val filteredVillages = state.nonUpLocalities.filter {
            state.nonUpBlock == null || PostalPinApi.groupLabel(it) == state.nonUpBlock
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickerBox(
                modifier = Modifier.weight(1f),
                label = res.getString(R.string.label_tehsil_block),
                enabled = !state.nonUpLocLoading && state.nonUpBlocks.isNotEmpty(),
                value = when {
                    state.nonUpLocLoading -> res.getString(R.string.land_pincode_extracting, (state.pincodeDbProgress * 100).toInt())
                    state.nonUpBlock != null -> state.nonUpBlock
                    else -> res.getString(R.string.label_not_available)
                },
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_block),
                            items = state.nonUpBlocks,
                            onSelect = { idx -> viewModel.selectNonUpBlock(state.nonUpBlocks[idx]) }
                        )
                    )
                },
                endIcon = if (state.nonUpLocLoading) {
                    @Composable {
                        androidx.compose.foundation.layout.Row(
                            modifier = androidx.compose.ui.Modifier.padding(end = 8.dp)
                        ) {
                            androidx.compose.foundation.layout.Box(
                                modifier = androidx.compose.ui.Modifier.size(16.dp),
                                contentAlignment = androidx.compose.ui.Alignment.Center
                            ) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = androidx.compose.ui.Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = p.accent
                                )
                            }
                        }
                    }
                } else null,
                trailingContent = if (state.nonUpError != null) {
                    @Composable {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { viewModel.loadNonUpLocalities(forceRefresh = true) },
                            modifier = androidx.compose.ui.Modifier.padding(start = 8.dp),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = androidx.compose.ui.graphics.Color.Transparent
                            )
                        ) {
                            Text(res.getString(R.string.label_retry), fontSize = 11.sp)
                        }
                    }
                } else null
            )
            PickerBox(
                modifier = Modifier.weight(1f),
                label = res.getString(R.string.label_village_area_pin),
                enabled = !state.nonUpLocLoading && filteredVillages.isNotEmpty(),
                value = when {
                    state.nonUpLocLoading -> res.getString(R.string.label_loading)
                    state.nonUpVillage != null -> "${state.nonUpVillage.name} (${state.nonUpVillage.pincode})"
                    else -> res.getString(R.string.label_not_available)
                },
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_area),
                            items = filteredVillages.map { "${it.name} (${it.pincode})" },
                            onSelect = { idx -> viewModel.selectNonUpVillage(filteredVillages[idx]) }
                        )
                    )
                }
            )
        }
        state.nonUpError?.let { err ->
            ErrorBanner(
                message = err,
                onRetry = { viewModel.loadNonUpLocalities(forceRefresh = true) }
            )
        }
        if (!state.nonUpLocLoading && state.nonUpError == null) {
            when (state.nonUpMatchScope) {
                LocalityMatchScope.STATE_ONLY_FALLBACK -> NoticeBanner(
                    text = res.getString(R.string.non_up_state_fallback_notice, GeoRepository.displayName(selectedState, state.isHindi))
                )
                LocalityMatchScope.NONE -> if (state.selectedDistrict.isNotBlank()) {
                    NoticeBanner(text = res.getString(R.string.non_up_no_localities_notice))
                }
                LocalityMatchScope.STRICT_DISTRICT -> Unit
            }
        }
        Text(text = res.getString(R.string.non_up_land_note), fontSize = 11.sp, color = p.textSecondary)
        val info = StatePortals.byState[selectedState.nameEn]
        if (info != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val loc = listOfNotNull(
                            state.nonUpVillage?.name,
                            state.selectedDistrict.takeIf { it.isNotBlank() }
                        ).joinToString(", ")
                        viewModel.openPortalInApp(
                            url = info.landUrl,
                            title = info.landPortalName,
                            copyLabel = if (loc.isNotBlank()) res.getString(R.string.clip_label_location) else null,
                            copyValue = loc.takeIf { it.isNotBlank() }
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(info.landPortalName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.5.sp)
                }
                if (info.mapUrl != null) {
                    OutlinedButton(onClick = {
                        viewModel.openPortalInApp(info.mapUrl, "${info.landPortalName} Map")
                    }) {
                        Text(res.getString(R.string.btn_land_map), fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}
