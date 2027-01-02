package com.bharatinfohub.app.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.AndamanRorResult
import com.bharatinfohub.app.data.AssamJamabandiResult
import com.bharatinfohub.app.data.FavoriteEntry
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.IfscDetails
import com.bharatinfohub.app.data.MandiRow
import com.bharatinfohub.app.data.OdishaRorResult
import com.bharatinfohub.app.data.OfflineBankInfo
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.PunjabJamabandiResult
import com.bharatinfohub.app.data.SchemeSearch
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.UpOwner
import com.bharatinfohub.app.data.UpRecordRow
import com.bharatinfohub.app.data.UpRorSummary
import com.bharatinfohub.app.data.WeatherApi
import com.bharatinfohub.app.data.WeatherReport
import com.bharatinfohub.app.ui.CourtSubMode
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.PinSubMode
import com.bharatinfohub.app.ui.SearchCat
import com.bharatinfohub.app.ui.WeatherSubMode
import com.bharatinfohub.app.ui.copyText
import com.bharatinfohub.app.ui.dialPhone
import com.bharatinfohub.app.ui.extractDecimalNumber
import com.bharatinfohub.app.ui.shareText
import com.bharatinfohub.app.ui.theme.GlassBadge
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.GlassTile
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

/**
 * Strictly scopes every result item to its active category & sub-mode inside LazyColumn.
 * Zero external browser redirects: NCERT PDFs open in PdfViewerScreen, portals open in InAppPortalScreen.
 */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.scopedResults(
    state: MainUiState,
    viewModel: MainViewModel
) {
    when (state.activeCat) {
        SearchCat.PIN_IFSC -> {
            if (state.pinSubMode == PinSubMode.PIN_CODE || state.pinSubMode == PinSubMode.AREA_NAME) {
                if (state.pinResults.isNotEmpty()) {
                    item(key = "pin_header") {
                        ResultsHeader(
                            count = state.pinResults.size,
                            sourceLabel = state.resultSourceLabel.ifBlank { "Offline DB" },
                            fromCache = state.resultFromCache
                        )
                    }
                    itemsIndexed(
                        items = state.pinResults,
                        key = { idx, po -> "pin_${po.pincode}_${po.name}_${po.branchType}_$idx" }
                    ) { _, po ->
                        val isFav = state.favorites.any { it.type == "PIN" && it.key == "${po.pincode}_${po.name}" }
                        PinResultCard(
                            po = po,
                            isFavorite = isFav,
                            onToggleFavorite = {
                                viewModel.toggleFavorite(
                                    FavoriteEntry("PIN", "${po.pincode}_${po.name}", "${po.name} (${po.pincode})", po.district)
                                )
                            }
                        )
                    }
                }
            } else if (state.pinSubMode == PinSubMode.IFSC) {
                state.ifscResult?.let { details ->
                    item(key = "ifsc_${details.ifsc}") {
                        val isFav = state.favorites.any { it.type == "IFSC" && it.key == details.ifsc }
                        IfscResultCard(
                            b = details,
                            fromCache = state.resultFromCache,
                            isFavorite = isFav,
                            onToggleFavorite = {
                                viewModel.toggleFavorite(
                                    FavoriteEntry("IFSC", details.ifsc, details.bank, "${details.branch} (${details.ifsc})")
                                )
                            }
                        )
                    }
                }
                if (state.offlineBanks.isNotEmpty()) {
                    val q = state.query.trim().lowercase()
                    val filteredBanks = if (q.isEmpty() || state.ifscResult != null) {
                        state.offlineBanks
                    } else {
                        state.offlineBanks.filter { b ->
                            b.name.lowercase().contains(q) ||
                                b.prefixes.any { pfx -> pfx.lowercase().startsWith(q.take(4)) }
                        }.ifEmpty { state.offlineBanks }
                    }
                    item(key = "banks_header") {
                        val p = LocalGlass.current
                        val res = LocalResContext.current
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = res.getString(R.string.banks_dir_title, filteredBanks.size),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.accent
                            )
                            GlassBadge(res.getString(R.string.badge_offline_guide), p.success)
                        }
                    }
                    itemsIndexed(
                        items = filteredBanks,
                        key = { idx, b -> "bank_${b.name}_$idx" }
                    ) { _, bank ->
                        OfflineBankCard(bank, viewModel)
                    }
                }
            }
        }

        SearchCat.WEATHER -> {
            if (state.weatherSubMode == WeatherSubMode.MANDI) {
                if (state.mandiAliasUsed != null && state.mandiResults.isNotEmpty()) {
                    item(key = "mandi_alias_notice") {
                        val res = LocalResContext.current
                        NoticeBanner(text = res.getString(R.string.mandi_alias_notice, state.mandiAliasUsed))
                    }
                }
                if (state.mandiDistrictFallback && state.mandiResults.isNotEmpty()) {
                    item(key = "mandi_fallback_notice") {
                        val res = LocalResContext.current
                        val st = state.selectedState?.let { GeoRepository.displayName(it, state.isHindi) }.orEmpty()
                        NoticeBanner(
                            text = res.getString(R.string.mandi_district_fallback_notice, state.selectedDistrict, st)
                        )
                    }
                }
                if (state.mandiResults.isNotEmpty()) {
                    item(key = "mandi_header") {
                        val p = LocalGlass.current
                        val res = LocalResContext.current
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = res.getString(R.string.results_mandi_count, state.mandiResults.size),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.success
                            )
                            if (state.resultFromCache) {
                                GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                            }
                        }
                    }
                    itemsIndexed(
                        items = state.mandiResults,
                        key = { idx, m -> "mandi_${m.market}_${m.commodity}_${m.variety}_${m.arrivalDate}_$idx" }
                    ) { _, m -> MandiResultCard(m) }
                }
            } else {
                state.weatherReport?.let { report ->
                    item(key = "weather_${report.locationLabel}_${report.provider}") {
                        val isFav = state.favorites.any { it.type == "WEATHER" && it.key == report.locationLabel }
                        WeatherResultCard(
                            w = report,
                            isHindi = state.isHindi,
                            fromCache = state.resultFromCache,
                            isFavorite = isFav,
                            onToggleFavorite = {
                                viewModel.toggleFavorite(
                                    FavoriteEntry("WEATHER", report.locationLabel, report.locationLabel, "${report.currentTemp}°C")
                                )
                            }
                        )
                    }
                }
            }
        }

        SearchCat.EDU -> {
            val book = state.ncertBook
            if (state.selectedBoard.isNcert && book != null) {
                item(key = "ncert_${book.bookCode}") {
                    val p = LocalGlass.current
                    val res = LocalResContext.current
                    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(book.title, fontWeight = FontWeight.ExtraBold, color = p.accent, fontSize = 15.sp)
                            Text("${book.classLabel} • ${book.subject} • ${book.bookCode}", fontSize = 12.sp, color = p.textSecondary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (book.hasPrelims) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { viewModel.openPdfInApp(book.prelimsPdfUrl, "${book.title} - Prelims") },
                                        label = { Text(res.getString(R.string.ncert_prelims_pdf), fontSize = 11.5.sp) }
                                    )
                                }
                                for (ch in book.chapterRange) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { viewModel.openPdfInApp(book.chapterPdfUrl(ch), "${book.title} - Ch $ch") },
                                        label = { Text(res.getString(R.string.ncert_chapter_chip, ch), fontSize = 11.5.sp) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val guide = state.offlineGuides?.boardsById?.get(state.selectedBoard.id)
                if (guide != null) {
                    item(key = "board_guide_${guide.id}") {
                        val res = LocalResContext.current
                        OfflineGuideCard(
                            guide = guide,
                            isHindi = state.isHindi,
                            queryNote = state.query.trim(),
                            onOpenPortalInApp = { url, title, note ->
                                viewModel.openPortalInApp(url, title, res.getString(R.string.clip_label_query), note)
                            }
                        )
                    }
                }
            }
        }

        SearchCat.GOVT -> {
            if (state.selectedScheme.id == "voter") {
                if (state.voterResults.isNotEmpty()) {
                    item(key = "voter_header") {
                        val p = LocalGlass.current
                        val res = LocalResContext.current
                        Text(
                            text = res.getString(R.string.voter_results_count, state.voterResults.size),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.success
                        )
                    }
                    itemsIndexed(
                        items = state.voterResults,
                        key = { idx, r -> "voter_${r.epicNumber}_${r.partNumber}_${r.partSerialNumber}_$idx" }
                    ) { _, record ->
                        VoterResultCard(record)
                    }
                } else if (state.voterSearched && state.error == null) {
                    item(key = "voter_empty") {
                        val res = LocalResContext.current
                        NoticeBanner(text = res.getString(R.string.voter_no_record))
                    }
                }
            } else {
                val guides = state.offlineGuides?.schemesById.orEmpty()
                val q = state.query.trim()
                val schemesToDisplay = if (q.isEmpty()) {
                    listOf(state.selectedScheme)
                } else {
                    SchemeSearch.filterSchemes(q, StatePortals.govtSchemes, guides)
                        .ifEmpty { listOf(state.selectedScheme) }
                }
                val clipVal = q.takeIf { it.isNotEmpty() && SchemeSearch.looksLikeReferenceId(it) }.orEmpty()
                itemsIndexed(
                    items = schemesToDisplay,
                    key = { _, sc -> "scheme_guide_${sc.id}" }
                ) { _, scheme ->
                    val guide = guides[scheme.id]
                    if (guide != null) {
                        val res = LocalResContext.current
                        OfflineGuideCard(
                            guide = guide,
                            isHindi = state.isHindi,
                            queryNote = clipVal,
                            onOpenPortalInApp = { url, title, note ->
                                viewModel.openPortalInApp(url, title, res.getString(R.string.clip_label_app_no), note)
                            }
                        )
                    }
                }
            }
        }

        SearchCat.COURT -> {
            if (state.courtSubMode == CourtSubMode.ECOURTS_CNR) {
                state.ecourtsResult?.let { result ->
                    item(key = "ecourts_result") {
                        val context = LocalContext.current
                        val p = LocalGlass.current
                        val res = LocalResContext.current
                        val shareBody = if (result.pairs.isNotEmpty()) {
                            result.pairs.joinToString("\n") { (k, v) -> "$k: $v" }
                        } else result.fullText
                        GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(res.getString(R.string.ecourts_title), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = p.accent, modifier = Modifier.weight(1f))
                                    ResultActionRow(
                                        onCopy = { copyText(context, res, res.getString(R.string.clip_label_ecourts), shareBody, isSensitive = true) },
                                        onShare = { shareText(context, res, res.getString(R.string.ecourts_title), shareBody) }
                                    )
                                }
                                if (result.pairs.isNotEmpty()) {
                                    result.pairs.forEach { (k, v) -> Text("$k: $v", fontSize = 12.5.sp, color = p.textPrimary) }
                                } else {
                                    Text(result.fullText, fontSize = 12.5.sp, color = p.textPrimary)
                                }
                            }
                        }
                    }
                }
            } else {
                if (state.vaadLoading) {
                    item(key = "vaad_loading") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                }
                state.vaadResult?.let { vr ->
                    if (vr.rows.isNotEmpty()) {
                        item(key = "vaad_header") {
                            val p = LocalGlass.current
                            val res = LocalResContext.current
                            Text(
                                text = vr.totalText ?: res.getString(R.string.vaad_results_count, vr.rows.size),
                                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.success
                            )
                        }
                        itemsIndexed(vr.rows.take(80), key = { idx, _ -> "vaad_row_$idx" }) { _, row ->
                            val context = LocalContext.current
                            val p = LocalGlass.current
                            val res = LocalResContext.current
                            val rowSummary = row.cells.mapIndexedNotNull { idx, cell ->
                                if (cell.isBlank()) null
                                else {
                                    val lbl = vr.headers.getOrNull(idx)
                                    if (!lbl.isNullOrBlank()) "$lbl: $cell" else cell
                                }
                            }.joinToString("\n")
                            GlassShell(radius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    row.cells.forEachIndexed { idx, cell ->
                                        if (cell.isNotBlank()) {
                                            val lbl = vr.headers.getOrNull(idx)
                                            Text(
                                                text = if (!lbl.isNullOrBlank()) "$lbl: $cell" else cell,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                                                color = p.textPrimary
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (row.detailUrl != null) {
                                            OutlinedButton(onClick = { viewModel.openVaadCaseDetail(row.detailUrl) }) {
                                                Text(res.getString(R.string.vaad_view_detail), fontSize = 12.sp)
                                            }
                                        } else {
                                            Spacer(Modifier.width(1.dp))
                                        }
                                        ResultActionRow(
                                            onCopy = { copyText(context, res, res.getString(R.string.vaad_detail_title), rowSummary, isSensitive = true) },
                                            onShare = { shareText(context, res, res.getString(R.string.vaad_detail_title), rowSummary) }
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!vr.message.isNullOrBlank()) {
                        item(key = "vaad_empty") { NoticeBanner(vr.message) }
                    }
                }
            }
        }

        SearchCat.LAND -> {
            val isUp = state.selectedState?.let { GeoRepository.isUttarPradesh(it.nameEn) } == true
            if (isUp) {
                if (state.rorLoading) {
                    item(key = "up_ror_loading") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                }
                state.upRor?.let { ror ->
                    item(key = "up_ror_${ror.khata}_${ror.uniqueCode}") {
                        UpRorCard(
                            ror = ror,
                            isHindi = state.isHindi,
                            fromCache = state.resultFromCache,
                            onConvertArea = { area -> viewModel.openConverter(area) },
                            onSavePdf = { viewModel.exportKhatauniPdf(ror) }
                        )
                    }
                }
                if (state.upRows.isNotEmpty()) {
                    item(key = "up_rows_header") {
                        val p = LocalGlass.current
                        val res = LocalResContext.current
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            state.upSelectedOwner?.let { owner ->
                                Text(
                                    text = res.getString(R.string.results_up_owner_selected, owner.name),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.accent
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(res.getString(R.string.results_up_count, state.upRows.size), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.success)
                                if (state.resultFromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                            }
                        }
                    }
                    itemsIndexed(
                        items = state.upRows,
                        key = { idx, r -> "up_${r.khata}_${r.uniqueCode}_${r.khasra}_$idx" }
                    ) { _, r -> UpRecordRowCard(r = r, onClick = { viewModel.openUpKhatauni(r) }) }
                }
                if (state.upOwnerMatches.isNotEmpty()) {
                    item(key = "up_owners_header") {
                        val p = LocalGlass.current
                        val res = LocalResContext.current
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = res.getString(R.string.results_up_owners_count, state.upOwnerMatches.size),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.accent
                            )
                            if (state.resultFromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                        }
                    }
                    itemsIndexed(
                        items = state.upOwnerMatches,
                        key = { idx, o -> "up_owner_${o.name}_${o.father}_$idx" }
                    ) { _, owner ->
                        UpOwnerCard(
                            owner = owner,
                            selected = state.upSelectedOwner == owner,
                            onClick = { viewModel.openUpOwnerRecords(owner) }
                        )
                    }
                }
            } else if (state.selectedState?.let { GeoRepository.isAndaman(it.nameEn) } == true) {
                state.andamanRor?.let { ror ->
                    item(key = "andaman_ror_${ror.surveyOrHolding}_${ror.village}") {
                        AndamanRorCard(
                            ror = ror,
                            onConvertArea = { area -> viewModel.openConverter(area) },
                            onOpenPortal = { viewModel.openPortalInApp(ror.sourceUrl, "Dweep Bhoomi Form-F") }
                        )
                    }
                }
            } else if (state.selectedState?.let { GeoRepository.isAssam(it.nameEn) } == true) {
                state.assamJamabandi?.let { res ->
                    item(key = "assam_jamabandi_${res.pattaOrDag}_${res.village}") {
                        GenericNativeLandCard(
                            title = res.pattaOrDag,
                            headerTitleRes = R.string.native_assam_ror_title,
                            locationLine = listOf(res.village, res.mouza, res.circle, res.subdivision, res.district)
                                .filter { it.isNotBlank() }.joinToString(" • "),
                            rawText = res.rawText,
                            portalUrl = res.sourceUrl,
                            portalTitle = "Dharitree Assam",
                            onOpenPortal = { viewModel.openPortalInApp(res.sourceUrl, "Dharitree Assam") }
                        )
                    }
                }
            } else if (state.selectedState?.let { GeoRepository.isOdisha(it.nameEn) } == true) {
                state.odishaRor?.let { ror ->
                    item(key = "odisha_ror_${ror.selectedRecord}_${ror.village}") {
                        GenericNativeLandCard(
                            title = "${ror.searchMode.name}: ${ror.selectedRecord}",
                            headerTitleRes = R.string.native_odisha_ror_title,
                            locationLine = listOf(ror.village, ror.riCircle, ror.tehsil, ror.district)
                                .filter { it.isNotBlank() }.joinToString(" • "),
                            rawText = ror.rawText,
                            portalUrl = ror.sourceUrl,
                            portalTitle = "Bhulekh Odisha",
                            onOpenPortal = { viewModel.openPortalInApp(ror.sourceUrl, "Bhulekh Odisha") }
                        )
                    }
                }
            } else if (state.selectedState?.let { GeoRepository.isPunjab(it.nameEn) } == true) {
                state.punjabJamabandi?.let { res ->
                    item(key = "punjab_jamabandi_${res.khasra}_${res.village}") {
                        GenericNativeLandCard(
                            title = "${res.khasra} (${res.year})",
                            headerTitleRes = R.string.native_punjab_ror_title,
                            locationLine = listOf(res.village, res.tehsil, res.district)
                                .filter { it.isNotBlank() }.joinToString(" • "),
                            rawText = res.rawText,
                            portalUrl = res.sourceUrl,
                            portalTitle = "PLRS Jamabandi Punjab",
                            onOpenPortal = { viewModel.openPortalInApp(res.sourceUrl, "PLRS Jamabandi Punjab") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsHeader(count: Int, sourceLabel: String, fromCache: Boolean) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = res.getString(R.string.results_pin_count, count, sourceLabel),
            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.success,
            modifier = Modifier.weight(1f)
        )
        if (fromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
    }
}

@Composable
private fun OfflineBankCard(bank: OfflineBankInfo, viewModel: MainViewModel) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    GlassShell(radius = 16.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(bank.name, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                GlassBadge(res.getString(R.string.banks_prefix_label, bank.prefixes.joinToString("/")), p.accent)
            }
            if (bank.balanceCheck.isNotBlank()) {
                Text(res.getString(R.string.banks_balance_label, bank.balanceCheck), fontSize = 11.5.sp, color = p.textSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (bank.helpline.isNotBlank()) {
                    AssistChip(
                        onClick = { dialPhone(context, bank.helpline) },
                        leadingIcon = { Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text(bank.helpline, fontSize = 11.sp) }
                    )
                }
                if (bank.url.startsWith("https://")) {
                    AssistChip(
                        onClick = { viewModel.openPortalInApp(bank.url, bank.name) },
                        label = { Text(res.getString(R.string.btn_official_site), fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PinResultCard(po: PostOfficeItem, isFavorite: Boolean, onToggleFavorite: () -> Unit) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val summary = "${po.name} — ${po.pincode}\n${po.branchType} • ${po.deliveryStatus}\n" +
        "${po.block}, ${po.district}, ${po.state}\n" +
        "${res.getString(R.string.label_division, po.division)} • ${res.getString(R.string.label_region, po.region)}"

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(po.name, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
                GlassBadge(po.pincode, p.accent)
            }
            Text("${po.branchType} • ${po.deliveryStatus}", fontSize = 12.sp, color = p.textSecondary)
            Text("${po.block}, ${po.district}, ${po.state}", fontSize = 13.sp, color = p.textPrimary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${res.getString(R.string.label_division, po.division)}", fontSize = 11.5.sp, color = p.textSecondary, modifier = Modifier.weight(1f))
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_pin), summary) },
                    onShare = { shareText(context, res, "${po.name} (${po.pincode})", summary) },
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite
                )
            }
        }
    }
}

@Composable
private fun IfscResultCard(b: IfscDetails, fromCache: Boolean, isFavorite: Boolean, onToggleFavorite: () -> Unit) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val summary = buildString {
        appendLine("${b.bank} — ${b.branch}")
        appendLine("IFSC: ${b.ifsc}")
        appendLine(b.address)
        appendLine("${b.city}, ${b.district}, ${b.state}")
        if (b.micr.isNotBlank()) appendLine(res.getString(R.string.label_micr, b.micr))
    }.trim()

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(b.bank, fontWeight = FontWeight.ExtraBold, color = p.accent, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (fromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_ifsc), summary, isSensitive = true) },
                    onShare = { shareText(context, res, "${b.bank} (${b.ifsc})", summary) },
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite
                )
            }
            Text("${b.branch} (${b.ifsc})", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
            Text(b.address, fontSize = 12.5.sp, color = p.textSecondary)
            Text("${b.city}, ${b.district}, ${b.state}", fontSize = 12.5.sp, color = p.textPrimary)
            if (b.micr.isNotBlank()) Text(res.getString(R.string.label_micr, b.micr), fontSize = 12.sp, color = p.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (b.upi) GlassBadge("UPI", p.success)
                if (b.imps) GlassBadge("IMPS", p.success)
                if (b.neft) GlassBadge("NEFT", p.accent)
                if (b.rtgs) GlassBadge("RTGS", p.accent)
            }
        }
    }
}

@Composable
private fun MandiResultCard(m: MandiRow) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val priceLine = res.getString(R.string.mandi_price_line, m.minPrice, m.maxPrice, m.modalPrice)
    val summary = "${m.commodity} (${m.variety})\n${m.market}, ${m.district}, ${m.state} (${m.arrivalDate})\n$priceLine"

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${m.commodity} (${m.variety})", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                GlassBadge(res.getString(R.string.mandi_modal_badge, m.modalPrice), p.success)
            }
            Text("${m.market}, ${m.district} • ${m.arrivalDate}", fontSize = 11.5.sp, color = p.textSecondary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(priceLine, fontSize = 12.sp, color = p.accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_mandi), summary) },
                    onShare = { shareText(context, res, "${m.commodity} — ${m.market}", summary) }
                )
            }
        }
    }
}

