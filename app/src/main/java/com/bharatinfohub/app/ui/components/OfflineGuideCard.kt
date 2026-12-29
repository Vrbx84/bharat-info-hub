package com.bharatinfohub.app.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.OfflineGuideItem
import com.bharatinfohub.app.ui.theme.GlassBadge
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

/** Rich native offline guide card for Govt Schemes & Education Boards. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineGuideCard(
    guide: OfflineGuideItem,
    isHindi: Boolean,
    queryNote: String,
    onOpenPortalInApp: (String, String, String?) -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current

    fun dial(number: String) {
        val clean = number.replace(Regex("[^0-9+]"), "")
        if (clean.isEmpty()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
        }.onFailure {
            Toast.makeText(context, number, Toast.LENGTH_SHORT).show()
        }
    }

    GlassShell(radius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isHindi) guide.titleHi else guide.titleEn,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.accent,
                    modifier = Modifier.weight(1f)
                )
                GlassBadge(res.getString(R.string.badge_offline_guide), p.success)
            }
            Text(
                text = if (isHindi) guide.summaryHi else guide.summaryEn,
                fontSize = 12.5.sp,
                color = p.textPrimary
            )

            HorizontalDivider(color = p.border)

            val elig = if (isHindi) guide.eligibilityHi else guide.eligibilityEn
            if (elig.isNotEmpty()) {
                Text(res.getString(R.string.guide_eligibility), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = p.textPrimary)
                elig.forEach { Text("• $it", fontSize = 12.sp, color = p.textSecondary) }
            }

            val docs = if (isHindi) guide.documentsHi else guide.documentsEn
            if (docs.isNotEmpty()) {
                Text(res.getString(R.string.guide_documents), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = p.textPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    docs.forEach { GlassBadge(it, p.accent) }
                }
            }

            val fees = if (isHindi) guide.feesTimelineHi else guide.feesTimelineEn
            if (fees.isNotBlank()) {
                Text(res.getString(R.string.guide_fees_timeline), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = p.textPrimary)
                Text(fees, fontSize = 12.sp, color = p.textSecondary)
            }

            val steps = if (isHindi) guide.stepsHi else guide.stepsEn
            if (steps.isNotEmpty()) {
                Text(res.getString(R.string.guide_steps), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = p.textPrimary)
                steps.forEachIndexed { idx, step ->
                    Text("${idx + 1}. $step", fontSize = 12.sp, color = p.textPrimary)
                }
            }

            val tip = if (isHindi) guide.statusTipHi else guide.statusTipEn
            if (tip.isNotBlank()) {
                NoticeBanner(text = "${res.getString(R.string.guide_status_tip)}: $tip")
            }

            if (guide.helpline.isNotBlank()) {
                Text(res.getString(R.string.guide_helpline), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = p.textPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { dial(guide.helpline) },
                        leadingIcon = { Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(guide.helpline, fontSize = 12.sp) }
                    )
                    if (guide.altHelpline.isNotBlank()) {
                        AssistChip(
                            onClick = { dial(guide.altHelpline) },
                            leadingIcon = { Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(guide.altHelpline, fontSize = 12.sp) }
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val title = if (isHindi) guide.titleHi else guide.titleEn
                    onOpenPortalInApp(guide.url, title, queryNote.takeIf { it.isNotBlank() })
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(res.getString(R.string.btn_open_portal_in_app), fontWeight = FontWeight.Bold)
            }
        }
    }
}
