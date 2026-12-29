package com.bharatinfohub.app.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bharatinfohub.app.R
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

data class PickerRequest(
    val title: String,
    val items: List<String>,
    val matcher: ((index: Int, label: String, filter: String) -> Boolean)? = null,
    val onSelect: (Int) -> Unit
)

@Composable
fun SearchablePickerDialog(
    request: PickerRequest,
    onDismiss: () -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    var filter by remember(request) { mutableStateOf("") }
    val indexed = remember(request.items, filter) {
        val f = filter.trim()
        request.items.mapIndexedNotNull { i, s ->
            val matches = if (f.isEmpty()) true
            else request.matcher?.invoke(i, s, f) ?: s.contains(f, ignoreCase = true)
            if (matches) i to s else null
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        GlassShell(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = request.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = p.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = res.getString(R.string.cd_close_dialog),
                            tint = p.textSecondary
                        )
                    }
                }
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(res.getString(R.string.label_filter_hint)) },
                    trailingIcon = {
                        if (filter.isNotEmpty()) {
                            IconButton(onClick = { filter = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = res.getString(R.string.cd_clear_input)
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                )
                if (indexed.isEmpty()) {
                    Text(
                        text = res.getString(R.string.label_no_matches),
                        color = p.textSecondary,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                        items(indexed, key = { it.first }) { (origIdx, label) ->
                            Text(
                                text = label,
                                color = p.textPrimary,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        request.onSelect(origIdx)
                                        onDismiss()
                                    }
                                    .padding(vertical = 11.dp, horizontal = 4.dp)
                            )
                            HorizontalDivider(color = p.border.copy(alpha = 0.4f))
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(res.getString(R.string.btn_close))
                }
            }
        }
    }
}