@Composable
private fun WeatherResultCard(w: WeatherReport, isHindi: Boolean, fromCache: Boolean, isFavorite: Boolean, onToggleFavorite: () -> Unit) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val desc = WeatherApi.weatherDescription(w.currentCode, isHindi)
    val summary = buildString {
        appendLine("${w.locationLabel}: ${w.currentTemp}°C ($desc) [${w.provider}]")
        appendLine(res.getString(R.string.label_wind, w.windSpeed.toString()))
        w.daily.forEach { d -> appendLine("${d.date}: ${d.minTemp}° / ${d.maxTemp}° (Rain ${d.rainChance}%)") }
    }.trim()

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(w.locationLabel, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 16.sp)
                    Text(desc, fontSize = 12.5.sp, color = p.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        GlassBadge(res.getString(R.string.label_provider, w.provider), p.accent)
                        if (fromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                    }
                }
                Text("${w.currentTemp}°C", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(res.getString(R.string.label_wind, w.windSpeed.toString()), fontSize = 12.sp, color = p.textSecondary)
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_weather), summary) },
                    onShare = { shareText(context, res, w.locationLabel, summary) },
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite
                )
            }
            HorizontalDivider(color = p.border)
            w.daily.forEach { d ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(d.date, fontSize = 12.5.sp, color = p.textPrimary, modifier = Modifier.weight(1f))
                    Text("🌧 ${d.rainChance}%", fontSize = 12.sp, color = p.accent)
                    Spacer(Modifier.width(12.dp))
                    Text("${d.minTemp}° / ${d.maxTemp}°", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun UpOwnerCard(owner: UpOwner, selected: Boolean, onClick: () -> Unit) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    GlassTile(modifier = Modifier.fillMaxWidth(), active = selected, onClick = onClick) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(owner.name, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                GlassBadge(res.getString(R.string.label_tap_view_plots), if (selected) p.success else p.accent)
            }
            if (owner.father.isNotBlank()) {
                Text("${res.getString(R.string.label_father_spouse)}: ${owner.father}", fontSize = 12.sp, color = p.textSecondary)
            }
        }
    }
}

