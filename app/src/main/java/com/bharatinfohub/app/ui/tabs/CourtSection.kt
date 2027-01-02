package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.UpVaadApi
import com.bharatinfohub.app.ui.CourtSubMode
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.components.ErrorBanner
import com.bharatinfohub.app.ui.components.NoticeBanner
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourtSection(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current

    // Toggle between All-India eCourts CNR & UP RCCMS / Vaad
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.courtSubMode == CourtSubMode.ECOURTS_CNR,
            onClick = { viewModel.selectCourtSubMode(CourtSubMode.ECOURTS_CNR) },
            label = { Text(res.getString(R.string.chip_ecourts)) }
        )
        FilterChip(
            selected = state.courtSubMode == CourtSubMode.UP_VAAD,
            onClick = { viewModel.selectCourtSubMode(CourtSubMode.UP_VAAD) },
            label = { Text(res.getString(R.string.chip_up_vaad)) }
        )
    }

    if (state.courtSubMode == CourtSubMode.ECOURTS_CNR) {
        // White-backed official eCourts captcha image (readable in Light & Dark mode) + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(1.dp, p.border, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = state.ecourtsCaptchaBitmap
                when {
                    state.ecourtsCaptchaBusy -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accent)
                        Text(res.getString(R.string.label_loading), fontSize = 11.5.sp, color = Color(0xFF334155))
                    }
                    bmp != null -> Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = res.getString(R.string.cd_captcha_image),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .padding(horizontal = 6.dp)
                    )
                    else -> Text(
                        text = res.getString(R.string.btn_load_captcha),
                        fontSize = 11.5.sp,
                        color = Color(0xFF475569)
                    )
                }
            }
            IconButton(
                onClick = { viewModel.loadEcourtsCaptcha() },
                enabled = !state.ecourtsCaptchaBusy
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = res.getString(R.string.btn_refresh_captcha),
                    tint = p.accent
                )
            }
        }

        if (state.ecourtsCaptchaDecodeError) {
            ErrorBanner(
                message = res.getString(R.string.error_captcha_decode),
                onRetry = { viewModel.loadEcourtsCaptcha() }
            )
        }

        OutlinedTextField(
            value = state.ecourtsCaptchaInput,
            onValueChange = { viewModel.updateEcourtsCaptchaInput(it) },
            singleLine = true,
            enabled = state.ecourtsCaptchaBitmap != null && !state.ecourtsCaptchaBusy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            label = { Text(res.getString(R.string.label_captcha)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
    } else {
        // UP RCCMS / Vaad (note: vaad.up.gov.in is currently migrated to login-only rccms.up.gov.in)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.vaadMode == UpVaadApi.MODE_CASE,
                onClick = { viewModel.selectVaadMode(UpVaadApi.MODE_CASE) },
                label = { Text(res.getString(R.string.vaad_mode_case_title)) }
            )
            FilterChip(
                selected = state.vaadMode == UpVaadApi.MODE_GATA,
                onClick = { viewModel.selectVaadMode(UpVaadApi.MODE_GATA) },
                label = { Text(res.getString(R.string.vaad_mode_gata_title)) }
            )
            FilterChip(
                selected = state.vaadMode == UpVaadApi.MODE_PARTY,
                onClick = { viewModel.selectVaadMode(UpVaadApi.MODE_PARTY) },
                label = { Text(res.getString(R.string.vaad_mode_party_title)) }
            )
        }

        // MODE_CASE uses MasterSearchScreen's unified query field below (no duplicate TextField here).
        when (state.vaadMode) {
            UpVaadApi.MODE_GATA -> {
                if (state.vaadLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = p.accent)
                    Text(res.getString(R.string.vaad_loading_districts), fontSize = 11.sp, color = p.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_district),
                        enabled = state.vaadDistricts.isNotEmpty() && !state.vaadLoading,
                        value = when {
                            state.vaadLoading -> res.getString(R.string.vaad_loading_districts)
                            state.vaadDistrict != null -> state.vaadDistrict.label
                            else -> res.getString(R.string.label_select)
                        },
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_district), state.vaadDistricts.map { it.label }) {
                                viewModel.pickVaadGata(0, state.vaadDistricts[it])
                            })
                        }
                    )
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_tehsil),
                        enabled = state.vaadTehsils.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadTehsil?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_tehsil), state.vaadTehsils.map { it.label }) {
                                viewModel.pickVaadGata(1, state.vaadTehsils[it])
                            })
                        }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_pargana),
                        enabled = state.vaadParganas.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadPargana?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_pargana), state.vaadParganas.map { it.label }) {
                                viewModel.pickVaadGata(2, state.vaadParganas[it])
                            })
                        }
                    )
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_village),
                        enabled = state.vaadVillages.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadVillage?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_village), state.vaadVillages.map { it.label }) {
                                viewModel.pickVaadGata(3, state.vaadVillages[it])
                            })
                        }
                    )
                }
            }

            UpVaadApi.MODE_PARTY -> {
                if (state.vaadLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = p.accent)
                    Text(res.getString(R.string.vaad_loading_mandals), fontSize = 11.sp, color = p.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.vaadPetType == "P",
                        onClick = { viewModel.setVaadPetType("P") },
                        label = { Text(res.getString(R.string.vaad_plaintiff)) }
                    )
                    FilterChip(
                        selected = state.vaadPetType == "R",
                        onClick = { viewModel.setVaadPetType("R") },
                        label = { Text(res.getString(R.string.vaad_defendant)) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_vaad_division),
                        enabled = state.vaadMandals.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadMandal?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_division), state.vaadMandals.map { it.label }) {
                                viewModel.pickVaadParty(0, state.vaadMandals[it])
                            })
                        }
                    )
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_district),
                        enabled = state.vaadDistricts.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadDistrict?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_district), state.vaadDistricts.map { it.label }) {
                                viewModel.pickVaadParty(1, state.vaadDistricts[it])
                            })
                        }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_tehsil),
                        enabled = state.vaadTehsils.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadTehsil?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_tehsil), state.vaadTehsils.map { it.label }) {
                                viewModel.pickVaadParty(2, state.vaadTehsils[it])
                            })
                        }
                    )
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.label_court),
                        enabled = state.vaadCourts.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadCourt?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_court), state.vaadCourts.map { it.label }) {
                                viewModel.pickVaadParty(3, state.vaadCourts[it])
                            })
                        }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.vaad_year_label),
                        enabled = state.vaadYears.isNotEmpty() && !state.vaadLoading,
                        value = state.vaadYear.label,
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_year), state.vaadYears.map { it.label }) {
                                viewModel.setVaadYear(state.vaadYears[it])
                            })
                        }
                    )
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.vaad_party_level_label),
                        enabled = !state.vaadLoading,
                        value = UpVaadApi.PARTY_LEVELS.firstOrNull { it.value == state.vaadPartyLevel }?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(PickerRequest(res.getString(R.string.picker_party_level), UpVaadApi.PARTY_LEVELS.map { it.label }) {
                                viewModel.loadVaadPartyMandals(UpVaadApi.PARTY_LEVELS[it].value)
                            })
                        }
                    )
                }
            }
        }

        if (state.vaadError == null) {
            NoticeBanner(text = res.getString(R.string.vaad_server_offline))
        }

        state.vaadError?.let { err ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ErrorBanner(
                    message = if (UpVaadApi.isOfflineErrorMessage(err)) res.getString(R.string.vaad_server_offline) else err,
                    onRetry = {
                        when (state.vaadMode) {
                            UpVaadApi.MODE_GATA -> viewModel.loadVaadGataDistricts()
                            UpVaadApi.MODE_PARTY -> viewModel.loadVaadPartyMandals()
                            else -> viewModel.executeSearch()
                        }
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.openPortalInApp(
                                url = "https://rccms.up.gov.in/",
                                title = res.getString(R.string.btn_up_rccms),
                                copyLabel = null,
                                copyValue = null
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(res.getString(R.string.vaad_open_rccms), fontSize = 11.5.sp)
                    }
                    OutlinedButton(
                        onClick = { viewModel.selectCourtSubMode(CourtSubMode.ECOURTS_CNR) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(res.getString(R.string.vaad_switch_ecourts), fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}