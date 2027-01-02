package com.bharatinfohub.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.ThemeMode
import com.bharatinfohub.app.data.UpVaadApi
import com.bharatinfohub.app.ui.ActiveOverlay
import com.bharatinfohub.app.ui.CourtSubMode
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.PinSubMode
import com.bharatinfohub.app.ui.SearchCat
import com.bharatinfohub.app.ui.UpSearchMode
import com.bharatinfohub.app.ui.WeatherSubMode
import com.bharatinfohub.app.ui.components.ErrorBanner
import com.bharatinfohub.app.ui.components.OfflineBanner
import com.bharatinfohub.app.ui.components.resolve
import com.bharatinfohub.app.ui.components.scopedResults
import com.bharatinfohub.app.ui.dialogs.LandConverterDialog
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.dialogs.SearchablePickerDialog
import com.bharatinfohub.app.ui.dialogs.SourcesDisclaimerDialog
import com.bharatinfohub.app.ui.dialogs.UpBhunakshaDialog
import com.bharatinfohub.app.ui.tabs.CourtSection
import com.bharatinfohub.app.ui.tabs.EducationSection
import com.bharatinfohub.app.ui.tabs.GovtSchemesSection
import com.bharatinfohub.app.ui.tabs.LandRecordsSection
import com.bharatinfohub.app.ui.tabs.PinIfscSection
import com.bharatinfohub.app.ui.tabs.WeatherMandiSection
import com.bharatinfohub.app.ui.theme.AmbientGlassBackground
import com.bharatinfohub.app.ui.theme.GlassBadge
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.GlassTile
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MasterSearchScreen(
    state: MainUiState,
    viewModel: MainViewModel
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    val focusManager = LocalFocusManager.current
    var pickerRequest by remember { mutableStateOf<PickerRequest?>(null) }

    // Full-screen in-app overlays (zero external browser redirects!)
    when (val overlay = state.activeOverlay) {
        is ActiveOverlay.PdfViewer -> {
            PdfViewerScreen(source = overlay.source, title = overlay.title, onClose = { viewModel.closeOverlay() })
            return
        }
        is ActiveOverlay.Portal -> {
            InAppPortalScreen(
                url = overlay.url,
                title = overlay.title,
                copyLabel = overlay.copyLabel,
                copyValue = overlay.copyValue,
                onOpenPdfInApp = { pdfUrl, pdfTitle -> viewModel.openPdfInApp(pdfUrl, pdfTitle) },
                onClose = { viewModel.closeOverlay() }
            )
            return
        }
        is ActiveOverlay.Bhunaksha -> {
            // Rendered as modal dialog below so the main screen stays visible underneath
        }
        null -> Unit
    }

    val isPullRefreshing = state.isRefreshing || state.loading || state.vaadLoading

    AmbientGlassBackground {
        PullToRefreshBox(
            isRefreshing = isPullRefreshing,
            onRefresh = {
                focusManager.clearFocus()
                viewModel.refreshActive()
            },
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(res.getString(R.string.app_name), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                            Text(res.getString(R.string.app_tagline), fontSize = 12.sp, color = p.textSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            GlassTile(radius = 50.dp, onClick = { viewModel.refreshActive() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = res.getString(R.string.cd_refresh), tint = p.accent, modifier = Modifier.padding(8.dp).size(18.dp))
                            }
                            GlassTile(radius = 50.dp, onClick = { viewModel.cycleThemeMode() }) {
                                val icon = when (state.themeMode) {
                                    ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                    ThemeMode.LIGHT -> Icons.Rounded.LightMode
                                    ThemeMode.DARK -> Icons.Rounded.DarkMode
                                }
                                Icon(icon, contentDescription = res.getString(R.string.cd_toggle_theme), tint = p.accent, modifier = Modifier.padding(8.dp).size(18.dp))
                            }
                            GlassTile(radius = 50.dp, onClick = { viewModel.toggleLanguage() }) {
                                Text(res.getString(R.string.toggle_lang_label), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                            }
                        }
                    }
                }

                // One-time offline India Post DB extraction progress indicator
                if (state.pincodeDbExtracting) {
                    item(key = "pincode_db_extract") {
                        GlassShell(radius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = res.getString(R.string.label_extracting_pincode_db, (state.pincodeDbProgress * 100).roundToInt()),
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.accent
                                )
                                LinearProgressIndicator(progress = { state.pincodeDbProgress }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                if (!state.isOnline) {
                    item(key = "offline_banner") { OfflineBanner() }
                }

                if (!state.statesLoaded) {
                    item(key = "loading_geo") {
                        GlassShell(modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator(Modifier.size(22.dp), color = p.accent, strokeWidth = 2.dp)
                                Text(res.getString(R.string.label_loading), color = p.textPrimary, fontSize = 13.5.sp)
                            }
                        }
                    }
                } else {
                    item(key = "search_shell") {
                        GlassShell(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(res.getString(R.string.step_1_category), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.textSecondary)
                                    // Land Records badge must reflect the ACTUAL selected state:
                                    // "UP Native + Map" (green) only for Uttar Pradesh;
                                    // "In-App Portal" (neutral) for all other 35 States/UTs so users
                                    // are never misled into thinking a non-UP state is UP-native.
                                    if (state.activeCat == SearchCat.LAND) {
                                        val stName = state.selectedState?.nameEn.orEmpty()
                                        val isUpLandBadge = GeoRepository.isUttarPradesh(stName)
                                        val isAnyNativeLand = GeoRepository.hasNativeLandRecords(stName)
                                        GlassBadge(
                                            res.getString(
                                                when {
                                                    isUpLandBadge -> R.string.badge_land
                                                    isAnyNativeLand -> R.string.badge_land_native
                                                    else -> R.string.badge_portals
                                                }
                                            ),
                                            if (isAnyNativeLand) p.success else p.warning
                                        )
                                    } else {
                                        GlassBadge(res.getString(state.activeCat.badgeRes), if (state.activeCat.isNative) p.success else p.warning)
                                    }
                                }

                                val rows = SearchCat.entries.chunked(2)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rows.forEach { pair ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            pair.forEach { cat ->
                                                GlassTile(
                                                    modifier = Modifier.weight(1f),
                                                    active = state.activeCat == cat,
                                                    onClick = { viewModel.selectCategory(cat) }
                                                ) {
                                                    Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(cat.icon, contentDescription = null, tint = if (state.activeCat == cat) p.accent else p.textSecondary, modifier = Modifier.size(18.dp))
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(res.getString(cat.labelRes), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = p.border)
                                Text(res.getString(R.string.step_2_details), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.textSecondary)

                                when (state.activeCat) {
                                    SearchCat.LAND -> LandRecordsSection(state, viewModel) { pickerRequest = it }
                                    SearchCat.EDU -> EducationSection(state, viewModel) { pickerRequest = it }
                                    SearchCat.PIN_IFSC -> PinIfscSection(state, viewModel)
                                    SearchCat.WEATHER -> WeatherMandiSection(state, viewModel) { pickerRequest = it }
                                    SearchCat.COURT -> CourtSection(state, viewModel) { pickerRequest = it }
                                    SearchCat.GOVT -> GovtSchemesSection(state, viewModel) { pickerRequest = it }
                                }

                                val isUpLand = state.selectedState?.let { GeoRepository.isUttarPradesh(it.nameEn) } == true
                                val hint = when (state.activeCat) {
                                    SearchCat.LAND -> if (isUpLand) when (state.upSearchMode) {
                                        UpSearchMode.GATA -> res.getString(R.string.hint_gata)
                                        UpSearchMode.KHATA -> res.getString(R.string.hint_khata)
                                        UpSearchMode.NAME -> res.getString(R.string.hint_owner_name)
                                    } else res.getString(R.string.hint_non_up_land)
                                    SearchCat.EDU -> res.getString(R.string.hint_edu)
                                    SearchCat.PIN_IFSC -> when (state.pinSubMode) {
                                        PinSubMode.PIN_CODE -> res.getString(R.string.hint_pin_code)
                                        PinSubMode.AREA_NAME -> res.getString(R.string.hint_pin_area)
                                        PinSubMode.IFSC -> res.getString(R.string.hint_ifsc)
                                    }
                                    SearchCat.WEATHER -> if (state.weatherSubMode == WeatherSubMode.MANDI) res.getString(R.string.hint_mandi) else res.getString(R.string.hint_weather)
                                    SearchCat.COURT -> if (state.courtSubMode == CourtSubMode.ECOURTS_CNR) {
                                        res.getString(R.string.hint_cnr)
                                    } else when (state.vaadMode) {
                                        UpVaadApi.MODE_CASE -> res.getString(R.string.vaad_hint_case)
                                        UpVaadApi.MODE_GATA -> res.getString(R.string.hint_gata)
                                        else -> res.getString(R.string.vaad_hint_party)
                                    }
                                    SearchCat.GOVT -> if (state.selectedScheme.id == "voter") {
                                        res.getString(R.string.voter_epic_hint)
                                    } else res.getString(R.string.hint_govt)
                                }

                                val keyboardOptions = when (state.activeCat) {
                                    SearchCat.LAND -> if (isUpLand && state.upSearchMode == UpSearchMode.KHATA) {
                                        KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search)
                                    } else KeyboardOptions(imeAction = ImeAction.Search)
                                    SearchCat.PIN_IFSC -> when (state.pinSubMode) {
                                        PinSubMode.PIN_CODE -> KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search)
                                        PinSubMode.IFSC -> KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Search)
                                        PinSubMode.AREA_NAME -> KeyboardOptions(imeAction = ImeAction.Search)
                                    }
                                    SearchCat.COURT -> if (state.courtSubMode == CourtSubMode.ECOURTS_CNR) {
                                        KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Search)
                                    } else if (state.vaadMode == UpVaadApi.MODE_GATA) {
                                        KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search)
                                    } else KeyboardOptions(imeAction = ImeAction.Search)
                                    SearchCat.GOVT -> if (state.selectedScheme.id == "voter") {
                                        KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Search)
                                    } else KeyboardOptions(imeAction = ImeAction.Search)
                                    else -> KeyboardOptions(imeAction = ImeAction.Search)
                                }

                                val isNonUpNativeLand = state.activeCat == SearchCat.LAND &&
                                    state.selectedState?.let { GeoRepository.isNonUpNativeLand(it.nameEn) } == true
                                val isNonUpLand = state.activeCat == SearchCat.LAND && !isUpLand && !isNonUpNativeLand
                                val isVoterNative = state.activeCat == SearchCat.GOVT && state.selectedScheme.id == "voter"
                                if (!isVoterNative && !isNonUpNativeLand) {
                                    OutlinedTextField(
                                        value = state.query,
                                        onValueChange = { viewModel.updateQuery(it) },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        keyboardOptions = keyboardOptions,
                                        keyboardActions = KeyboardActions(onSearch = {
                                            focusManager.clearFocus()
                                            viewModel.executeSearch()
                                        }),
                                        label = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        trailingIcon = {
                                            if (state.query.isNotEmpty()) {
                                                IconButton(onClick = { viewModel.updateQuery("") }) {
                                                    Icon(Icons.Rounded.Close, contentDescription = res.getString(R.string.cd_clear_input))
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp)
                                    )

                                    // For non-UP Land Records, make the Search button label explicit
                                    // so users know it opens the official in-app portal (not a duplicate CTA).
                                    Button(
                                        onClick = {
                                            focusManager.clearFocus()
                                            viewModel.executeSearch()
                                        },
                                        enabled = !state.loading,
                                        modifier = Modifier.fillMaxWidth().height(50.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.accentText)
                                    ) {
                                        if (state.loading) {
                                            CircularProgressIndicator(Modifier.size(20.dp), color = p.accentText, strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                res.getString(if (isNonUpLand) R.string.btn_open_portal_in_app else R.string.btn_search),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                state.error?.let { err ->
                                    ErrorBanner(
                                        message = err.resolve(res),
                                        onRetry = { viewModel.executeSearch(forceRefresh = true) }
                                    )
                                }

                                if (state.recentSearches.isNotEmpty()) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(res.getString(R.string.label_recent_searches), fontSize = 11.sp, color = p.textSecondary, fontWeight = FontWeight.SemiBold)
                                        TextButton(onClick = { viewModel.clearRecentSearches() }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                            Text(res.getString(R.string.btn_clear), fontSize = 11.sp)
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        state.recentSearches.take(5).forEach { recent ->
                                            AssistChip(onClick = { viewModel.applyRecentSearch(recent) }, label = { Text(recent, fontSize = 11.sp, maxLines = 1) })
                                        }
                                    }
                                }

                                if (state.favorites.isNotEmpty()) {
                                    Text(res.getString(R.string.label_favorites), fontSize = 11.sp, color = p.textSecondary, fontWeight = FontWeight.SemiBold)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        state.favorites.take(6).forEach { fav ->
                                            AssistChip(onClick = { viewModel.applyFavorite(fav) }, label = { Text(fav.title, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                        }
                                    }
                                }
                            }
                        }
                    }

                    scopedResults(state = state, viewModel = viewModel)
                }

                item(key = "tools_row") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassTile(modifier = Modifier.weight(1f), onClick = { viewModel.openConverter("1") }) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                Icon(Icons.Rounded.Calculate, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(res.getString(R.string.tool_land_converter), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        GlassTile(modifier = Modifier.weight(1f), onClick = { viewModel.openInfo() }) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(res.getString(R.string.tool_sources), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                item(key = "bottom_spacer") { Spacer(Modifier.height(10.dp)) }
            }
        }
    }

    (state.activeOverlay as? ActiveOverlay.Bhunaksha)?.let { naksha ->
        UpBhunakshaDialog(initialPlot = naksha.initialPlot, onDismiss = { viewModel.closeOverlay() })
    }

    state.vaadDetail?.let { detail ->
        Dialog(onDismissRequest = { viewModel.dismissVaadDetail() }) {
            GlassShell(radius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp).heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(res.getString(R.string.vaad_detail_title), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = p.accent)
                    if (detail.pairs.size >= 3) {
                        detail.pairs.forEach { (k, v) ->
                            Text("$k: $v", fontSize = 12.5.sp, color = p.textPrimary)
                        }
                    } else {
                        Text(detail.text.ifBlank { res.getString(R.string.error_no_record_found) }, fontSize = 12.5.sp, color = p.textPrimary)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { viewModel.dismissVaadDetail() }) { Text(res.getString(R.string.btn_close)) }
                    }
                }
            }
        }
    }

    pickerRequest?.let { req -> SearchablePickerDialog(request = req, onDismiss = { pickerRequest = null }) }
    if (state.showConverter) {
        LandConverterDialog(isHindi = state.isHindi, initialValue = state.converterInitialValue, onDismiss = { viewModel.dismissConverter() })
    }
    if (state.showInfo) {
        SourcesDisclaimerDialog(onDismiss = { viewModel.dismissInfo() })
    }
}
