package com.bharatinfohub.app.ui.components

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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.EciVoterRecord
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.copyText
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.shareText
import com.bharatinfohub.app.ui.theme.GlassBadge
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

/**
 * Native ECI Voter / EPIC search controls rendered inside [GovtSchemesSection] when
 * the user selects `Voter Portal (ECI)`. Displays the official ECI JPEG captcha solely
 * for manual user entry (never auto-solved or bypassed).
 */
@Composable
fun NativeVoterSearchPanel(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    val focusManager = LocalFocusManager.current
    val allIndia = res.getString(R.string.voter_state_all_india)

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = res.getString(R.string.voter_panel_title),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.accent,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                GlassBadge(res.getString(R.string.voter_badge_native), p.success)
            }

            // Optional State filter (All India + cached /api/v1/common/states)
            PickerBox(
                modifier = Modifier.fillMaxWidth(),
                label = res.getString(R.string.voter_state_label),
                value = state.voterState?.displayName(state.isHindi) ?: allIndia,
                enabled = !state.loading,
                onClick = {
                    val items = buildList {
                        add(allIndia)
                        state.voterStates.forEach { st ->
                            add(st.displayName(state.isHindi))
                        }
                    }
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.voter_picker_state),
                            items = items,
                            matcher = { idx, label, filter ->
                                if (idx == 0) {
                                    label.contains(filter, ignoreCase = true)
                                } else {
                                    val st = state.voterStates[idx - 1]
                                    st.stateName.contains(filter, ignoreCase = true) ||
                                        st.stateNameHindi.contains(filter, ignoreCase = true) ||
                                        st.stateCd.equals(filter, ignoreCase = true)
                                }
                            },
                            onSelect = { idx ->
                                viewModel.selectVoterState(
                                    if (idx == 0) null else state.voterStates.getOrNull(idx - 1)
                                )
                            }
                        )
                    )
                }
            )

            // EPIC input synced directly with state.query (SavedStateHandle + recent searches)
            OutlinedTextField(
                value = state.query,
                onValueChange = { viewModel.updateQuery(it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Next
                ),
                label = {
                    Text(
                        res.getString(R.string.voter_epic_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateQuery("") }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = res.getString(R.string.cd_clear_input)
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp)
            )

            // Official ECI JPEG captcha (white backing for legibility in dark mode) + Refresh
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
                    val bmp = state.voterCaptchaBitmap
                    when {
                        state.voterCaptchaBusy -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = p.accent
                                )
                                Text(
                                    text = res.getString(R.string.voter_captcha_loading),
                                    fontSize = 11.5.sp,
                                    color = Color(0xFF334155)
                                )
                            }
                        }
                        bmp != null -> {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = res.getString(R.string.voter_captcha_desc),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .padding(horizontal = 6.dp)
                            )
                        }
                        else -> {
                            Text(
                                text = res.getString(R.string.btn_refresh_captcha),
                                fontSize = 11.5.sp,
                                color = Color(0xFF475569)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { viewModel.refreshVoterCaptcha() },
                    enabled = !state.voterCaptchaBusy
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = res.getString(R.string.btn_refresh_captcha),
                        tint = p.accent
                    )
                }
            }

            state.voterCaptchaError?.let { msg ->
                ErrorBanner(
                    message = msg,
                    onRetry = { viewModel.refreshVoterCaptcha() }
                )
            }

            OutlinedTextField(
                value = state.voterCaptchaInput,
                onValueChange = { viewModel.updateVoterCaptchaInput(it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Search
                ),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    viewModel.searchVoterByEpic()
                }),
                label = {
                    Text(
                        res.getString(R.string.voter_captcha_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                shape = RoundedCornerShape(14.dp)
            )

            Button(
                onClick = {
                    focusManager.clearFocus()
                    viewModel.searchVoterByEpic()
                },
                enabled = !state.loading && !state.voterCaptchaBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = p.accent,
                    contentColor = p.accentText
                )
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = p.accentText,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = res.getString(R.string.voter_search_btn),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = res.getString(R.string.voter_otp_note),
                    fontSize = 11.sp,
                    color = p.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        viewModel.openPortalInApp(
                            url = state.selectedScheme.url,
                            title = if (state.isHindi) state.selectedScheme.titleHi else state.selectedScheme.titleEn
                        )
                    }
                ) {
                    Icon(
                        Icons.Rounded.OpenInBrowser,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = res.getString(R.string.voter_open_portal_forms),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Displays a native ECI electoral roll record with Copy & Share actions. */
@Composable
fun VoterResultCard(record: EciVoterRecord) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current

    val nameLine = listOf(record.nameEn, record.nameHi)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" / ")
    val relativeLine = listOf(record.relativeEn, record.relativeHi)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" / ")
        .let { base ->
            if (base.isNotBlank() && record.relationType.isNotBlank()) {
                "$base (${record.relationType})"
            } else base
        }
    val ageGenderLine = listOf(record.age, record.gender)
        .filter { it.isNotBlank() }
        .joinToString(" • ")
    val locationLine = listOf(record.district, record.stateName)
        .filter { it.isNotBlank() }
        .joinToString(", ")
    val acLine = listOf(record.acNumber.takeIf { it.isNotBlank() }?.let { "#$it" }, record.assemblyName.takeIf { it.isNotBlank() })
        .filterNotNull()
        .joinToString(" ")
    val pcLine = listOf(record.pcNumber.takeIf { it.isNotBlank() }?.let { "#$it" }, record.parliamentName.takeIf { it.isNotBlank() })
        .filterNotNull()
        .joinToString(" ")
    val partLine = buildString {
        if (record.partNumber.isNotBlank()) append("#${record.partNumber}")
        if (record.partName.isNotBlank()) {
            if (isNotEmpty()) append(" ")
            append(record.partName)
        }
        if (record.partSerialNumber.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append("Sr. ${record.partSerialNumber}")
        }
    }

    val shareTextBody = buildString {
        if (record.epicNumber.isNotBlank()) appendLine("EPIC: ${record.epicNumber}")
        if (nameLine.isNotBlank()) appendLine(nameLine)
        if (relativeLine.isNotBlank()) appendLine(res.getString(R.string.voter_relative_label, relativeLine))
        if (ageGenderLine.isNotBlank()) appendLine(res.getString(R.string.voter_age_gender_label, ageGenderLine))
        if (locationLine.isNotBlank()) appendLine(res.getString(R.string.voter_location_label, locationLine))
        if (acLine.isNotBlank()) appendLine(res.getString(R.string.voter_ac_label, acLine))
        if (pcLine.isNotBlank()) appendLine(res.getString(R.string.voter_pc_label, pcLine))
        if (partLine.isNotBlank()) appendLine(res.getString(R.string.voter_part_label, partLine))
        if (record.pollingStation.isNotBlank()) appendLine(res.getString(R.string.voter_polling_station_label, record.pollingStation))
        if (record.pollingDate.isNotBlank()) appendLine(res.getString(R.string.voter_polling_date_label, record.pollingDate))
    }.trim()

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (record.epicNumber.isNotBlank()) {
                        GlassBadge(record.epicNumber, p.accent)
                    }
                    if (record.nameEn.isNotBlank()) {
                        Text(
                            text = record.nameEn,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.textPrimary
                        )
                    }
                    if (record.nameHi.isNotBlank() && record.nameHi != record.nameEn) {
                        Text(
                            text = record.nameHi,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.textPrimary
                        )
                    }
                }
                ResultActionRow(
                    onCopy = {
                        copyText(
                            context,
                            res,
                            res.getString(R.string.clip_label_voter),
                            shareTextBody,
                            isSensitive = true
                        )
                    },
                    onShare = {
                        shareText(
                            context,
                            res,
                            record.epicNumber.ifBlank { res.getString(R.string.clip_label_voter) },
                            shareTextBody
                        )
                    }
                )
            }

            if (relativeLine.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_relative_label, relativeLine),
                    fontSize = 12.5.sp,
                    color = p.textSecondary
                )
            }
            if (ageGenderLine.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_age_gender_label, ageGenderLine),
                    fontSize = 12.5.sp,
                    color = p.textPrimary
                )
            }
            if (locationLine.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_location_label, locationLine),
                    fontSize = 12.5.sp,
                    color = p.textPrimary
                )
            }

            if (acLine.isNotBlank() || pcLine.isNotBlank() || partLine.isNotBlank() ||
                record.pollingStation.isNotBlank() || record.pollingDate.isNotBlank()
            ) {
                HorizontalDivider(
                    color = p.border.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
            if (acLine.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_ac_label, acLine),
                    fontSize = 12.sp,
                    color = p.textPrimary
                )
            }
            if (pcLine.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_pc_label, pcLine),
                    fontSize = 12.sp,
                    color = p.textPrimary
                )
            }
            if (partLine.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_part_label, partLine),
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            }
            if (record.pollingStation.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_polling_station_label, record.pollingStation),
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            }
            if (record.pollingDate.isNotBlank()) {
                Text(
                    text = res.getString(R.string.voter_polling_date_label, record.pollingDate),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.accent
                )
            }
        }
    }
}
