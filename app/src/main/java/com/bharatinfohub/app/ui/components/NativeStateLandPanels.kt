package com.bharatinfohub.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.AndamanSearchMode
import com.bharatinfohub.app.data.AssamSearchMode
import com.bharatinfohub.app.data.OdishaSearchMode
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.theme.GlassBadge
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@Composable
private fun NativePanelHeader(title: String, badgeText: String, portalUrl: String, portalTitle: String, onOpenPortal: () -> Unit) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.accent,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(6.dp))
        GlassBadge(badgeText, p.success)
    }
    if (portalUrl.isNotBlank()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            OutlinedButton(
                onClick = onOpenPortal,
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(res.getString(R.string.native_land_open_portal), fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun NativeCaptchaInputBlock(
    bitmap: Bitmap?,
    busy: Boolean,
    captchaInput: String,
    onInputChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onSubmit: () -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    val focusManager = LocalFocusManager.current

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
            when {
                busy -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accent)
                    Text(res.getString(R.string.native_land_captcha_loading), fontSize = 11.sp, color = Color(0xFF334155))
                }
                bitmap != null -> Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = res.getString(R.string.native_land_captcha_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 6.dp)
                )
                else -> Text(res.getString(R.string.btn_refresh_captcha), fontSize = 11.5.sp, color = Color(0xFF475569))
            }
        }
        IconButton(onClick = onRefresh, enabled = !busy) {
            Icon(Icons.Rounded.Refresh, contentDescription = res.getString(R.string.btn_refresh_captcha), tint = p.accent)
        }
    }
    OutlinedTextField(
        value = captchaInput,
        onValueChange = onInputChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            focusManager.clearFocus()
            onSubmit()
        }),
        label = { Text(res.getString(R.string.native_land_captcha_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        shape = RoundedCornerShape(14.dp)
    )
}

@Composable
private fun NativeSubmitButton(
    label: String,
    loading: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val p = LocalGlass.current
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.accentText)
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = p.accentText, strokeWidth = 2.dp)
        } else {
            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun AndamanLandPanel(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val res = LocalResContext.current
    val portal = state.selectedState?.let { StatePortals.byState[it.nameEn] }

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NativePanelHeader(
                title = res.getString(R.string.native_andaman_title),
                badgeText = res.getString(R.string.badge_land_native),
                portalUrl = portal?.landUrl.orEmpty(),
                portalTitle = portal?.landPortalName.orEmpty(),
                onOpenPortal = { portal?.let { viewModel.openPortalInApp(it.landUrl, it.landPortalName) } }
            )
            if (state.andamanLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.andamanSearchMode == AndamanSearchMode.SURVEY,
                    onClick = { viewModel.selectAndamanSearchMode(AndamanSearchMode.SURVEY) },
                    label = { Text(res.getString(R.string.native_andaman_survey), fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.andamanSearchMode == AndamanSearchMode.HOLDING,
                    onClick = { viewModel.selectAndamanSearchMode(AndamanSearchMode.HOLDING) },
                    label = { Text(res.getString(R.string.native_andaman_holding), fontSize = 12.sp) }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_district),
                    value = state.andamanDistrict?.label ?: res.getString(R.string.label_select),
                    enabled = state.andamanDistricts.isNotEmpty(),
                    onClick = {
                        onOpenPicker(
                            PickerRequest(
                                title = res.getString(R.string.picker_district),
                                items = state.andamanDistricts.map { it.label },
                                onSelect = { idx -> viewModel.selectAndamanDistrict(state.andamanDistricts[idx]) }
                            )
                        )
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_tehsil),
                    value = state.andamanTehsil?.label ?: res.getString(R.string.label_select),
                    enabled = state.andamanTehsils.isNotEmpty(),
                    onClick = {
                        onOpenPicker(
                            PickerRequest(
                                title = res.getString(R.string.picker_tehsil),
                                items = state.andamanTehsils.map { it.label },
                                onSelect = { idx -> viewModel.selectAndamanTehsil(state.andamanTehsils[idx]) }
                            )
                        )
                    }
                )
            }

            PickerBox(
                modifier = Modifier.fillMaxWidth(),
                label = res.getString(R.string.label_village),
                value = state.andamanVillage?.label ?: res.getString(R.string.label_select),
                enabled = state.andamanVillages.isNotEmpty(),
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_village),
                            items = state.andamanVillages.map { it.label },
                            onSelect = { idx -> viewModel.selectAndamanVillage(state.andamanVillages[idx]) }
                        )
                    )
                }
            )

            if (state.andamanSearchMode == AndamanSearchMode.SURVEY) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.native_andaman_survey_label),
                        value = state.andamanSurvey?.label ?: res.getString(R.string.label_select),
                        enabled = state.andamanSurveys.isNotEmpty(),
                        onClick = {
                            onOpenPicker(
                                PickerRequest(
                                    title = res.getString(R.string.native_andaman_survey_label),
                                    items = state.andamanSurveys.map { it.label },
                                    onSelect = { idx -> viewModel.selectAndamanSurvey(state.andamanSurveys[idx]) }
                                )
                            )
                        }
                    )
                    PickerBox(
                        modifier = Modifier.weight(1f),
                        label = res.getString(R.string.native_andaman_subdiv_label),
                        value = state.andamanSubdiv?.label ?: res.getString(R.string.label_select),
                        enabled = state.andamanSubdivs.isNotEmpty(),
                        onClick = {
                            onOpenPicker(
                                PickerRequest(
                                    title = res.getString(R.string.native_andaman_subdiv_label),
                                    items = state.andamanSubdivs.map { it.label },
                                    onSelect = { idx -> viewModel.selectAndamanSubdiv(state.andamanSubdivs[idx]) }
                                )
                            )
                        }
                    )
                }
                if (state.andamanComputerNos.isNotEmpty()) {
                    PickerBox(
                        modifier = Modifier.fillMaxWidth(),
                        label = res.getString(R.string.native_andaman_comp_label),
                        value = state.andamanComputerNo?.label ?: res.getString(R.string.label_select),
                        onClick = {
                            onOpenPicker(
                                PickerRequest(
                                    title = res.getString(R.string.native_andaman_comp_label),
                                    items = state.andamanComputerNos.map { it.label },
                                    onSelect = { idx -> viewModel.selectAndamanComputerNo(state.andamanComputerNos[idx]) }
                                )
                            )
                        }
                    )
                }
            } else {
                PickerBox(
                    modifier = Modifier.fillMaxWidth(),
                    label = res.getString(R.string.native_andaman_holding_label),
                    value = state.andamanHolding?.label ?: res.getString(R.string.label_select),
                    enabled = state.andamanHoldings.isNotEmpty(),
                    onClick = {
                        onOpenPicker(
                            PickerRequest(
                                title = res.getString(R.string.native_andaman_holding_label),
                                items = state.andamanHoldings.map { it.label },
                                onSelect = { idx -> viewModel.selectAndamanHolding(state.andamanHoldings[idx]) }
                            )
                        )
                    }
                )
            }

            state.andamanError?.let { err ->
                ErrorBanner(message = err, onRetry = { viewModel.loadAndamanDistricts() })
            }

            NativeSubmitButton(
                label = res.getString(R.string.native_land_view_ror),
                loading = state.andamanLoading,
                onClick = { viewModel.viewAndamanRor() }
            )
        }
    }
}