@Composable
private fun UpRecordRowCard(r: UpRecordRow, onClick: () -> Unit) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    GlassTile(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(r.name.ifBlank { res.getString(R.string.label_khata_num, r.khata) }, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                GlassBadge(res.getString(R.string.label_gata_badge, r.khasra), p.accent)
            }
            if (r.father.isNotBlank()) {
                Text("${res.getString(R.string.label_father_spouse)}: ${r.father}", fontSize = 12.sp, color = p.textSecondary)
            }
            Text("${res.getString(R.string.label_khata)}: ${r.khata} • ${res.getString(R.string.label_area)}: ${r.area} ${res.getString(R.string.unit_ha)}", fontSize = 12.sp, color = p.textPrimary)
        }
    }
}

@Composable
private fun UpRorCard(
    ror: UpRorSummary,
    isHindi: Boolean,
    fromCache: Boolean,
    onConvertArea: (String) -> Unit,
    onSavePdf: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current

    val title = res.getString(R.string.ror_title, ror.khata)
    val summary = buildString {
        appendLine(title)
        appendLine(res.getString(R.string.ror_uncertified_notice))
        if (ror.landTypes.isNotEmpty()) appendLine("${res.getString(R.string.ror_category)}: ${ror.landTypes.joinToString("; ")}")
        appendLine("${res.getString(R.string.ror_unique_code)}: ${ror.uniqueCode} | ${res.getString(R.string.ror_revenue)}: ${ror.revenue.ifBlank { "-" }}")
        if (ror.khasraEntries.isNotEmpty()) {
            appendLine(res.getString(R.string.ror_plots_area))
            ror.khasras(isHindi).forEach { appendLine("• $it") }
        }
        if (ror.ownerEntries.isNotEmpty()) {
            appendLine(res.getString(R.string.ror_owners))
            ror.owners(isHindi).forEach { appendLine(it) }
        }
        if (ror.orders.isNotEmpty()) {
            appendLine(res.getString(R.string.ror_orders))
            ror.orders.forEach { appendLine("• $it") }
        }
        if (ror.remarks.isNotEmpty()) {
            appendLine(res.getString(R.string.ror_remarks))
            ror.remarks.forEach { appendLine("• $it") }
        }
    }.trim()

    GlassShell(radius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = p.accent, modifier = Modifier.weight(1f))
                if (fromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_khatauni), summary, isSensitive = true) },
                    onShare = { shareText(context, res, title, summary) }
                )
            }
            NoticeBanner(text = res.getString(R.string.ror_uncertified_notice))
            if (ror.landTypes.isNotEmpty()) {
                Text("${res.getString(R.string.ror_category)}: ${ror.landTypes.joinToString("; ")}", fontSize = 12.sp, color = p.textSecondary)
            }
            Text("${res.getString(R.string.ror_unique_code)}: ${ror.uniqueCode}  •  ${res.getString(R.string.ror_revenue)}: ${ror.revenue.ifBlank { "-" }}", fontSize = 12.sp, color = p.textPrimary)
            Button(onClick = onSavePdf, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(res.getString(R.string.btn_save_pdf), fontWeight = FontWeight.Bold)
            }
            HorizontalDivider(color = p.border)
            Text(res.getString(R.string.ror_plots_area), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
            ror.khasraEntries.forEach { entry ->
                val cleanNum = extractDecimalNumber(entry.areaHectare)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("• ${entry.khasraNo}", fontSize = 12.5.sp, color = p.textPrimary)
                    Text(
                        text = "${entry.areaHectare} ${res.getString(R.string.unit_ha)}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent,
                        textDecoration = if (cleanNum.isNotEmpty()) TextDecoration.Underline else TextDecoration.None,
                        modifier = Modifier.let { if (cleanNum.isNotEmpty()) it.clickable { onConvertArea(cleanNum) } else it }
                            .padding(vertical = 2.dp, horizontal = 4.dp)
                    )
                }
            }
            if (ror.ownerEntries.isNotEmpty()) {
                Text(res.getString(R.string.ror_owners), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                ror.owners(isHindi).forEach { Text(it, fontSize = 12.sp, color = p.textPrimary) }
            }
            if (ror.orders.isNotEmpty()) {
                Text(res.getString(R.string.ror_orders), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                ror.orders.forEach { Text("• $it", fontSize = 12.sp, color = p.textSecondary) }
            }
            if (ror.remarks.isNotEmpty()) {
                Text(res.getString(R.string.ror_remarks), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                ror.remarks.forEach { Text("• $it", fontSize = 12.sp, color = p.textSecondary) }
            }
        }
    }
}

