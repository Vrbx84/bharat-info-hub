package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@Composable
fun GovtSchemesSection(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current

    PickerBox(
        modifier = Modifier.fillMaxWidth(),
        label = res.getString(R.string.label_select_scheme),
        value = if (state.isHindi) state.selectedScheme.titleHi else state.selectedScheme.titleEn,
        onClick = {
            onOpenPicker(
                PickerRequest(
                    title = res.getString(R.string.picker_scheme),
                    items = StatePortals.govtSchemes.map { if (state.isHindi) it.titleHi else it.titleEn },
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
}