@Composable
fun AssamLandPanel(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val res = LocalResContext.current
    val focusManager = LocalFocusManager.current
    val portal = state.selectedState?.let { StatePortals.byState[it.nameEn] }

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NativePanelHeader(
                title = res.getString(R.string.native_assam_title),
                badgeText = res.getString(R.string.badge_land_native_captcha),
                portalUrl = portal?.landUrl.orEmpty(),
                portalTitle = portal?.landPortalName.orEmpty(),
                onOpenPortal = { portal?.let { viewModel.openPortalInApp(it.landUrl, it.landPortalName) } }
            )
            if (state.assamLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_district),
                    value = state.assamDistrict?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamDistricts.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.picker_district), state.assamDistricts.map { it.label }) { idx ->
                            viewModel.selectAssamDistrict(state.assamDistricts[idx])
                        })
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.native_assam_subdiv),
                    value = state.assamSubdivision?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamSubdivisions.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_assam_subdiv), state.assamSubdivisions.map { it.label }) { idx ->
                            viewModel.selectAssamSubdivision(state.assamSubdivisions[idx])
                        })
                    }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.native_assam_circle),
                    value = state.assamCircle?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamCircles.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_assam_circle), state.assamCircles.map { it.label }) { idx ->
                            viewModel.selectAssamCircle(state.assamCircles[idx])
                        })
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.native_assam_mouza),
                    value = state.assamMouza?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamMouzas.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_assam_mouza), state.assamMouzas.map { it.label }) { idx ->
                            viewModel.selectAssamMouza(state.assamMouzas[idx])
                        })
                    }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.native_assam_lot),
                    value = state.assamLot?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamLots.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_assam_lot), state.assamLots.map { it.label }) { idx ->
                            viewModel.selectAssamLot(state.assamLots[idx])
                        })
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_village),
                    value = state.assamVillage?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamVillages.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.picker_village), state.assamVillages.map { it.label }) { idx ->
                            viewModel.selectAssamVillage(state.assamVillages[idx])
                        })
                    }
                )
            }

            PickerBox(
                modifier = Modifier.fillMaxWidth(),
                label = res.getString(R.string.native_assam_patta_type),
                value = state.assamPattaType?.label ?: res.getString(R.string.label_select),
                enabled = state.assamPattaTypes.isNotEmpty(),
                onClick = {
                    onOpenPicker(PickerRequest(res.getString(R.string.native_assam_patta_type), state.assamPattaTypes.map { it.label }) { idx ->
                        viewModel.selectAssamPattaType(state.assamPattaTypes[idx])
                    })
                }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.assamSearchMode == AssamSearchMode.PATTA,
                    onClick = { viewModel.selectAssamSearchMode(AssamSearchMode.PATTA) },
                    label = { Text(res.getString(R.string.native_assam_mode_patta), fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.assamSearchMode == AssamSearchMode.DAG,
                    onClick = { viewModel.selectAssamSearchMode(AssamSearchMode.DAG) },
                    label = { Text(res.getString(R.string.native_assam_mode_dag), fontSize = 12.sp) }
                )
            }

            if (state.assamSearchMode == AssamSearchMode.PATTA) {
                PickerBox(
                    modifier = Modifier.fillMaxWidth(),
                    label = res.getString(R.string.native_assam_patta_no),
                    value = state.assamPattaNumber?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamPattaNumbers.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_assam_patta_no), state.assamPattaNumbers.map { it.label }) { idx ->
                            viewModel.selectAssamPattaNumber(state.assamPattaNumbers[idx])
                        })
                    }
                )
            } else {
                PickerBox(
                    modifier = Modifier.fillMaxWidth(),
                    label = res.getString(R.string.native_assam_dag_no),
                    value = state.assamDagNumber?.label ?: res.getString(R.string.label_select),
                    enabled = state.assamDagNumbers.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_assam_dag_no), state.assamDagNumbers.map { it.label }) { idx ->
                            viewModel.selectAssamDagNumber(state.assamDagNumbers[idx])
                        })
                    }
                )
            }

            NativeCaptchaInputBlock(
                bitmap = state.assamCaptchaBitmap,
                busy = state.assamCaptchaBusy,
                captchaInput = state.assamCaptchaInput,
                onInputChange = { viewModel.updateAssamCaptchaInput(it) },
                onRefresh = { viewModel.refreshAssamCaptcha() },
                onSubmit = { viewModel.viewAssamJamabandi() }
            )

            state.assamError?.let { err ->
                ErrorBanner(message = err, onRetry = { viewModel.loadAssamDistricts() })
            }

            NativeSubmitButton(
                label = res.getString(R.string.native_land_view_ror),
                loading = state.assamLoading,
                enabled = !state.assamCaptchaBusy,
                onClick = {
                    focusManager.clearFocus()
                    viewModel.viewAssamJamabandi()
                }
            )
        }
    }
}

