package com.bharatinfohub.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.LocalPostOffice
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bharatinfohub.app.data.EcourtsNativeApi
import com.bharatinfohub.app.data.EcourtsResult
import com.bharatinfohub.app.data.EducationBoard
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.GovtScheme
import com.bharatinfohub.app.data.HttpPool
import com.bharatinfohub.app.data.IfscApi
import com.bharatinfohub.app.data.IfscDetails
import com.bharatinfohub.app.data.LandUnit
import com.bharatinfohub.app.data.LandUnitConverter
import com.bharatinfohub.app.data.MandiNativeApi
import com.bharatinfohub.app.data.MandiRow
import com.bharatinfohub.app.data.NcertBookItem
import com.bharatinfohub.app.data.NcertNativeApi
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.IfscDetails
import com.bharatinfohub.app.data.LandUnit
import com.bharatinfohub.app.data.LandUnitConverter
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.StateEntry
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import com.bharatinfohub.app.data.UpDistrict
import com.bharatinfohub.app.data.UpRecordRow
import com.bharatinfohub.app.data.UpRorSummary
import com.bharatinfohub.app.data.UpTehsil
import com.bharatinfohub.app.data.UpVillage
import com.bharatinfohub.app.data.WeatherApi
import com.bharatinfohub.app.data.WeatherReport
import kotlinx.coroutines.launch
import java.util.Locale

private enum class SearchCat(
    val hi: String,
    val en: String,
    val icon: ImageVector,
    val badgeHi: String,
    val badgeEn: String,
    val isNative: Boolean
) {
    LAND("भूमि रिकॉर्ड", "Land Records", Icons.Rounded.Landscape, "UP Native • 36 States", "UP Native • 36 States", true),
    EDU("स्कूल / रिज़ल्ट", "School / Result", Icons.Rounded.School, "Native NCERT + 17 Boards", "Native NCERT + 17 Boards", true),
    PIN_IFSC("PIN / IFSC", "PIN / IFSC", Icons.Rounded.LocalPostOffice, "Live Native API", "Live Native API", true),
    WEATHER("मौसम व मंडी", "Weather & Mandi", Icons.Rounded.WbSunny, "Live Native API", "Live Native API", true),
    COURT("कोर्ट / वाद", "Court Cases", Icons.Rounded.Gavel, "Native eCourts CNR", "Native eCourts CNR", true),
    GOVT("सरकारी योजना", "Govt Schemes", Icons.Rounded.AccountBalance, "In-App Portals", "In-App Portals", false)
}

