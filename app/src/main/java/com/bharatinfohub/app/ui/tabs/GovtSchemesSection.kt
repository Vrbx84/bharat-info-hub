package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.SchemeSearch
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.components.NativeVoterSearchPanel
import com.bharatinfohub.app.ui.components.NoticeBanner
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GovtSchemesSection(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    val guides = state.offlineGuides?.schemesById.orEmpty()
    val q = state.query.trim()
    val matchedSchemes = SchemeSearch.filterSchemes(q, StatePortals.govtSchemes, guides)
    val chipsToShow = if (matchedSchemes.isNotEmpty()) matchedSchemes else StatePortals.govtSchemes

    PickerBox(
        modifier = Modifier.fillMaxWidth(),
        label = res.getString(R.string.label_select_scheme),
        value = if (state.isHindi) state.selectedScheme.titleHi else state.selectedScheme.titleEn,
        onClick = {
            onOpenPicker(
                PickerRequest(
                    title = res.getString(R.string.picker_scheme),
                    items = StatePortals.govtSchemes.map { if (state.isHindi) it.titleHi else it.titleEn },
                    matcher = { idx, label, filter ->
                        val sc = StatePortals.govtSchemes[idx]
                        label.contains(filter, ignoreCase = true) ||
                            SchemeSearch.filterSchemes(filter, listOf(sc), guides).isNotEmpty()
                    },
                    onSelect = { idx -> viewModel.selectScheme(StatePortals.govtSchemes[idx]) }
                )
            )
        }
    )
    Text(
        text = if (state.isHindi) state.selectedScheme.descHi else state.selectedScheme.descEn,
        fontSize = 12.sp,
        color = p.textSecondary
    )

    if (state.selectedScheme.id == "voter") {
        NativeVoterSearchPanel(
            state = state,
            viewModel = viewModel,
            onOpenPicker = onOpenPicker
        )
    }

    if (q.isNotEmpty() && matchedSchemes.isEmpty() && state.selectedScheme.id != "voter") {
        NoticeBanner(text = res.getString(R.string.govt_no_match_notice, q))
    }

    Text(
        text = if (q.isEmpty()) {
            res.getString(R.string.govt_all_schemes, StatePortals.govtSchemes.size)
        } else {
            res.getString(R.string.govt_matching_schemes, matchedSchemes.size)
        },
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = p.textSecondary
    )

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        chipsToShow.forEach { scheme ->
            val selected = scheme.id == state.selectedScheme.id
            FilterChip(
                selected = selected,
                onClick = { viewModel.selectScheme(scheme) },
                label = {
                    Text(
                        text = if (state.isHindi) scheme.titleHi else scheme.titleEn,
                        fontSize = 11.5.sp
                    )
                }
            )
        }
    }
}