@Composable
fun OdishaLandPanel(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val res = LocalResContext.current
    val portal = state.selectedState?.let { StatePortals.byState[it.nameEn] }

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NativePanelHeader(
                title = res.getString(R.string.native_odisha_title),
                badgeText = res.getString(R.string.badge_land_native),
                portalUrl = portal?.landUrl.orEmpty(),
                portalTitle = portal?.landPortalName.orEmpty(),
                onOpenPortal = { portal?.let { viewModel.openPortalInApp(it.landUrl, it.landPortalName) } }
            )
            if (state.odishaLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_district),
                    value = state.odishaDistrict?.label ?: res.getString(R.string.label_select),
                    enabled = state.odishaDistricts.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.picker_district), state.odishaDistricts.map { it.label }) { idx ->
                            viewModel.selectOdishaDistrict(state.odishaDistricts[idx])
                        })
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.native_odisha_tahasil),
                    value = state.odishaTahasil?.label ?: res.getString(R.string.label_select),
                    enabled = state.odishaTahasils.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_odisha_tahasil), state.odishaTahasils.map { it.label }) { idx ->
                            viewModel.selectOdishaTahasil(state.odishaTahasils[idx])
                        })
                    }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_village),
                    value = state.odishaVillage?.label ?: res.getString(R.string.label_select),
                    enabled = state.odishaVillages.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.picker_village), state.odishaVillages.map { it.label }) { idx ->
                            viewModel.selectOdishaVillage(state.odishaVillages[idx])
                        })
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.native_odisha_ri),
                    value = state.odishaRiCircle?.label ?: res.getString(R.string.label_select),
                    enabled = state.odishaRiCircles.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_odisha_ri), state.odishaRiCircles.map { it.label }) { idx ->
                            viewModel.selectOdishaRiCircle(state.odishaRiCircles[idx])
                        })
                    }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.odishaSearchMode == OdishaSearchMode.KHATIYAN,
                    onClick = { viewModel.selectOdishaSearchMode(OdishaSearchMode.KHATIYAN) },
                    label = { Text(res.getString(R.string.native_odisha_mode_khatiyan), fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.odishaSearchMode == OdishaSearchMode.PLOT,
                    onClick = { viewModel.selectOdishaSearchMode(OdishaSearchMode.PLOT) },
                    label = { Text(res.getString(R.string.native_odisha_mode_plot), fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.odishaSearchMode == OdishaSearchMode.TENANT,
                    onClick = { viewModel.selectOdishaSearchMode(OdishaSearchMode.TENANT) },
                    label = { Text(res.getString(R.string.native_odisha_mode_tenant), fontSize = 12.sp) }
                )
            }

            val modeLabel = when (state.odishaSearchMode) {
                OdishaSearchMode.KHATIYAN -> res.getString(R.string.native_odisha_mode_khatiyan)
                OdishaSearchMode.PLOT -> res.getString(R.string.native_odisha_mode_plot)
                OdishaSearchMode.TENANT -> res.getString(R.string.native_odisha_mode_tenant)
            }
            PickerBox(
                modifier = Modifier.fillMaxWidth(),
                label = res.getString(R.string.native_odisha_record_label, modeLabel),
                value = state.odishaRecord?.label ?: res.getString(R.string.label_select),
                enabled = state.odishaRecords.isNotEmpty(),
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.native_odisha_record_label, modeLabel),
                            items = state.odishaRecords.map { it.label },
                            onSelect = { idx -> viewModel.selectOdishaRecord(state.odishaRecords[idx]) }
                        )
                    )
                }
            )

            state.odishaError?.let { err ->
                ErrorBanner(message = err, onRetry = { viewModel.loadOdishaDistricts() })
            }

            NativeSubmitButton(
                label = res.getString(R.string.native_land_view_ror),
                loading = state.odishaLoading,
                onClick = { viewModel.viewOdishaRor() }
            )
        }
    }
}