private fun openInAppTab(context: Context, url: String) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url))
    } catch (_: Exception) {
        Toast.makeText(context, "Could not open: $url", Toast.LENGTH_SHORT).show()
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MasterSearchScreen() {
    val context = LocalContext.current
    val p = LocalGlass.current
    val scope = rememberCoroutineScope()

    val states = remember {
        HttpPool.init(context.applicationContext)
        GeoRepository.loadAll(context)
    }
    var isHindi by remember { mutableStateOf(false) }
    fun tr(hi: String, en: String) = if (isHindi) hi else en

    var activeCat by remember { mutableStateOf(SearchCat.LAND) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Land state
    var selectedState by remember {
        mutableStateOf(states.firstOrNull { GeoRepository.isUttarPradesh(it.nameEn) } ?: states.first())
    }
    var selectedDistrict by remember { mutableStateOf(selectedState.districts.firstOrNull().orEmpty()) }
    var upDistrict by remember { mutableStateOf(UpBhulekhNativeApi.districts.firstOrNull { it.en == "Pratapgarh" } ?: UpBhulekhNativeApi.districts.first()) }
    var upTehsils by remember { mutableStateOf<List<UpTehsil>>(emptyList()) }
    var upTehsil by remember { mutableStateOf<UpTehsil?>(null) }
    var upVillages by remember { mutableStateOf<List<UpVillage>>(emptyList()) }
    var upVillage by remember { mutableStateOf<UpVillage?>(null) }
    var upSearchMode by remember { mutableStateOf("gata") } // gata | khata | name
    var upRows by remember { mutableStateOf<List<UpRecordRow>>(emptyList()) }
    var upRor by remember { mutableStateOf<UpRorSummary?>(null) }

    // Non-UP States: Live Tehsil/Block & Village/Locality pickers via India Post API
    var nonUpLocalities by remember { mutableStateOf<List<PostOfficeItem>>(emptyList()) }
    var nonUpBlocks by remember { mutableStateOf<List<String>>(emptyList()) }
    var nonUpBlock by remember { mutableStateOf<String?>(null) }
    var nonUpVillage by remember { mutableStateOf<PostOfficeItem?>(null) }
    var nonUpLocLoading by remember { mutableStateOf(false) }

    // Edu + Native NCERT state
    var selectedBoard by remember { mutableStateOf(StatePortals.educationBoards.first()) }
    var ncertCatalog by remember { mutableStateOf<List<NcertBookItem>>(emptyList()) }
    var ncertClass by remember { mutableStateOf<Int?>(null) }
    var ncertSubject by remember { mutableStateOf<String?>(null) }
    var ncertBook by remember { mutableStateOf<NcertBookItem?>(null) }
    var ncertLoading by remember { mutableStateOf(false) }

    // PIN / IFSC state
    var pinMode by remember { mutableStateOf(true) } // true = PIN, false = IFSC
    var pinResults by remember { mutableStateOf<List<PostOfficeItem>>(emptyList()) }
    var ifscResult by remember { mutableStateOf<IfscDetails?>(null) }

    // Weather + Native Mandi state
    var mandiMode by remember { mutableStateOf(false) } // false = Weather, true = Mandi
    var weatherReport by remember { mutableStateOf<WeatherReport?>(null) }
    var mandiResults by remember { mutableStateOf<List<MandiRow>>(emptyList()) }

    // Native eCourts CNR state
    val ecourtsSession = remember { EcourtsNativeApi.Session() }
    var ecourtsCaptcha by remember { mutableStateOf<ByteArray?>(null) }
    var ecourtsCaptchaInput by remember { mutableStateOf("") }
    var ecourtsResult by remember { mutableStateOf<EcourtsResult?>(null) }
    var ecourtsBusy by remember { mutableStateOf(false) }

    // Govt Scheme state
    var selectedScheme by remember { mutableStateOf(StatePortals.govtSchemes.first()) }

    // Dialog states
    var pickerTitle by remember { mutableStateOf<String?>(null) }
    var pickerItems by remember { mutableStateOf<List<String>>(emptyList()) }
    var onPickerSelect by remember { mutableStateOf<(Int) -> Unit>({}) }
    var showConverter by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    // Auto-load UP tehsils when UP district selected in Land mode
    LaunchedEffect(activeCat, selectedState, upDistrict) {
        if (activeCat == SearchCat.LAND && GeoRepository.isUttarPradesh(selectedState.nameEn)) {
            try {
                val list = UpBhulekhNativeApi.tehsils(upDistrict.code)
                upTehsils = list
                upTehsil = list.firstOrNull()
            } catch (_: Exception) {
                upTehsils = emptyList()
            }
        }
    }
    LaunchedEffect(upTehsil) {
        val t = upTehsil ?: return@LaunchedEffect
        if (activeCat == SearchCat.LAND && GeoRepository.isUttarPradesh(selectedState.nameEn)) {
            try {
                val list = UpBhulekhNativeApi.villages(upDistrict.code, t.code)
                upVillages = list
                upVillage = list.firstOrNull()
            } catch (_: Exception) {
                upVillages = emptyList()
            }
        }
    }
    // Auto-load live Block/Tehsil & Village/PO for ANY of the other 35 States/UTs!
    LaunchedEffect(activeCat, selectedState, selectedDistrict) {
        if (activeCat == SearchCat.LAND && !GeoRepository.isUttarPradesh(selectedState.nameEn) && selectedDistrict.isNotBlank()) {
            nonUpLocLoading = true
            try {
                val list = PostalPinApi.localitiesForDistrict(selectedState.nameEn, selectedDistrict)
                nonUpLocalities = list
                val blocks = list.map { PostalPinApi.groupLabel(it) }.distinct().sorted()
                nonUpBlocks = blocks
                nonUpBlock = blocks.firstOrNull()
                nonUpVillage = list.firstOrNull { PostalPinApi.groupLabel(it) == nonUpBlock } ?: list.firstOrNull()
            } catch (_: Exception) {
                nonUpLocalities = emptyList()
                nonUpBlocks = emptyList()
                nonUpBlock = null
                nonUpVillage = null
            } finally {
                nonUpLocLoading = false
            }
        }
    }

    fun executeSearch() {
        errorMsg = null
        val q = query.trim()
        when (activeCat) {
            SearchCat.PIN_IFSC -> {
                if (q.isEmpty()) {
                    errorMsg = tr("कृपया PIN कोड या IFSC डालें।", "Please enter a PIN code or IFSC.")
                    return
                }
                loading = true
                pinResults = emptyList()
                ifscResult = null
                scope.launch {
                    try {
                        if (pinMode) {
                            val res = PostalPinApi.lookup(q)
                            if (res.isEmpty()) errorMsg = tr("कोई डाकघर नहीं मिला।", "No post office found.")
                            pinResults = res
                        } else {
                            ifscResult = IfscApi.lookup(q)
                        }
                    } catch (e: Exception) {
                        errorMsg = e.message ?: tr("खोज विफल हुई।", "Lookup failed.")
                    } finally {
                        loading = false
                    }
                }
            }
            SearchCat.WEATHER -> {
                loading = true
                errorMsg = null
                if (mandiMode) {
                    mandiResults = emptyList()
                    scope.launch {
                        try {
                            val list = MandiNativeApi.fetchRates(
                                stateEn = selectedState.nameEn,
                                district = selectedDistrict,
                                commodity = q
                            )
                            if (list.isEmpty()) {
                                // Fallback: retry state-wide without district filter
                                val wide = MandiNativeApi.fetchRates(selectedState.nameEn, "", q)
                                if (wide.isEmpty()) {
                                    errorMsg = tr("मंडी भाव उपलब्ध नहीं मिले।", "No live mandi rates found for this filter.")
                                }
                                mandiResults = wide
                            } else {
                                mandiResults = list
                            }
                        } catch (e: Exception) {
                            errorMsg = e.message ?: tr("मंडी डेटा लोड नहीं हुआ।", "Mandi data unavailable.")
                        } finally {
                            loading = false
                        }
                    }
                } else {
                    val city = q.ifEmpty { selectedDistrict.ifEmpty { "Lucknow" } }
                    weatherReport = null
                    scope.launch {
                        try {
                            weatherReport = WeatherApi.fetchForCity(city)
                        } catch (e: Exception) {
                            errorMsg = e.message ?: tr("मौसम डेटा नहीं मिला।", "Weather data unavailable.")
                        } finally {
                            loading = false
                        }
                    }
                }
            }
            SearchCat.LAND -> {
                if (GeoRepository.isUttarPradesh(selectedState.nameEn)) {
                    val v = upVillage
                    if (v == null) {
                        errorMsg = tr("कृपया तहसील और ग्राम चुनें।", "Please select a Tehsil and Village.")
                        return
                    }
                    if (q.isEmpty()) {
                        errorMsg = tr("कृपया नाम, गाटा या खाता संख्या लिखें।", "Enter Name, Gata, or Khata number.")
                        return
                    }
                    loading = true
                    upRows = emptyList()
                    upRor = null
                    scope.launch {
                        try {
                            val res = UpBhulekhNativeApi.search(upDistrict.code, v.code, q, upSearchMode)
                            if (res.isEmpty()) errorMsg = tr("कोई रिकॉर्ड नहीं मिला।", "No record found.")
                            upRows = res
                        } catch (e: Exception) {
                            errorMsg = e.message ?: tr("UP भूलेख सर्वर से डेटा नहीं मिला।", "UP Bhulekh request failed.")
                        } finally {
                            loading = false
                        }
                    }
                } else {
                    val info = StatePortals.byState[selectedState.nameEn]
                    val clip = listOfNotNull(
                        q.takeIf { it.isNotEmpty() },
                        nonUpVillage?.name,
                        nonUpBlock,
                        selectedDistrict,
                        selectedState.nameEn
                    ).joinToString(", ")
                    if (clip.isNotEmpty()) copyText(context, "Location/Query", clip)
                    if (info != null) openInAppTab(context, info.landUrl)
                }
            }
            SearchCat.EDU -> {
                if (selectedBoard.isNcert) {
                    ncertLoading = true
                    errorMsg = null
                    scope.launch {
                        try {
                            val catalog = NcertNativeApi.fetchCatalog()
                            ncertCatalog = catalog
                            if (catalog.isEmpty()) errorMsg = tr("NCERT सूची नहीं मिली।", "Could not load NCERT catalog.")
                        } catch (e: Exception) {
                            errorMsg = e.message ?: tr("NCERT लोड विफल।", "NCERT fetch failed.")
                        } finally {
                            ncertLoading = false
                        }
                    }
                } else {
                    if (q.isNotEmpty()) copyText(context, "Query", q)
                    openInAppTab(context, selectedBoard.resultUrl)
                }
            }
            SearchCat.COURT -> {
                if (ecourtsCaptcha == null) {
                    ecourtsBusy = true
                    errorMsg = null
                    scope.launch {
                        try {
                            ecourtsCaptcha = ecourtsSession.loadCaptcha()
                        } catch (e: Exception) {
                            errorMsg = e.message ?: tr("eCourts कैप्चा लोड नहीं हुआ।", "eCourts captcha failed.")
                        } finally {
                            ecourtsBusy = false
                        }
                    }
                } else {
                    loading = true
                    ecourtsResult = null
                    errorMsg = null
                    scope.launch {
                        try {
                            val (res, nextCap) = ecourtsSession.searchByCnr(q, ecourtsCaptchaInput)
                            ecourtsResult = res
                            ecourtsCaptchaInput = ""
                            if (nextCap != null) ecourtsCaptcha = nextCap
                        } catch (e: Exception) {
                            errorMsg = e.message ?: tr("केस स्थिति नहीं मिली।", "Case lookup failed.")
                        } finally {
                            loading = false
                        }
                    }
                }
            }
            SearchCat.GOVT -> {
                if (q.isNotEmpty()) copyText(context, "Application No", q)
                openInAppTab(context, selectedScheme.url)
            }
        }
    }

    AmbientGlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("भारत इन्फो हब", "Bharat Info Hub"),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.textPrimary
                    )
                    Text(
                        text = tr("पूरे भारत के लिए स्मार्ट ग्लास सर्च", "Smart Frosted-Glass Search for India"),
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                }
                GlassTile(radius = 50.dp, onClick = { isHindi = !isHindi }) {
                    Text(
                        text = if (isHindi) "EN" else "हिंदी",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            // Frosted Glass Master Search Body
            GlassShell(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("1. आप क्या खोजना चाहते हैं?", "1. What do you want to search?"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.textSecondary
                        )
                        GlassBadge(
                            text = tr(activeCat.badgeHi, activeCat.badgeEn),
                            color = if (activeCat.isNative) p.success else p.warning
                        )
                    }

                    // 2x3 Category Grid
                    val rows = SearchCat.entries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (pair in rows) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (cat in pair) {
                                    GlassTile(
                                        modifier = Modifier.weight(1f),
                                        active = activeCat == cat,
                                        onClick = {
                                            activeCat = cat
                                            errorMsg = null
                                            upRows = emptyList()
                                            upRor = null
                                            pinResults = emptyList()
                                            ifscResult = null
                                            weatherReport = null
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = cat.icon,
                                                contentDescription = null,
                                                tint = if (activeCat == cat) p.accent else p.textSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = tr(cat.hi, cat.en),
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = p.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = p.border)

                    // Step 2: Dynamic Context Fields
                    Text(
                        text = tr("2. विवरण चुनें", "2. Select Details"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.textSecondary
                    )

                    when (activeCat) {
                        SearchCat.LAND -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PickerBox(
                                    modifier = Modifier.weight(1f),
                                    label = tr("राज्य / UT (36)", "State / UT (36)"),
                                    value = GeoRepository.displayName(selectedState, isHindi),
                                    onClick = {
                                        pickerTitle = tr("राज्य / UT चुनें", "Select State / UT")
                                        pickerItems = states.map { GeoRepository.displayName(it, isHindi) }
                                        onPickerSelect = { idx ->
                                            selectedState = states[idx]
                                            selectedDistrict = states[idx].districts.firstOrNull().orEmpty()
                                            upRows = emptyList()
                                            upRor = null
                                        }
                                    }
                                )
                                if (GeoRepository.isUttarPradesh(selectedState.nameEn)) {
                                    PickerBox(
                                        modifier = Modifier.weight(1f),
                                        label = tr("UP ज़िला (75)", "UP District (75)"),
                                        value = if (isHindi) upDistrict.hi else upDistrict.en,
                                        onClick = {
                                            pickerTitle = tr("ज़िला चुनें", "Select District")
                                            pickerItems = UpBhulekhNativeApi.districts.map { "${it.hi} (${it.en})" }
                                            onPickerSelect = { idx ->
                                                upDistrict = UpBhulekhNativeApi.districts[idx]
                                                upRows = emptyList()
                                                upRor = null
                                            }
                                        }
                                    )
                                } else {
                                    PickerBox(
                                        modifier = Modifier.weight(1f),
                                        label = tr("ज़िला", "District"),
                                        value = selectedDistrict,
                                        onClick = {
                                            pickerTitle = tr("ज़िला चुनें", "Select District")
                                            pickerItems = selectedState.districts
                                            onPickerSelect = { idx -> selectedDistrict = selectedState.districts[idx] }
                                        }
                                    )
                                }
                            }
                            if (GeoRepository.isUttarPradesh(selectedState.nameEn)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PickerBox(
                                        modifier = Modifier.weight(1f),
                                        label = tr("तहसील", "Tehsil"),
                                        value = upTehsil?.let { if (isHindi) it.hi else it.en } ?: tr("लोड हो रहा...", "Loading..."),
                                        onClick = {
                                            if (upTehsils.isNotEmpty()) {
                                                pickerTitle = tr("तहसील चुनें", "Select Tehsil")
                                                pickerItems = upTehsils.map { "${it.hi} (${it.en})" }
                                                onPickerSelect = { idx -> upTehsil = upTehsils[idx] }
                                            }
                                        }
                                    )
                                    PickerBox(
                                        modifier = Modifier.weight(1f),
                                        label = tr("ग्राम", "Village"),
                                        value = upVillage?.let { if (isHindi) it.hi else it.en } ?: tr("लोड हो रहा...", "Loading..."),
                                        onClick = {
                                            if (upVillages.isNotEmpty()) {
                                                pickerTitle = tr("ग्राम चुनें", "Select Village")
                                                pickerItems = upVillages.map { "${it.hi} (${it.en})" }
                                                onPickerSelect = { idx -> upVillage = upVillages[idx] }
                                            }
                                        }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = upSearchMode == "gata",
                                        onClick = { upSearchMode = "gata" },
                                        label = { Text(tr("गाटा/खसरा", "Gata")) }
                                    )
                                    FilterChip(
                                        selected = upSearchMode == "khata",
                                        onClick = { upSearchMode = "khata" },
                                        label = { Text(tr("खाता सं.", "Khata")) }
                                    )
                                    FilterChip(
                                        selected = upSearchMode == "name",
                                        onClick = { upSearchMode = "name" },
                                        label = { Text(tr("नाम", "Name")) }
                                    )
                                }
                            } else {
                                val filteredVillages = nonUpLocalities.filter {
                                    nonUpBlock == null || PostalPinApi.groupLabel(it) == nonUpBlock
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PickerBox(
                                        modifier = Modifier.weight(1f),
                                        label = tr("तहसील / ब्लॉक", "Tehsil / Block"),
                                        value = when {
                                            nonUpLocLoading -> tr("लोड हो रहा...", "Loading...")
                                            nonUpBlock != null -> nonUpBlock!!
                                            else -> tr("उपलब्ध नहीं", "Not available")
                                        },
                                        onClick = {
                                            if (nonUpBlocks.isNotEmpty()) {
                                                pickerTitle = tr("तहसील / ब्लॉक चुनें", "Select Tehsil / Block")
                                                pickerItems = nonUpBlocks
                                                onPickerSelect = { idx ->
                                                    val b = nonUpBlocks[idx]
                                                    nonUpBlock = b
                                                    nonUpVillage = nonUpLocalities.firstOrNull { PostalPinApi.groupLabel(it) == b }
                                                }
                                            }
                                        }
                                    )
                                    PickerBox(
                                        modifier = Modifier.weight(1f),
                                        label = tr("ग्राम / क्षेत्र (PIN)", "Village / Area (PIN)"),
                                        value = when {
                                            nonUpLocLoading -> tr("लोड हो रहा...", "Loading...")
                                            nonUpVillage != null -> "${nonUpVillage!!.name} (${nonUpVillage!!.pincode})"
                                            else -> tr("उपलब्ध नहीं", "Not available")
                                        },
                                        onClick = {
                                            if (filteredVillages.isNotEmpty()) {
                                                pickerTitle = tr("ग्राम / क्षेत्र चुनें", "Select Village / Area")
                                                pickerItems = filteredVillages.map { "${it.name} (${it.pincode})" }
                                                onPickerSelect = { idx -> nonUpVillage = filteredVillages[idx] }
                                            }
                                        }
                                    )
                                }
                                Text(
                                    text = tr(
                                        "नोट: इस राज्य का Land API सार्वजनिक नहीं है (CAPTCHA-लॉक)। नीचे ब्लॉक/गाँव India Post से हैं; कुछ छोटे राजस्व गाँव इसमें नहीं होते। Search दबाने पर आपका विवरण कॉपी होकर इन-ऐप आधिकारिक पोर्टल खुलेगा।",
                                        "Note: This state has no public JSON Land API (CAPTCHA-locked). Block/Area uses India Post (excludes tiny revenue villages). Tapping Search copies details & opens the official portal in-app."
                                    ),
                                    fontSize = 11.sp,
                                    color = p.textSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = upSearchMode == "gata",
                                        onClick = { upSearchMode = "gata" },
                                        label = { Text(tr("गाटा / सर्वे सं.", "Gata / Survey")) }
                                    )
                                    FilterChip(
                                        selected = upSearchMode == "khata",
                                        onClick = { upSearchMode = "khata" },
                                        label = { Text(tr("खाता / 7-12", "Khata / 7-12")) }
                                    )
                                    FilterChip(
                                        selected = upSearchMode == "name",
                                        onClick = { upSearchMode = "name" },
                                        label = { Text(tr("नाम", "Name")) }
                                    )
                                }
                                val info = StatePortals.byState[selectedState.nameEn]
                                if (info != null) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                val loc = listOfNotNull(nonUpVillage?.name, selectedDistrict).joinToString(", ")
                                                if (loc.isNotBlank()) copyText(context, "Location", loc)
                                                openInAppTab(context, info.landUrl)
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(info.landPortalName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.5.sp)
                                        }
                                        if (info.mapUrl != null) {
                                            OutlinedButton(onClick = { openInAppTab(context, info.mapUrl) }) {
                                                Text(tr("भू-नक्शा", "Map"), fontSize = 11.5.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SearchCat.EDU -> {
                            PickerBox(
                                modifier = Modifier.fillMaxWidth(),
                                label = tr("बोर्ड / यूनिवर्सिटी / परीक्षा", "Board / University / Exam"),
                                value = if (isHindi) selectedBoard.nameHi else selectedBoard.nameEn,
                                onClick = {
                                    pickerTitle = tr("बोर्ड चुनें", "Select Board")
                                    pickerItems = StatePortals.educationBoards.map { if (isHindi) it.nameHi else it.nameEn }
                                    onPickerSelect = { idx -> selectedBoard = StatePortals.educationBoards[idx] }
                                }
                            )
                            if (selectedBoard.isNcert) {
                                LaunchedEffect(selectedBoard) {
                                    if (ncertCatalog.isEmpty() && !ncertLoading) {
                                        ncertLoading = true
                                        try {
                                            ncertCatalog = NcertNativeApi.fetchCatalog()
                                        } catch (_: Exception) {
                                        } finally {
                                            ncertLoading = false
                                        }
                                    }
                                }
                                if (ncertLoading) {
                                    Text(tr("NCERT किताब सूची लोड हो रही है...", "Loading live NCERT catalog..."), fontSize = 12.sp, color = p.textSecondary)
                                } else if (ncertCatalog.isNotEmpty()) {
                                    val classes = ncertCatalog.map { it.classValue }.distinct().sorted()
                                    val subjects = if (ncertClass == null) emptyList() else ncertCatalog.filter { it.classValue == ncertClass }.map { it.subject }.distinct().sorted()
                                    val books = if (ncertClass == null || ncertSubject == null) emptyList() else ncertCatalog.filter { it.classValue == ncertClass && it.subject == ncertSubject }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PickerBox(
                                            modifier = Modifier.weight(1f),
                                            label = tr("कक्षा", "Class"),
                                            value = ncertClass?.let { "Class $it" } ?: tr("चुनें", "Select"),
                                            onClick = {
                                                pickerTitle = tr("कक्षा चुनें", "Select Class")
                                                pickerItems = classes.map { "Class $it" }
                                                onPickerSelect = { idx ->
                                                    ncertClass = classes[idx]
                                                    ncertSubject = null
                                                    ncertBook = null
                                                }
                                            }
                                        )
                                        PickerBox(
                                            modifier = Modifier.weight(1f),
                                            label = tr("विषय", "Subject"),
                                            value = ncertSubject ?: tr("चुनें", "Select"),
                                            onClick = {
                                                if (subjects.isNotEmpty()) {
                                                    pickerTitle = tr("विषय चुनें", "Select Subject")
                                                    pickerItems = subjects
                                                    onPickerSelect = { idx ->
                                                        ncertSubject = subjects[idx]
                                                        ncertBook = null
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    PickerBox(
                                        modifier = Modifier.fillMaxWidth(),
                                        label = tr("किताब", "Book"),
                                        value = ncertBook?.title ?: tr("चुनें", "Select"),
                                        onClick = {
                                            if (books.isNotEmpty()) {
                                                pickerTitle = tr("किताब चुनें", "Select Book")
                                                pickerItems = books.map { it.title }
                                                onPickerSelect = { idx -> ncertBook = books[idx] }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        SearchCat.PIN_IFSC -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = pinMode,
                                    onClick = { pinMode = true; query = ""; errorMsg = null },
                                    label = { Text(tr("डाकघर PIN (Live)", "Postal PIN (Live)")) }
                                )
                                FilterChip(
                                    selected = !pinMode,
                                    onClick = { pinMode = false; query = ""; errorMsg = null },
                                    label = { Text(tr("बैंक IFSC (Live)", "Bank IFSC (Live)")) }
                                )
                            }
                        }

                        SearchCat.WEATHER -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !mandiMode,
                                    onClick = { mandiMode = false; errorMsg = null },
                                    label = { Text(tr("7-दिन मौसम (Live)", "7-Day Weather (Live)")) }
                                )
                                FilterChip(
                                    selected = mandiMode,
                                    onClick = { mandiMode = true; errorMsg = null },
                                    label = { Text(tr("मंडी भाव (Live India)", "Mandi Rates (Live)")) }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PickerBox(
                                    modifier = Modifier.weight(1f),
                                    label = tr("राज्य / UT", "State / UT"),
                                    value = GeoRepository.displayName(selectedState, isHindi),
                                    onClick = {
                                        pickerTitle = tr("राज्य चुनें", "Select State")
                                        pickerItems = states.map { GeoRepository.displayName(it, isHindi) }
                                        onPickerSelect = { idx ->
                                            selectedState = states[idx]
                                            selectedDistrict = states[idx].districts.firstOrNull().orEmpty()
                                        }
                                    }
                                )
                                PickerBox(
                                    modifier = Modifier.weight(1f),
                                    label = tr("शहर / ज़िला", "City / District"),
                                    value = selectedDistrict,
                                    onClick = {
                                        pickerTitle = tr("ज़िला चुनें", "Select District")
                                        pickerItems = selectedState.districts
                                        onPickerSelect = { idx ->
                                            selectedDistrict = selectedState.districts[idx]
                                            if (!mandiMode) query = selectedDistrict
                                        }
                                    }
                                )
                            }
                        }

                        SearchCat.COURT -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = {
                                        ecourtsBusy = true
                                        errorMsg = null
                                        scope.launch {
                                            try {
                                                ecourtsCaptcha = ecourtsSession.loadCaptcha()
                                            } catch (e: Exception) {
                                                errorMsg = e.message ?: "Captcha load failed"
                                            } finally {
                                                ecourtsBusy = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        if (ecourtsBusy) tr("लोड हो रहा...", "Loading...")
                                        else if (ecourtsCaptcha == null) tr("eCourts कैप्चा लोड करें", "Load eCourts Captcha")
                                        else tr("नया कैप्चा", "Refresh Captcha"),
                                        fontSize = 12.sp
                                    )
                                }
                                OutlinedButton(onClick = { openInAppTab(context, "https://vaad.up.gov.in/") }) {
                                    Text(tr("UP RCCMS", "UP RCCMS"), fontSize = 12.sp)
                                }
                            }
                            ecourtsCaptcha?.let { bytes ->
                                val bmp = remember(bytes) {
                                    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = "eCourts Captcha",
                                            modifier = Modifier.height(46.dp)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = ecourtsCaptchaInput,
                                        onValueChange = { ecourtsCaptchaInput = it },
                                        singleLine = true,
                                        label = { Text(tr("कैप्चा", "Captcha")) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                            }
                        }

                        SearchCat.GOVT -> {
                            PickerBox(
                                modifier = Modifier.fillMaxWidth(),
                                label = tr("योजना / सेवा चुनें", "Select Scheme / Service"),
                                value = if (isHindi) selectedScheme.titleHi else selectedScheme.titleEn,
                                onClick = {
                                    pickerTitle = tr("सेवा चुनें", "Select Service")
                                    pickerItems = StatePortals.govtSchemes.map { if (isHindi) it.titleHi else it.titleEn }
                                    onPickerSelect = { idx -> selectedScheme = StatePortals.govtSchemes[idx] }
                                }
                            )
                            Text(
                                text = if (isHindi) selectedScheme.descHi else selectedScheme.descEn,
                                fontSize = 12.sp,
                                color = p.textSecondary
                            )
                        }
                    }

                    // Step 3: Input + Search Button
                    val hint = when (activeCat) {
                        SearchCat.LAND -> if (GeoRepository.isUttarPradesh(selectedState.nameEn)) {
                            when (upSearchMode) {
                                "gata" -> tr("गाटा संख्या (जैसे 551)", "Gata number (e.g. 551)")
                                "khata" -> tr("खाता संख्या (जैसे 00152)", "Khata number (e.g. 00152)")
                                else -> tr("खातेदार का नाम (हिंदी में)", "Owner name (in Hindi)")
                            }
                        } else tr("पोर्टल खोलने के लिए Search दबाएं", "Tap Search to open official portal")
                        SearchCat.EDU -> tr("रोल नंबर / नाम (कॉपी होकर पोर्टल खुलेगा)", "Roll No. / Name (copied on open)")
                        SearchCat.PIN_IFSC -> if (pinMode) tr("6-अंक PIN या शहर का नाम", "6-digit PIN or city name") else tr("IFSC कोड (जैसे SBIN0001234)", "IFSC code (e.g. SBIN0001234)")
                        SearchCat.WEATHER -> tr("शहर या ज़िला (जैसे Lucknow)", "City or district (e.g. Lucknow)")
                        SearchCat.COURT -> tr("CNR नंबर / वाद संख्या", "CNR number / Case number")
                        SearchCat.GOVT -> tr("आवेदन संख्या / SRN / मोबाइल", "Application No. / SRN / Mobile")
                    }

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp)
                    )

                    Button(
                        onClick = ::executeSearch,
                        enabled = !loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.accentText)
                    ) {
                        if (loading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = p.accentText, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = tr("खोजें", "Search"),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }

                    errorMsg?.let { err ->
                        Surface(
                            color = p.error.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, p.error.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = err,
                                color = p.error,
                                fontSize = 12.5.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp)
                            )
                        }
                    }
                }
            }

            // ----------- NATIVE RESULT CARDS -----------

            // PIN Results
            if (pinResults.isNotEmpty()) {
                Text(
                    text = tr("${pinResults.size} डाकघर मिले (Live API)", "${pinResults.size} Post Offices Found (Live API)"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.success
                )
                for (po in pinResults) {
                    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(po.name, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 15.sp)
                                GlassBadge(po.pincode, p.accent)
                            }
                            Text("${po.branchType} • ${po.deliveryStatus}", fontSize = 12.sp, color = p.textSecondary)
                            Text("${po.block}, ${po.district}, ${po.state}", fontSize = 13.sp, color = p.textPrimary)
                            Text("Division: ${po.division} • Region: ${po.region}", fontSize = 11.5.sp, color = p.textSecondary)
                        }
                    }
                }
            }

            // IFSC Result
            ifscResult?.let { b ->
                GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(b.bank, fontWeight = FontWeight.ExtraBold, color = p.accent, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { copyText(context, "IFSC", b.ifsc) }) {
                                Icon(Icons.Rounded.ContentCopy, null, tint = p.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text("${b.branch} (${b.ifsc})", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                        Text(b.address, fontSize = 12.5.sp, color = p.textSecondary)
                        Text("${b.city}, ${b.district}, ${b.state}", fontSize = 12.5.sp, color = p.textPrimary)
                        if (b.micr.isNotBlank()) Text("MICR: ${b.micr}", fontSize = 12.sp, color = p.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (b.upi) GlassBadge("UPI", p.success)
                            if (b.imps) GlassBadge("IMPS", p.success)
                            if (b.neft) GlassBadge("NEFT", p.accent)
                            if (b.rtgs) GlassBadge("RTGS", p.accent)
                        }
                    }
                }
            }

            // Native NCERT Chapters
            if (activeCat == SearchCat.EDU && selectedBoard.isNcert && ncertBook != null) {
                val book = ncertBook!!
                GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(book.title, fontWeight = FontWeight.ExtraBold, color = p.accent, fontSize = 15.sp)
                        Text("${book.classLabel} • ${book.subject} • ${book.bookCode}", fontSize = 12.sp, color = p.textSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = false,
                                onClick = { openInAppTab(context, book.prelimsPdfUrl) },
                                label = { Text("Prelims PDF", fontSize = 11.5.sp) }
                            )
                            for (ch in 1..book.endChapter) {
                                FilterChip(
                                    selected = false,
                                    onClick = { openInAppTab(context, book.chapterPdfUrl(ch)) },
                                    label = { Text("Ch $ch", fontSize = 11.5.sp) }
                                )
                            }
                        }
                    }
                }
            }

            // Native Mandi Rate Results
            if (activeCat == SearchCat.WEATHER && mandiMode && mandiResults.isNotEmpty()) {
                Text(
                    text = tr("${mandiResults.size} लाइव मंडी भाव (AGMARKNET)", "${mandiResults.size} Live Mandi Rates (AGMARKNET)"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.success
                )
                for (m in mandiResults) {
                    GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${m.commodity} (${m.variety})", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                GlassBadge("₹${m.modalPrice}/q", p.success)
                            }
                            Text("${m.market}, ${m.district} • ${m.arrivalDate}", fontSize = 11.5.sp, color = p.textSecondary)
                            Text("Min ₹${m.minPrice}  •  Max ₹${m.maxPrice}  •  Modal ₹${m.modalPrice}", fontSize = 12.sp, color = p.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Native eCourts Case Result
            if (activeCat == SearchCat.COURT && ecourtsResult != null) {
                val res = ecourtsResult!!
                GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("eCourts केस विवरण (Live)", "eCourts Case Details (Live)"), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = p.accent)
                        if (res.pairs.isNotEmpty()) {
                            res.pairs.forEach { (k, v) ->
                                Text("$k: $v", fontSize = 12.5.sp, color = p.textPrimary)
                            }
                        } else {
                            Text(res.fullText, fontSize = 12.5.sp, color = p.textPrimary)
                        }
                    }
                }
            }

            // Weather Result
            weatherReport?.let { w ->
                GlassShell(radius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(w.locationLabel, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 16.sp)
                                Text(WeatherApi.weatherDescription(w.currentCode, isHindi), fontSize = 12.5.sp, color = p.textSecondary)
                            }
                            Text("${w.currentTemp}°C", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
                        }
                        Text(tr("हवा की गति: ${w.windSpeed} km/h", "Wind: ${w.windSpeed} km/h"), fontSize = 12.sp, color = p.textSecondary)
                        HorizontalDivider(color = p.border)
                        for (d in w.daily) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(d.date, fontSize = 12.5.sp, color = p.textPrimary, modifier = Modifier.weight(1f))
                                Text("🌧 ${d.rainChance}%", fontSize = 12.sp, color = p.accent)
                                Spacer(Modifier.width(12.dp))
                                Text("${d.minTemp}° / ${d.maxTemp}°", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                            }
                        }
                    }
                }
            }

            // UP Native Bhulekh Search Results
            if (upRows.isNotEmpty()) {
                Text(
                    text = tr("${upRows.size} रिकॉर्ड मिले — खतौनी देखने के लिए टैप करें", "${upRows.size} Records Found — Tap to view Khatauni"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.success
                )
                for (r in upRows) {
                    GlassTile(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val v = upVillage ?: return@GlassTile
                            loading = true
                            scope.launch {
                                try {
                                    upRor = UpBhulekhNativeApi.rorDetail(
                                        upDistrict.code, upTehsil?.code.orEmpty(), v.code, r.khata, r.uniqueCode
                                    )
                                } catch (e: Exception) {
                                    errorMsg = e.message
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    ) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(r.name.ifBlank { tr("खाता ${r.khata}", "Khata ${r.khata}") }, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.5.sp)
                                GlassBadge("${tr("गाटा", "Gata")} ${r.khasra}", p.accent)
                            }
                            if (r.father.isNotBlank()) Text("${tr("पिता/पति", "Father/Spouse")}: ${r.father}", fontSize = 12.sp, color = p.textSecondary)
                            Text("${tr("खाता", "Khata")}: ${r.khata} • ${tr("क्षेत्रफल", "Area")}: ${r.area} हे०", fontSize = 12.sp, color = p.textPrimary)
                        }
                    }
                }
            }

            // Native UP Khatauni RoR Card
            upRor?.let { ror ->
                GlassShell(radius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("उद्धरण खतौनी — खाता ${ror.khata}", "Khatauni — Khata ${ror.khata}"), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = p.accent)
                        if (ror.landTypes.isNotEmpty()) Text("${tr("श्रेणी", "Category")}: ${ror.landTypes.joinToString("; ")}", fontSize = 12.sp, color = p.textSecondary)
                        Text("${tr("यूनीक कोड", "Unique Code")}: ${ror.uniqueCode}  •  ${tr("भू-राजस्व", "Revenue")}: ${ror.revenue.ifBlank { "-" }}", fontSize = 12.sp, color = p.textPrimary)
                        HorizontalDivider(color = p.border)
                        Text(tr("गाटा / क्षेत्रफल", "Plots / Area"), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                        ror.khasras.forEach { Text("• $it", fontSize = 12.5.sp, color = p.textPrimary) }
                        if (ror.owners.isNotEmpty()) {
                            Text(tr("खातेदार विवरण", "Owners"), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                            ror.owners.forEach { Text(it, fontSize = 12.sp, color = p.textPrimary) }
                        }
                        if (ror.orders.isNotEmpty()) {
                            Text(tr("आदेश / वरासत", "Orders"), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                            ror.orders.forEach { Text("• $it", fontSize = 12.sp, color = p.textSecondary) }
                        }
                        if (ror.remarks.isNotEmpty()) {
                            Text(tr("अभ्युक्ति", "Remarks"), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.textPrimary)
                            ror.remarks.forEach { Text("• $it", fontSize = 12.sp, color = p.textSecondary) }
                        }
                    }
                }
            }

            // Bottom Quick Native Tools Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassTile(modifier = Modifier.weight(1f), onClick = { showConverter = true }) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.Calculate, null, tint = p.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("भूमि कैलकुलेटर", "Land Converter"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                    }
                }
                GlassTile(modifier = Modifier.weight(1f), onClick = { showInfo = true }) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.Info, null, tint = p.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("स्रोत व अस्वीकरण", "Sources & Disclaimer"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    // Searchable Picker Dialog
    pickerTitle?.let { title ->
        SearchablePickerDialog(
            title = title,
            items = pickerItems,
            isHindi = isHindi,
            onDismiss = { pickerTitle = null },
            onSelect = { idx ->
                onPickerSelect(idx)
                pickerTitle = null
            }
        )
    }

    if (showConverter) {
        LandConverterDialog(isHindi = isHindi, onDismiss = { showConverter = false })
    }
    if (showInfo) {
        SourcesDisclaimerDialog(isHindi = isHindi, onDismiss = { showInfo = false })
    }
}