@Composable
private fun AndamanRorCard(
    ror: AndamanRorResult,
    onConvertArea: (String) -> Unit,
    onOpenPortal: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val title = res.getString(R.string.native_andaman_ror_title, ror.surveyOrHolding)
    val metaLine = listOfNotNull(
        ror.village.takeIf { it.isNotBlank() },
        ror.tehsil.takeIf { it.isNotBlank() },
        ror.district.takeIf { it.isNotBlank() },
        ror.pcNo.takeIf { it.isNotBlank() }?.let { "PC: $it" },
        ror.riCircleNo.takeIf { it.isNotBlank() }?.let { "RI: $it" }
    ).joinToString(" • ")

    val summary = buildString {
        appendLine(title)
        appendLine(res.getString(R.string.ror_uncertified_notice))
        if (metaLine.isNotBlank()) appendLine(metaLine)
        ror.rows.forEach { row ->
            appendLine("Holding ${row.holdingNo} | ${row.tenant} | Plot ${row.surveyPlotNo} | ${row.areaHectare} ha | Rev ₹${row.landRevenue}")
            if (row.natureOfRight.isNotBlank() || row.natureOfUse.isNotBlank()) {
                appendLine("  ${row.natureOfRight} • ${row.soilClass} • ${row.natureOfUse}".trim(' ', '•'))
            }
            if (row.remarks.isNotBlank()) appendLine("  Remarks: ${row.remarks}")
        }
        if (ror.rows.isEmpty()) appendLine(ror.rawText)
        if (ror.totalHoldings.isNotBlank() || ror.totalArea.isNotBlank()) {
            appendLine(res.getString(R.string.native_andaman_totals, ror.totalHoldings, ror.totalArea, ror.totalRevenue))
        }
    }.trim()

    GlassShell(radius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 15.5.sp, color = p.accent, modifier = Modifier.weight(1f))
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_land_record), summary, isSensitive = true) },
                    onShare = { shareText(context, res, title, summary) }
                )
            }
            NoticeBanner(text = res.getString(R.string.ror_uncertified_notice))
            if (metaLine.isNotBlank()) {
                Text(metaLine, fontSize = 12.sp, color = p.textSecondary)
            }
            HorizontalDivider(color = p.border)
            if (ror.rows.isNotEmpty()) {
                ror.rows.forEach { row ->
                    val cleanArea = extractDecimalNumber(row.areaHectare)
                    GlassTile(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Holding #${row.holdingNo}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                                if (row.surveyPlotNo.isNotBlank()) GlassBadge("Plot ${row.surveyPlotNo}", p.accent)
                            }
                            if (row.tenant.isNotBlank()) Text(row.tenant, fontSize = 12.5.sp, color = p.textPrimary)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = listOf(row.natureOfRight, row.soilClass, row.natureOfUse).filter { it.isNotBlank() }.joinToString(" • "),
                                    fontSize = 11.5.sp, color = p.textSecondary, modifier = Modifier.weight(1f)
                                )
                                if (row.areaHectare.isNotBlank()) {
                                    Text(
                                        text = "${row.areaHectare} ${res.getString(R.string.unit_ha)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.accent,
                                        textDecoration = if (cleanArea.isNotEmpty()) TextDecoration.Underline else TextDecoration.None,
                                        modifier = Modifier.let { if (cleanArea.isNotEmpty()) it.clickable { onConvertArea(cleanArea) } else it }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (row.landRevenue.isNotBlank()) {
                                Text("${res.getString(R.string.ror_revenue)}: ₹${row.landRevenue}", fontSize = 11.5.sp, color = p.textSecondary)
                            }
                            if (row.remarks.isNotBlank()) {
                                Text("${res.getString(R.string.ror_remarks)}: ${row.remarks}", fontSize = 11.5.sp, color = p.textSecondary)
                            }
                        }
                    }
                }
            } else {
                Text(ror.rawText.take(4000), fontSize = 12.sp, color = p.textPrimary)
            }
            if (ror.totalHoldings.isNotBlank() || ror.totalArea.isNotBlank()) {
                Text(
                    res.getString(R.string.native_andaman_totals, ror.totalHoldings.ifBlank { "-" }, ror.totalArea.ifBlank { "-" }, ror.totalRevenue.ifBlank { "-" }),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.success
                )
            }
            OutlinedButton(onClick = onOpenPortal, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(res.getString(R.string.native_land_open_portal), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun GenericNativeLandCard(
    title: String,
    headerTitleRes: Int,
    locationLine: String,
    rawText: String,
    portalUrl: String,
    portalTitle: String,
    onOpenPortal: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val header = res.getString(headerTitleRes, title)
    val summary = buildString {
        appendLine(header)
        appendLine(res.getString(R.string.ror_uncertified_notice))
        if (locationLine.isNotBlank()) appendLine(locationLine)
        appendLine(rawText.take(6000))
    }.trim()

    GlassShell(radius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(header, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = p.accent, modifier = Modifier.weight(1f))
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_land_record), summary, isSensitive = true) },
                    onShare = { shareText(context, res, header, summary) }
                )
            }
            NoticeBanner(text = res.getString(R.string.ror_uncertified_notice))
            if (locationLine.isNotBlank()) {
                Text(locationLine, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.textSecondary)
            }
            HorizontalDivider(color = p.border)
            Text(rawText.take(5000), fontSize = 12.sp, color = p.textPrimary)
            if (portalUrl.isNotBlank()) {
                OutlinedButton(onClick = onOpenPortal, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${res.getString(R.string.native_land_open_portal)} ($portalTitle)", fontSize = 12.sp)
                }
            }
        }
    }
}