@Composable
fun PunjabLandPanel(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val res = LocalResContext.current
    val focusManager = LocalFocusManager.current
    val portal = state.selectedState?.let { StatePortals.byState[it.nameEn] }

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NativePanelHeader(
                title = res.getString(R.string.native_punjab_title),
                badgeText = res.getString(R.string.badge_land_native_captcha),
                portalUrl = portal?.landUrl.orEmpty(),
                portalTitle = portal?.landPortalName.orEmpty(),
                onOpenPortal = { portal?.let { viewModel.openPortalInApp(it.landUrl, it.landPortalName) } }
            )
            if (state.punjabLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_district),
                    value = state.punjabDistrict?.label ?: res.getString(R.string.label_select),
                    enabled = state.punjabDistricts.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.picker_district), state.punjabDistricts.map { it.label }) { idx ->
                            viewModel.selectPunjabDistrict(state.punjabDistricts[idx])
                        })
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_tehsil),
                    value = state.punjabTehsil?.label ?: res.getString(R.string.label_select),
                    enabled = state.punjabTehsils.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.picker_tehsil), state.punjabTehsils.map { it.label }) { idx ->
                            viewModel.selectPunjabTehsil(state.punjabTehsils[idx])
                        })
                    }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_village),
                    value = state.punjabVillage?.label ?: res.getString(R.string.label_select),
                    enabled = state.punjabVillages.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.picker_village), state.punjabVillages.map { it.label }) { idx ->
                            viewModel.selectPunjabVillage(state.punjabVillages[idx])
                        })
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.native_punjab_year),
                    value = state.punjabYear?.label ?: res.getString(R.string.label_select),
                    enabled = state.punjabYears.isNotEmpty(),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_punjab_year), state.punjabYears.map { it.label }) { idx ->
                            viewModel.selectPunjabYear(state.punjabYears[idx])
                        })
                    }
                )
            }

            if (state.punjabYear != null && state.punjabKhasras.isEmpty()) {
                OutlinedButton(
                    onClick = { viewModel.loadPunjabKhasras() },
                    enabled = !state.punjabLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(res.getString(R.string.native_punjab_load_khasras), fontSize = 12.sp)
                }
            }

            if (state.punjabKhasras.isNotEmpty()) {
                PickerBox(
                    modifier = Modifier.fillMaxWidth(),
                    label = res.getString(R.string.native_punjab_khasra),
                    value = state.punjabKhasra?.label ?: res.getString(R.string.label_select),
                    onClick = {
                        onOpenPicker(PickerRequest(res.getString(R.string.native_punjab_khasra), state.punjabKhasras.map { it.label }) { idx ->
                            viewModel.selectPunjabKhasra(state.punjabKhasras[idx])
                        })
                    }
                )

                NativeCaptchaInputBlock(
                    bitmap = state.punjabCaptchaBitmap,
                    busy = state.punjabCaptchaBusy,
                    captchaInput = state.punjabCaptchaInput,
                    onInputChange = { viewModel.updatePunjabCaptchaInput(it) },
                    onRefresh = { viewModel.refreshPunjabCaptcha() },
                    onSubmit = { viewModel.viewPunjabJamabandi() }
                )

                NativeSubmitButton(
                    label = res.getString(R.string.native_land_view_ror),
                    loading = state.punjabLoading,
                    enabled = !state.punjabCaptchaBusy,
                    onClick = {
                        focusManager.clearFocus()
                        viewModel.viewPunjabJamabandi()
                    }
                )
            }

            state.punjabError?.let { err ->
                ErrorBanner(message = err, onRetry = { viewModel.loadPunjabDistricts() })
            }
        }
    }
}