@Composable
private fun PickerBox(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val p = LocalGlass.current
    GlassTile(modifier = modifier, radius = 14.dp, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, fontSize = 10.5.sp, color = p.textSecondary, maxLines = 1)
                Text(
                    value.ifBlank { "-" },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = p.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SearchablePickerDialog(
    title: String,
    items: List<String>,
    isHindi: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    val p = LocalGlass.current
    var filter by remember { mutableStateOf("") }
    val indexed = remember(items, filter) {
        items.mapIndexedNotNull { i, s ->
            if (filter.isBlank() || s.contains(filter, ignoreCase = true)) i to s else null
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        GlassShell(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.textPrimary)
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (isHindi) "खोजें..." else "Filter...") },
                    shape = RoundedCornerShape(12.dp)
                )
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(indexed) { (origIdx, label) ->
                        Text(
                            text = label,
                            color = p.textPrimary,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(origIdx) }
                                .padding(vertical = 11.dp, horizontal = 4.dp)
                        )
                        HorizontalDivider(color = p.border.copy(alpha = 0.4f))
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(if (isHindi) "बंद करें" else "Close")
                }
            }
        }
    }
}

@Composable
private fun LandConverterDialog(isHindi: Boolean, onDismiss: () -> Unit) {
    val p = LocalGlass.current
    var raw by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf(LandUnit.HECTARE) }
    val value = raw.toDoubleOrNull() ?: 0.0
    Dialog(onDismissRequest = onDismiss) {
        GlassShell(modifier = Modifier.fillMaxWidth().heightIn(max = 540.dp)) {
            Column(
                Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (isHindi) "ऑल-इंडिया भूमि इकाई कन्वर्टर" else "All-India Land Unit Converter",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = p.accent
                )
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it },
                    label = { Text(if (isHindi) "मान (${unit.labelHi})" else "Value (${unit.labelEn})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(LandUnit.HECTARE, LandUnit.ACRE, LandUnit.UP_BIGHA, LandUnit.GUNTHA).forEach { u ->
                        FilterChip(
                            selected = unit == u,
                            onClick = { unit = u },
                            label = { Text(if (isHindi) u.labelHi.split(" ").first() else u.labelEn.split(" ").first(), fontSize = 11.sp) }
                        )
                    }
                }
                HorizontalDivider(color = p.border)
                LandUnitConverter.convertAll(value, unit).forEach { (u, v) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isHindi) u.labelHi else u.labelEn, fontSize = 12.5.sp, color = p.textSecondary)
                        Text(String.format(Locale.US, "%.4f", v), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(if (isHindi) "बंद करें" else "Close")
                }
            }
        }
    }
}

@Composable
private fun SourcesDisclaimerDialog(isHindi: Boolean, onDismiss: () -> Unit) {
    val p = LocalGlass.current
    Dialog(onDismissRequest = onDismiss) {
        GlassShell(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            Column(
                Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (isHindi) "अस्वीकरण व आधिकारिक डेटा स्रोत" else "Disclaimer & Official Data Sources",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = p.accent
                )
                Text(
                    if (isHindi)
                        "Bharat Info Hub एक अनौपचारिक सूचना ऐप है। यह भारत सरकार या किसी भी राज्य सरकार से संबद्ध या समर्थित नहीं है।"
                    else
                        "Bharat Info Hub is an unofficial informational app and is NOT affiliated with or endorsed by the Government of India or any State Government.",
                    fontSize = 12.5.sp,
                    color = p.textPrimary
                )
                HorizontalDivider(color = p.border)
                Text(
                    if (isHindi) "आधिकारिक डेटा स्रोत:" else "Official Data Sources:",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = p.textPrimary
                )
                StatePortals.officialDataSources.forEach { src ->
                    Text("• $src", fontSize = 11.5.sp, color = p.textSecondary)
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(if (isHindi) "बंद करें" else "Close")
                }
            }
        }
    }
}
