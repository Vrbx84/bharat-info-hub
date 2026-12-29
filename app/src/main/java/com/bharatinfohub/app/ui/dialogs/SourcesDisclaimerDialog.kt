package com.bharatinfohub.app.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

@Composable
fun SourcesDisclaimerDialog(onDismiss: () -> Unit) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    Dialog(onDismissRequest = onDismiss) {
        GlassShell(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = res.getString(R.string.sources_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = p.accent
                )
                Text(
                    text = res.getString(R.string.sources_disclaimer),
                    fontSize = 12.5.sp,
                    color = p.textPrimary
                )
                HorizontalDivider(color = p.border)
                Text(
                    text = res.getString(R.string.sources_heading),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = p.textPrimary
                )
                StatePortals.officialDataSources.forEach { src ->
                    Text(
                        text = "• $src",
                        fontSize = 11.5.sp,
                        color = p.textSecondary
                    )
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(res.getString(R.string.btn_close))
                }
            }
        }
    }
}
