package com.bharatinfohub.app.ui.dialogs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Matrix as UiMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.Base64Codec
import com.bharatinfohub.app.data.NakshaPlace
import com.bharatinfohub.app.data.UpBhunakshaApi
import com.bharatinfohub.app.ui.components.ErrorBanner
import com.bharatinfohub.app.ui.components.PickerBox
import com.bharatinfohub.app.ui.theme.GlassShell
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Native in-app UP Bhunaksha viewer dialog (zero external redirect, no captcha). */
@Composable
fun UpBhunakshaDialog(
    initialPlot: String = "",
    onDismiss: () -> Unit,
    prefillDistrict: String? = null,
    prefillTehsil: String? = null,
    prefillVillage: String? = null
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    val scope = rememberCoroutineScope()
    val session = remember { UpBhunakshaApi.Session() }

    var districts by remember { mutableStateOf<List<NakshaPlace>>(emptyList()) }
    var tehsils by remember { mutableStateOf<List<NakshaPlace>>(emptyList()) }
    var villages by remember { mutableStateOf<List<NakshaPlace>>(emptyList()) }

    var selDist by remember { mutableStateOf<NakshaPlace?>(null) }
    var selTeh by remember { mutableStateOf<NakshaPlace?>(null) }
    var selVil by remember { mutableStateOf<NakshaPlace?>(null) }
    var plotNo by remember { mutableStateOf(initialPlot) }

    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var plotInfoParsed by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var plotBmp by remember { mutableStateOf<Bitmap?>(null) }
    var picker by remember { mutableStateOf<PickerRequest?>(null) }
    var plotFetchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Pinch-to-zoom state for plot image
    var imgScale by remember { mutableFloatStateOf(1f) }
    var imgOffsetX by remember { mutableFloatStateOf(0f) }
    var imgOffsetY by remember { mutableFloatStateOf(0f) }

    fun loadDistricts() {
        scope.launch {
            loading = true; error = null
            try {
                districts = session.levelValues(1, "")
            } catch (e: Exception) {
                error = e.message ?: res.getString(R.string.naksha_error)
            } finally {
                loading = false
            }
        }
    }

    // Auto-prefill from UP Bhulekh state when opening from Land Records
    LaunchedEffect(Unit) {
        loadDistricts()
        // Try to prefill if district/tehsil/village provided
        if (prefillDistrict != null) {
            val dist = districts.find { it.name == prefillDistrict || it.nameEn == prefillDistrict }
            if (dist != null) {
                selDist = dist
                loadTehsils(dist)
            }
        }
    }

    fun loadTehsils(d: NakshaPlace) {
        selDist = d; selTeh = null; selVil = null
        tehsils = emptyList(); villages = emptyList(); plotInfoParsed = emptyList(); plotBmp?.recycle(); plotBmp = null
        scope.launch {
            loading = true; error = null
            try {
                tehsils = session.levelValues(2, d.code)
            } catch (e: Exception) {
                error = e.message ?: res.getString(R.string.naksha_error)
            } finally {
                loading = false
            }
        }
    }

    fun loadVillages(t: NakshaPlace) {
        val d = selDist ?: return
        selTeh = t; selVil = null; villages = emptyList(); plotInfoParsed = emptyList(); plotBmp?.recycle(); plotBmp = null
        scope.launch {
            loading = true; error = null
            try {
                villages = session.levelValues(3, "${d.code},${t.code}")
            } catch (e: Exception) {
                error = e.message ?: res.getString(R.string.naksha_error)
            } finally {
                loading = false
            }
        }
    }

    fun fetchPlot() {
        val d = selDist ?: return
        val t = selTeh ?: return
        val v = selVil ?: return
        if (plotNo.isBlank()) return
        
        // Cancel any in-flight plot fetch job
        plotFetchJob?.cancel()
        
        val gisCode = "${d.code}${t.code}${v.code}"
        plotFetchJob = scope.launch {
            loading = true; error = null; plotInfoParsed = emptyList(); plotBmp?.recycle(); plotBmp = null
            try {
                val info = session.plotInfo(gisCode, plotNo)
                val b64 = runCatching { session.plotImageBase64(gisCode, plotNo) }.getOrNull()
                val bmp = if (!b64.isNullOrBlank()) {
                    withContext(Dispatchers.IO) {
                        val cleanB64 = b64.substringAfter("base64,", b64)
                        val bytes = runCatching { Base64.decode(cleanB64, Base64.DEFAULT) }.getOrNull()
                        if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
                    }
                } else null
                
                // Parse plotInfo JSON into clean key/value rows
                val parsed = parsePlotInfo(info)
                
                plotInfoParsed = parsed
                plotBmp = bmp
            } catch (e: Exception) {
                error = e.message ?: res.getString(R.string.naksha_error)
            } finally {
                loading = false
            }
        }
    }

    fun parsePlotInfo(jsonText: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        if (jsonText.isBlank()) return result
        try {
            val json = JSONObject(jsonText.trim())
            // Extract common fields
            val fields = listOf(
                "plotNumber" to res.getString(R.string.naksha_plot_number),
                "khasraNumber" to res.getString(R.string.naksha_khasra_number),
                "area" to res.getString(R.string.naksha_area),
                "ownerName" to res.getString(R.string.naksha_owner_name),
                "fatherName" to res.getString(R.string.naksha_father_name),
                "villageName" to res.getString(R.string.naksha_village_name),
                "tehsilName" to res.getString(R.string.naksha_tehsil_name),
                "districtName" to res.getString(R.string.naksha_district_name),
                "landType" to res.getString(R.string.naksha_land_type),
                "irrigationType" to res.getString(R.string.naksha_irrigation_type),
                "cropType" to res.getString(R.string.naksha_crop_type)
            )
            for ((key, label) in fields) {
                val value = json.optString(key).trim()
                if (value.isNotEmpty() && value != "null") {
                    result.add(label to value)
                }
            }
            // Add any other fields not in the predefined list
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (fields.none { it.first == key }) {
                    val value = json.optString(key).trim()
                    if (value.isNotEmpty() && value != "null") {
                        result.add(key to value)
                    }
                }
            }
        } catch (e: Exception) {
            // Fallback: show raw JSON if parsing fails
            result.add("Raw Data" to jsonText.take(500))
        }
        return result
    }

    // Clean up bitmap on dismiss
    LaunchedEffect(Unit) {
        onDispose {
            plotBmp?.recycle()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassShell(radius = 22.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(res.getString(R.string.naksha_title), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = p.accent)
                PickerBox(
                    label = res.getString(R.string.label_district),
                    value = selDist?.name ?: res.getString(R.string.label_select),
                    enabled = districts.isNotEmpty(),
                    onClick = {
                        picker = PickerRequest(
                            title = res.getString(R.string.picker_district),
                            items = districts.map { if (it.nameEn.isNotBlank()) "${it.name} (${it.nameEn})" else it.name },
                            onSelect = { idx -> loadTehsils(districts[idx]) }
                        )
                    }
                )
                PickerBox(
                    label = res.getString(R.string.label_tehsil),
                    value = selTeh?.name ?: res.getString(R.string.label_select),
                    enabled = tehsils.isNotEmpty(),
                    onClick = {
                        picker = PickerRequest(
                            title = res.getString(R.string.picker_tehsil),
                            items = tehsils.map { if (it.nameEn.isNotBlank()) "${it.name} (${it.nameEn})" else it.name },
                            onSelect = { idx -> loadVillages(tehsils[idx]) }
                        )
                    }
                )
                PickerBox(
                    label = res.getString(R.string.label_village),
                    value = selVil?.name ?: res.getString(R.string.label_select),
                    enabled = villages.isNotEmpty(),
                    onClick = {
                        picker = PickerRequest(
                            title = res.getString(R.string.picker_village),
                            items = villages.map { if (it.nameEn.isNotBlank()) "${it.name} (${it.nameEn})" else it.name },
                            onSelect = { idx -> selVil = villages[idx] }
                        )
                    }
                )
                OutlinedTextField(
                    value = plotNo,
                    onValueChange = { plotNo = it },
                    label = { Text(res.getString(R.string.hint_gata)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                Button(
                    onClick = { fetchPlot() },
                    enabled = selVil != null && plotNo.isNotBlank() && !loading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accentText)
                    } else {
                        Text(res.getString(R.string.naksha_fetch_btn))
                    }
                }
                error?.let { ErrorBanner(it, onRetry = { if (districts.isEmpty()) loadDistricts() else fetchPlot() }) }
                
                // Plot info as clean key/value rows
                plotInfoParsed.ifNotEmpty { info ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        info.forEach { (label, value) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = p.textPrimary)
                                Text(value, fontSize = 12.sp, color = p.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                
                // Plot image with pinch-to-zoom
                plotBmp?.let { bmp ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (imgScale * zoom).coerceIn(1f, 4f)
                                    imgScale = nextScale
                                    if (nextScale > 1f) {
                                        val bound = 800f * (nextScale - 1f)
                                        imgOffsetX = (imgOffsetX + pan.x).coerceIn(-bound, bound)
                                        imgOffsetY = (imgOffsetY + pan.y).coerceIn(-bound, bound)
                                    } else {
                                        imgOffsetX = 0f
                                        imgOffsetY = 0f
                                    }
                                }
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = res.getString(R.string.naksha_title),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = imgScale
                                    scaleY = imgScale
                                    translationX = imgOffsetX
                                    translationY = imgOffsetY
                                }
                        )
                        if (imgScale > 1.05f) {
                            TextButton(
                                onClick = { imgScale = 1f; imgOffsetX = 0f; imgOffsetY = 0f },
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Text(res.getString(R.string.pdf_reset_zoom))
                            }
                        }
                    }
                }
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(res.getString(R.string.btn_close)) }
                }
            }
        }
    }

    picker?.let { req ->
        SearchablePickerDialog(request = req, onDismiss = { picker = null })
    }
}