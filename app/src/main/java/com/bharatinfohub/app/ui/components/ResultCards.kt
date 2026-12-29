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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import com.bharatinfohub.app.data.FavoriteEntry
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.IfscDetails
import com.bharatinfohub.app.data.MandiRow
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.UpRecordRow
import com.bharatinfohub.app.data.UpRorSummary
import com.bharatinfohub.app.data.WeatherApi
import com.bharatinfohub.app.data.WeatherReport
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.PinSubMode
import com.bharatinfohub.app.ui.SearchCat
import com.bharatinfohub.app.ui.WeatherSubMode
import com.bharatinfohub.app.ui.copyText
import com.bharatinfohub.app.ui.extractDecimalNumber
import com.bharatinfohub.app.ui.openInAppTab
import com.bharatinfohub.app.ui.shareText
import com.bharatinfohub.app.ui.theme.GlassBadge
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.GlassTile
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

/**
 * Strictly scopes every result item to its active category & sub-mode inside LazyColumn.
 * Never shows PIN results in IFSC mode, Weather in Mandi mode, or UP Bhulekh for non-UP states.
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
                            textKey = state.pinResults.size,
                            isPin = true,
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
            }
        }

        SearchCat.WEATHER -> {
            if (state.weatherSubMode == WeatherSubMode.MANDI) {
                if (state.mandiDistrictFallback && state.mandiResults.isNotEmpty()) {
                    item(key = "mandi_fallback_notice") {
                        val res = LocalResContext.current
                        val st = state.selectedState?.let { GeoRepository.displayName(it, state.isHindi) }.orEmpty()
                        NoticeBanner(
                            text = res.getString(
                                R.string.mandi_district_fallback_notice,
                                state.selectedDistrict,
                                st
                            )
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
                    ) { _, m ->
                        MandiResultCard(m)
                    }
                }
            } else {
                state.weatherReport?.let { report ->
                    item(key = "weather_${report.locationLabel}") {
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
                    val context = LocalContext.current
                    val p = LocalGlass.current
                    val res = LocalResContext.current
                    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(book.title, fontWeight = FontWeight.ExtraBold, color = p.accent, fontSize = 15.sp)
                            Text(
                                "${book.classLabel} • ${book.subject} • ${book.bookCode}",
                                fontSize = 12.sp,
                                color = p.textSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (book.hasPrelims) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { openInAppTab(context, res, book.prelimsPdfUrl) },
                                        label = { Text(res.getString(R.string.ncert_prelims_pdf), fontSize = 11.5.sp) }
                                    )
                                }
                                for (ch in book.chapterRange) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { openInAppTab(context, res, book.chapterPdfUrl(ch)) },
                                        label = { Text(res.getString(R.string.ncert_chapter_chip, ch), fontSize = 11.5.sp) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        SearchCat.COURT -> {
            state.ecourtsResult?.let { result ->
                item(key = "ecourts_result") {
                    val context = LocalContext.current
                    val p = LocalGlass.current
                    val res = LocalResContext.current
                    val shareBody = if (result.pairs.isNotEmpty()) {
                        result.pairs.joinToString("\n") { (k, v) -> "$k: $v" }
                    } else {
                        result.fullText
                    }
                    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = res.getString(R.string.ecourts_title),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    color = p.accent,
                                    modifier = Modifier.weight(1f)
                                )
                                ResultActionRow(
                                    onCopy = {
                                        copyText(
                                            context,
                                            res,
                                            res.getString(R.string.clip_label_ecourts),
                                            shareBody,
                                            isSensitive = true
                                        )
                                    },
                                    onShare = {
                                        shareText(context, res, res.getString(R.string.ecourts_title), shareBody)
                                    }
                                )
                            }
                            if (result.pairs.isNotEmpty()) {
                                result.pairs.forEach { (k, v) ->
                                    Text("$k: $v", fontSize = 12.5.sp, color = p.textPrimary)
                                }
                            } else {
                                Text(result.fullText, fontSize = 12.5.sp, color = p.textPrimary)
                            }
                        }
                    }
                }
            }
        }

        SearchCat.LAND -> {
            val isUp = state.selectedState?.let { GeoRepository.isUttarPradesh(it.nameEn) } == true
            if (isUp) {
                if (state.rorLoading) {
                    item(key = "up_ror_loading") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                state.upRor?.let { ror ->
                    item(key = "up_ror_${ror.khata}_${ror.uniqueCode}") {
                        UpRorCard(
                            ror = ror,
                            isHindi = state.isHindi,
                            fromCache = state.resultFromCache,
                            onConvertArea = { area -> viewModel.openConverter(area) }
                        )
                    }
                }
                if (state.upRows.isNotEmpty()) {
                    item(key = "up_rows_header") {
                        val p = LocalGlass.current
                        val res = LocalResContext.current
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = res.getString(R.string.results_up_count, state.upRows.size),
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
                        items = state.upRows,
                        key = { idx, r -> "up_${r.khata}_${r.uniqueCode}_${r.khasra}_$idx" }
                    ) { _, r ->
                        UpRecordRowCard(
                            r = r,
                            onClick = { viewModel.openUpKhatauni(r) }
                        )
                    }
                }
            }
        }

        SearchCat.GOVT -> Unit
    }
}

@Composable
private fun ResultsHeader(textKey: Int, isPin: Boolean, fromCache: Boolean) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isPin) res.getString(R.string.results_pin_count, textKey) else "",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = p.success
        )
        if (fromCache) {
            GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
        }
    }
}

@Composable
private fun PinResultCard(
    po: PostOfficeItem,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val summary = "${po.name} — ${po.pincode}\n${po.branchType} • ${po.deliveryStatus}\n" +
        "${po.block}, ${po.district}, ${po.state}\n" +
        "${res.getString(R.string.label_division, po.division)} • ${res.getString(R.string.label_region, po.region)}"

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    po.name,
                    fontWeight = FontWeight.Bold,
                    color = p.textPrimary,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                GlassBadge(po.pincode, p.accent)
            }
            Text("${po.branchType} • ${po.deliveryStatus}", fontSize = 12.sp, color = p.textSecondary)
            Text("${po.block}, ${po.district}, ${po.state}", fontSize = 13.sp, color = p.textPrimary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${res.getString(R.string.label_division, po.division)} • ${res.getString(R.string.label_region, po.region)}",
                    fontSize = 11.5.sp,
                    color = p.textSecondary,
                    modifier = Modifier.weight(1f)
                )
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
private fun IfscResultCard(
    b: IfscDetails,
    fromCache: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit
) {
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
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    b.bank,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.accent,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                if (fromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                ResultActionRow(
                    onCopy = {
                        copyText(
                            context,
                            res,
                            res.getString(R.string.clip_label_ifsc),
                            summary,
                            isSensitive = true
                        )
                    },
                    onShare = { shareText(context, res, "${b.bank} (${b.ifsc})", summary) },
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite
                )
            }
            Text("${b.branch} (${b.ifsc})", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
            Text(b.address, fontSize = 12.5.sp, color = p.textSecondary)
            Text("${b.city}, ${b.district}, ${b.state}", fontSize = 12.5.sp, color = p.textPrimary)
            if (b.micr.isNotBlank()) {
                Text(res.getString(R.string.label_micr, b.micr), fontSize = 12.sp, color = p.textSecondary)
            }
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
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${m.commodity} (${m.variety})",
                    fontWeight = FontWeight.Bold,
                    color = p.textPrimary,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
                GlassBadge(res.getString(R.string.mandi_modal_badge, m.modalPrice), p.success)
            }
            Text("${m.market}, ${m.district} • ${m.arrivalDate}", fontSize = 11.5.sp, color = p.textSecondary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    priceLine,
                    fontSize = 12.sp,
                    color = p.accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_mandi), summary) },
                    onShare = { shareText(context, res, "${m.commodity} — ${m.market}", summary) }
                )
            }
        }
    }
}

@Composable
private fun WeatherResultCard(
    w: WeatherReport,
    isHindi: Boolean,
    fromCache: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current
    val desc = WeatherApi.weatherDescription(w.currentCode, isHindi)
    val summary = buildString {
        appendLine("${w.locationLabel}: ${w.currentTemp}°C ($desc)")
        appendLine(res.getString(R.string.label_wind, w.windSpeed.toString()))
        w.daily.forEach { d ->
            appendLine("${d.date}: ${d.minTemp}° / ${d.maxTemp}° (Rain ${d.rainChance}%)")
        }
    }.trim()

    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(w.locationLabel, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 16.sp)
                    Text(desc, fontSize = 12.5.sp, color = p.textSecondary)
                }
                if (fromCache) {
                    GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                    Spacer(Modifier.width(6.dp))
                }
                Text("${w.currentTemp}°C", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    res.getString(R.string.label_wind, w.windSpeed.toString()),
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
                ResultActionRow(
                    onCopy = { copyText(context, res, res.getString(R.string.clip_label_weather), summary) },
                    onShare = { shareText(context, res, w.locationLabel, summary) },
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite
                )
            }
            HorizontalDivider(color = p.border)
            w.daily.forEach { d ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(d.date, fontSize = 12.5.sp, color = p.textPrimary, modifier = Modifier.weight(1f))
                    Text("🌧 ${d.rainChance}%", fontSize = 12.sp, color = p.accent)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "${d.minTemp}° / ${d.maxTemp}°",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.textPrimary
                    )
                }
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
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = r.name.ifBlank { res.getString(R.string.label_khata_num, r.khata) },
                    fontWeight = FontWeight.Bold,
                    color = p.textPrimary,
                    fontSize = 14.5.sp,
                    modifier = Modifier.weight(1f)
                )
                GlassBadge(res.getString(R.string.label_gata_badge, r.khasra), p.accent)
            }
            if (r.father.isNotBlank()) {
                Text(
                    "${res.getString(R.string.label_father_spouse)}: ${r.father}",
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            }
            Text(
                "${res.getString(R.string.label_khata)}: ${r.khata} • ${res.getString(R.string.label_area)}: ${r.area} ${res.getString(R.string.unit_ha)}",
                fontSize = 12.sp,
                color = p.textPrimary
            )
        }
    }
}

@Composable
private fun UpRorCard(
    ror: UpRorSummary,
    isHindi: Boolean,
    fromCache: Boolean,
    onConvertArea: (String) -> Unit
) {
    val context = LocalContext.current
    val p = LocalGlass.current
    val res = LocalResContext.current

    val title = res.getString(R.string.ror_title, ror.khata)
    val summary = buildString {
        appendLine(title)
        if (ror.landTypes.isNotEmpty()) {
            appendLine("${res.getString(R.string.ror_category)}: ${ror.landTypes.joinToString("; ")}")
        }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = p.accent,
                    modifier = Modifier.weight(1f)
                )
                if (fromCache) GlassBadge(res.getString(R.string.label_cached_offline), p.warning)
                ResultActionRow(
                    onCopy = {
                        copyText(
                            context,
                            res,
                            res.getString(R.string.clip_label_khatauni),
                            summary,
                            isSensitive = true
                        )
                    },
                    onShare = { shareText(context, res, title, summary) }
                )
            }
            if (ror.landTypes.isNotEmpty()) {
                Text(
                    "${res.getString(R.string.ror_category)}: ${ror.landTypes.joinToString("; ")}",
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            }
            Text(
                "${res.getString(R.string.ror_unique_code)}: ${ror.uniqueCode}  •  ${res.getString(R.string.ror_revenue)}: ${ror.revenue.ifBlank { "-" }}",
                fontSize = 12.sp,
                color = p.textPrimary
            )
            HorizontalDivider(color = p.border)
            Text(
                res.getString(R.string.ror_plots_area),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = p.textPrimary
            )
            ror.khasraEntries.forEach { entry ->
                val cleanNum = extractDecimalNumber(entry.areaHectare)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "• ${entry.khasraNo}",
                        fontSize = 12.5.sp,
                        color = p.textPrimary
                    )
                    Text(
                        text = "${entry.areaHectare} ${res.getString(R.string.unit_ha)}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent,
                        textDecoration = if (cleanNum.isNotEmpty()) TextDecoration.Underline else TextDecoration.None,
                        modifier = Modifier
                            .let {
                                if (cleanNum.isNotEmpty()) {
                                    it.clickable { onConvertArea(cleanNum) }
                                } else {
                                    it
                                }
                            }
                            .padding(vertical = 2.dp, horizontal = 4.dp)
                    )
                }
            }
            if (ror.ownerEntries.isNotEmpty()) {
                Text(
                    res.getString(R.string.ror_owners),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = p.textPrimary
                )
                ror.owners(isHindi).forEach { Text(it, fontSize = 12.sp, color = p.textPrimary) }
            }
            if (ror.orders.isNotEmpty()) {
                Text(
                    res.getString(R.string.ror_orders),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = p.textPrimary
                )
                ror.orders.forEach { Text("• $it", fontSize = 12.sp, color = p.textSecondary) }
            }
            if (ror.remarks.isNotEmpty()) {
                Text(
                    res.getString(R.string.ror_remarks),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = p.textPrimary
                )
                ror.remarks.forEach { Text("• $it", fontSize = 12.sp, color = p.textSecondary) }
            }
        }
    }
}
