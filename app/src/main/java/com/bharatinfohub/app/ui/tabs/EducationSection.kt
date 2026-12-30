package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.NcertNativeApi
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.components.ErrorBanner
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.components.resolve
import com.bharatinfohub.app.ui.dialogs.PickerRequest
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@Composable
fun EducationSection(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenPicker: (PickerRequest) -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current

    PickerBox(
        modifier = Modifier.fillMaxWidth(),
        label = res.getString(R.string.label_board_exam),
        value = if (state.isHindi) state.selectedBoard.nameHi else state.selectedBoard.nameEn,
        onClick = {
            onOpenPicker(
                PickerRequest(
                    title = res.getString(R.string.picker_board),
                    items = StatePortals.educationBoards.map { if (state.isHindi) it.nameHi else it.nameEn },
                    onSelect = { idx -> viewModel.selectBoard(StatePortals.educationBoards[idx]) }
                )
            )
        }
    )

    if (state.selectedBoard.isNcert) {
        if (state.ncertLoading) {
            Text(
                text = res.getString(R.string.ncert_loading),
                fontSize = 12.sp,
                color = p.textSecondary
            )
        }
        state.ncertError?.let { err ->
            ErrorBanner(
                message = err.resolve(res),
                onRetry = { viewModel.loadNcertCatalog(forceRefresh = true) }
            )
        }
        if (state.ncertCatalog.isNotEmpty()) {
            // Local search filter for NCERT catalog
            if (state.query.isNotEmpty()) {
                val filtered = state.ncertCatalog.filter { book ->
                    book.title.lowercase().contains(state.query.lowercase()) ||
                    book.subject.lowercase().contains(state.query.lowercase()) ||
                    book.bookCode.lowercase().contains(state.query.lowercase())
                }
                if (filtered.isNotEmpty()) {
                    Text(
                        text = res.getString(R.string.ncert_filtered_count, filtered.size, state.query),
                        fontSize = 12.sp,
                        color = p.accent
                    )
                } else {
                    Text(
                        text = res.getString(R.string.ncert_no_matches, state.query),
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                }
            }
            val classes = state.ncertCatalog.map { it.classValue }.distinct().sorted()
            val subjects = if (state.ncertClass == null) {
                emptyList()
            } else {
                state.ncertCatalog.filter { it.classValue == state.ncertClass }
                    .map { it.subject }.distinct().sorted()
            }
            val books = if (state.ncertClass == null || state.ncertSubject == null) {
                emptyList()
            } else {
                state.ncertCatalog.filter {
                    it.classValue == state.ncertClass && it.subject == state.ncertSubject
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_class),
                    value = state.ncertClass?.let { NcertNativeApi.classLabelFor(it) }
                        ?: res.getString(R.string.label_select),
                    onClick = {
                        onOpenPicker(
                            PickerRequest(
                                title = res.getString(R.string.picker_class),
                                items = classes.map { NcertNativeApi.classLabelFor(it) },
                                onSelect = { idx -> viewModel.selectNcertClass(classes[idx]) }
                            )
                        )
                    }
                )
                PickerBox(
                    modifier = Modifier.weight(1f),
                    label = res.getString(R.string.label_subject),
                    enabled = state.ncertClass != null && subjects.isNotEmpty(),
                    value = state.ncertSubject ?: if (state.ncertClass == null) {
                        res.getString(R.string.label_select_parent_first, res.getString(R.string.label_class))
                    } else {
                        res.getString(R.string.label_select)
                    },
                    onClick = {
                        onOpenPicker(
                            PickerRequest(
                                title = res.getString(R.string.picker_subject),
                                items = subjects,
                                onSelect = { idx -> viewModel.selectNcertSubject(subjects[idx]) }
                            )
                        )
                    }
                )
            }
            PickerBox(
                modifier = Modifier.fillMaxWidth(),
                label = res.getString(R.string.label_book),
                enabled = state.ncertSubject != null && books.isNotEmpty(),
                value = state.ncertBook?.title ?: if (state.ncertSubject == null) {
                    res.getString(R.string.label_select_parent_first, res.getString(R.string.label_subject))
                } else {
                    res.getString(R.string.label_select)
                },
                onClick = {
                    onOpenPicker(
                        PickerRequest(
                            title = res.getString(R.string.picker_book),
                            items = books.map { it.title },
                            onSelect = { idx -> viewModel.selectNcertBook(books[idx]) }
                        )
                    )
                }
            )
        }
    }
}
