package com.bharatinfohub.app.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.LandUnit
import com.bharatinfohub.app.data.LandUnitConverter
import com.bharatinfohub.app.ui.components.NoticeBanner
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.components.ResultActionRow
import com.bharatinfohub.app.ui.copyText
import com.bharatinfohub.app.ui.shareText
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LandConverterDialog(
    isHindi: Boolean,
    initialValue: String = "1",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current

    var raw by remember(initialValue) { mutableStateOf(initialValue.ifBlank { "1" }) }
    var unit by remember { mutableStateOf(LandUnit.HECTARE) }
    var unitPickerOpen by remember { mutableStateOf(false) }

    val value = raw.toDoubleOrNull() ?: 0.0
    val conversions = remember(value, unit) { LandUnitConverter.convertAll(value, unit) }

    fun buildSummary(): String = buildString {
        appendLine("${raw.ifBlank { "0" }} ${unit.label(isHindi)}")
        appendLine("-------------------")
        conversions.forEach { (u, v) ->
            appendLine("${u.label(isHindi)}: ${LandUnitConverter.formatArea(v)}")
        }
    }.trim()

    Dialog(onDismissRequest = onDismiss) {
        GlassShell(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = res.getString(R.string.converter_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = p.accent,
                        modifier = Modifier.weight(1f)
                    )
                    ResultActionRow(
                        onCopy = {
                            copyText(
                                context,
                                res,
                                res.getString(R.string.clip_label_land_conversion),
                                buildSummary()
                            )
                        },
                        onShare = {
                            shareText(
                                context,
                                res,
                                res.getString(R.string.converter_title),
                                buildSummary()
                            )
                        }
                    )
                }

                // Any of the 16 units can be chosen as source unit
                PickerBox(
                    modifier = Modifier.fillMaxWidth(),
                    label = res.getString(R.string.converter_source_unit),
                    value = unit.label(isHindi),
                    onClick = { unitPickerOpen = true }
                )

                OutlinedTextField(
                    value = raw,
                    onValueChange = { next ->
                        if (next.isEmpty() || next.matches(Regex("""^\d*\.?\d*$"""))) {
                            raw = next
                        }
                    },
                    label = { Text(res.getString(R.string.converter_value_label, unit.label(isHindi))) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    trailingIcon = {
                        if (raw.isNotEmpty()) {
                            IconButton(onClick = { raw = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = res.getString(R.string.cd_clear_input)
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        LandUnit.HECTARE,
                        LandUnit.ACRE,
                        LandUnit.SQ_YARD,
                        LandUnit.UP_BIGHA,
                        LandUnit.DISMIL,
                        LandUnit.GUNTHA
                    ).forEach { u ->
                        FilterChip(
                            selected = unit == u,
                            onClick = { unit = u },
                            label = { Text(u.shortLabel(isHindi), fontSize = 11.sp) }
                        )
                    }
                }

                NoticeBanner(text = res.getString(R.string.converter_regional_note))
                HorizontalDivider(color = p.border)

                conversions.forEach { (u, v) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = u.label(isHindi),
                            fontSize = 12.5.sp,
                            color = if (u == unit) p.accent else p.textSecondary,
                            fontWeight = if (u == unit) FontWeight.Bold else FontWeight.Normal
                        )
                        Text(
                            text = LandUnitConverter.formatArea(v),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (u == unit) p.accent else p.textPrimary
                        )
                    }
                }

                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(res.getString(R.string.btn_close))
                }
            }
        }
    }

    if (unitPickerOpen) {
        SearchablePickerDialog(
            request = PickerRequest(
                title = res.getString(R.string.converter_pick_unit),
                items = LandUnit.entries.map { it.label(isHindi) },
                onSelect = { idx -> unit = LandUnit.entries[idx] }
            ),
            onDismiss = { unitPickerOpen = false }
        )
    }
}
