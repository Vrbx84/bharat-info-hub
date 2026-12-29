package com.bharatinfohub.app.ui

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.LocalPostOffice
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.EcourtsResult
import com.bharatinfohub.app.data.EducationBoard
import com.bharatinfohub.app.data.FavoriteEntry
import com.bharatinfohub.app.data.GovtScheme
import com.bharatinfohub.app.data.IfscDetails
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.MandiErrorKind
import com.bharatinfohub.app.data.MandiRow
import com.bharatinfohub.app.data.NcertBookItem
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.StateEntry
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.ThemeMode
import com.bharatinfohub.app.data.UpDistrict
import com.bharatinfohub.app.data.UpRecordRow
import com.bharatinfohub.app.data.UpRorSummary
import com.bharatinfohub.app.data.UpTehsil
import com.bharatinfohub.app.data.UpVillage
import com.bharatinfohub.app.data.WeatherReport

enum class SearchCat(
    @StringRes val labelRes: Int,
    @StringRes val badgeRes: Int,
    val icon: ImageVector,
    val isNative: Boolean
) {
    LAND(R.string.cat_land, R.string.badge_land, Icons.Rounded.Landscape, true),
    EDU(R.string.cat_edu, R.string.badge_edu, Icons.Rounded.School, true),
    PIN_IFSC(R.string.cat_pin_ifsc, R.string.badge_live_api, Icons.Rounded.LocalPostOffice, true),
    WEATHER(R.string.cat_weather, R.string.badge_live_api, Icons.Rounded.WbSunny, true),
    COURT(R.string.cat_court, R.string.badge_court, Icons.Rounded.Gavel, true),
    GOVT(R.string.cat_govt, R.string.badge_portals, Icons.Rounded.AccountBalance, false)
}

enum class PinSubMode { PIN_CODE, AREA_NAME, IFSC }
enum class UpSearchMode(val apiMode: String) { GATA("gata"), KHATA("khata"), NAME("name") }
enum class WeatherSubMode { WEATHER, MANDI }

sealed interface UiError {
    data class Text(val message: String) : UiError
    data class Res(@StringRes val resId: Int, val argInt: Int? = null, val argStr: String? = null) : UiError
    data class Mandi(val kind: MandiErrorKind, val httpCode: Int) : UiError
}

data class MainUiState(
    val statesLoaded: Boolean = false,
    val states: List<StateEntry> = emptyList(),
    val isHindi: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isOnline: Boolean = true,
    val activeCat: SearchCat = SearchCat.LAND,
    val query: String = "",
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val resultFromCache: Boolean = false,
    val error: UiError? = null,
    val recentSearches: List<String> = emptyList(),
    val favorites: List<FavoriteEntry> = emptyList(),

    // Shared location (UP district mapped cleanly from UpBhulekhNativeApi.districts)
    val selectedState: StateEntry? = null,
    val selectedDistrict: String = "",

    // UP Native Land Records
    val upDistrict: UpDistrict? = null,
    val upTehsils: List<UpTehsil> = emptyList(),
    val upTehsil: UpTehsil? = null,
    val upTehsilsLoading: Boolean = false,
    val upTehsilsError: String? = null,
    val upVillages: List<UpVillage> = emptyList(),
    val upVillage: UpVillage? = null,
    val upVillagesLoading: Boolean = false,
    val upVillagesError: String? = null,
    val upSearchMode: UpSearchMode = UpSearchMode.GATA,
    val upRows: List<UpRecordRow> = emptyList(),
    val upRor: UpRorSummary? = null,
    val rorLoading: Boolean = false,

    // Non-UP Block/Village pickers (India Post)
    val nonUpLocalities: List<PostOfficeItem> = emptyList(),
    val nonUpBlocks: List<String> = emptyList(),
    val nonUpBlock: String? = null,
    val nonUpVillage: PostOfficeItem? = null,
    val nonUpLocLoading: Boolean = false,
    val nonUpMatchScope: LocalityMatchScope = LocalityMatchScope.NONE,
    val nonUpError: String? = null,

    // Edu & Native NCERT
    val selectedBoard: EducationBoard = StatePortals.educationBoards.first(),
    val ncertCatalog: List<NcertBookItem> = emptyList(),
    val ncertClass: Int? = null,
    val ncertSubject: String? = null,
    val ncertBook: NcertBookItem? = null,
    val ncertLoading: Boolean = false,
    val ncertError: UiError? = null,

    // PIN / IFSC
    val pinSubMode: PinSubMode = PinSubMode.PIN_CODE,
    val pinResults: List<PostOfficeItem> = emptyList(),
    val ifscResult: IfscDetails? = null,

    // Weather & Mandi
    val weatherSubMode: WeatherSubMode = WeatherSubMode.WEATHER,
    val weatherReport: WeatherReport? = null,
    val mandiResults: List<MandiRow> = emptyList(),
    val mandiUsingSampleKey: Boolean = false,
    val mandiDistrictFallback: Boolean = false,

    // eCourts CNR
    val ecourtsCaptchaBitmap: Bitmap? = null,
    val ecourtsCaptchaInput: String = "",
    val ecourtsCaptchaBusy: Boolean = false,
    val ecourtsCaptchaDecodeError: Boolean = false,
    val ecourtsResult: EcourtsResult? = null,

    // Govt Schemes
    val selectedScheme: GovtScheme = StatePortals.govtSchemes.first(),

    // Dialog states
    val showConverter: Boolean = false,
    val converterInitialValue: String = "1",
    val showInfo: Boolean = false
)
