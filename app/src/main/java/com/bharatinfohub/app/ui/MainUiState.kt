package com.bharatinfohub.app.ui

import com.bharatinfohub.app.data.AndamanOption
import com.bharatinfohub.app.data.AndamanRorResult
import com.bharatinfohub.app.data.AndamanSearchMode
import com.bharatinfohub.app.data.AssamOption
import com.bharatinfohub.app.data.AssamJamabandiResult
import com.bharatinfohub.app.data.AssamSearchMode
import com.bharatinfohub.app.data.OdishaOption
import com.bharatinfohub.app.data.OdishaRorResult
import com.bharatinfohub.app.data.OdishaSearchMode
import com.bharatinfohub.app.data.PunjabJamabandiResult
import com.bharatinfohub.app.data.PunjabOption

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
import com.bharatinfohub.app.data.EciVoterRecord
import com.bharatinfohub.app.data.EciVoterState
import com.bharatinfohub.app.data.EcourtsResult
import com.bharatinfohub.app.data.EducationBoard
import com.bharatinfohub.app.data.FavoriteEntry
import com.bharatinfohub.app.data.GovtScheme
import com.bharatinfohub.app.data.IfscDetails
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.MandiErrorKind
import com.bharatinfohub.app.data.MandiRow
import com.bharatinfohub.app.data.NcertBookItem
import com.bharatinfohub.app.data.OfflineBankInfo
import com.bharatinfohub.app.data.OfflineSchemesBoards
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.StateEntry
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.ThemeMode
import com.bharatinfohub.app.data.UpDistrict
import com.bharatinfohub.app.data.UpOwner
import com.bharatinfohub.app.data.UpRecordRow
import com.bharatinfohub.app.data.UpRorSummary
import com.bharatinfohub.app.data.UpTehsil
import com.bharatinfohub.app.data.UpVaadApi
import com.bharatinfohub.app.data.UpVillage
import com.bharatinfohub.app.data.VaadDetail
import com.bharatinfohub.app.data.VaadOption
import com.bharatinfohub.app.data.VaadResult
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
    GOVT(R.string.cat_govt, R.string.badge_offline_guide, Icons.Rounded.AccountBalance, true)
}

enum class PinSubMode { PIN_CODE, AREA_NAME, IFSC }
enum class UpSearchMode(val apiMode: String) { GATA("gata"), KHATA("khata"), NAME("name") }
enum class WeatherSubMode { WEATHER, MANDI }
enum class CourtSubMode { ECOURTS_CNR, UP_VAAD }

sealed interface ActiveOverlay {
    data class Portal(
        val url: String,
        val title: String,
        val copyLabel: String? = null,
        val copyValue: String? = null
    ) : ActiveOverlay

    data class PdfViewer(
        val source: String,
        val title: String
    ) : ActiveOverlay

    data class Bhunaksha(val initialPlot: String = "") : ActiveOverlay
}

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
    val resultSourceLabel: String = "",
    val error: UiError? = null,
    val recentSearches: List<String> = emptyList(),
    val favorites: List<FavoriteEntry> = emptyList(),

    // Offline DB extraction & bundled datasets
    val pincodeDbExtracting: Boolean = false,
    val pincodeDbProgress: Float = 0f,
    val pincodeDbReady: Boolean = false,
    val offlineGuides: OfflineSchemesBoards? = null,
    val offlineBanks: List<OfflineBankInfo> = emptyList(),

    // Shared location
    val selectedState: StateEntry? = null,
    val selectedDistrict: String = "",

    // UP Native Land Records (PublicBhuApi encrypted)
    val upDistrict: UpDistrict? = null,
    val upTehsils: List<UpTehsil> = emptyList(),
    val upTehsil: UpTehsil? = null,
    val upTehsilsLoading: Boolean = false,
    val upTehsilsError: String? = null,
    val upTehsilsAttempt: Int = 0,
    val upTehsilsMaxAttempts: Int = 4,
    val upVillages: List<UpVillage> = emptyList(),
    val upVillage: UpVillage? = null,
    val upVillagesLoading: Boolean = false,
    val upVillagesError: String? = null,
    val upVillagesAttempt: Int = 0,
    val upVillagesMaxAttempts: Int = 4,
    val upSearchMode: UpSearchMode = UpSearchMode.GATA,
    val upRows: List<UpRecordRow> = emptyList(),
    val upOwnerMatches: List<UpOwner> = emptyList(),
    val upSelectedOwner: UpOwner? = null,
    val upRor: UpRorSummary? = null,
    val rorLoading: Boolean = false,

    // Andaman & Nicobar Native Land Records (Dweep Bhoomi Form-F, CAPTCHA-free)
    val andamanSearchMode: AndamanSearchMode = AndamanSearchMode.SURVEY,
    val andamanDistricts: List<AndamanOption> = emptyList(),
    val andamanDistrict: AndamanOption? = null,
    val andamanTehsils: List<AndamanOption> = emptyList(),
    val andamanTehsil: AndamanOption? = null,
    val andamanVillages: List<AndamanOption> = emptyList(),
    val andamanVillage: AndamanOption? = null,
    val andamanSurveys: List<AndamanOption> = emptyList(),
    val andamanSurvey: AndamanOption? = null,
    val andamanSubdivs: List<AndamanOption> = emptyList(),
    val andamanSubdiv: AndamanOption? = null,
    val andamanComputerNos: List<AndamanOption> = emptyList(),
    val andamanComputerNo: AndamanOption? = null,
    val andamanHoldings: List<AndamanOption> = emptyList(),
    val andamanHolding: AndamanOption? = null,
    val andamanLoading: Boolean = false,
    val andamanError: String? = null,
    val andamanRor: AndamanRorResult? = null,

    // Assam Native Land Records (Dharitree / ILRMS Jamabandi, user-entered CAPTCHA)
    val assamSearchMode: AssamSearchMode = AssamSearchMode.PATTA,
    val assamDistricts: List<AssamOption> = emptyList(),
    val assamDistrict: AssamOption? = null,
    val assamSubdivisions: List<AssamOption> = emptyList(),
    val assamSubdivision: AssamOption? = null,
    val assamCircles: List<AssamOption> = emptyList(),
    val assamCircle: AssamOption? = null,
    val assamMouzas: List<AssamOption> = emptyList(),
    val assamMouza: AssamOption? = null,
    val assamLots: List<AssamOption> = emptyList(),
    val assamLot: AssamOption? = null,
    val assamVillages: List<AssamOption> = emptyList(),
    val assamVillage: AssamOption? = null,
    val assamPattaTypes: List<AssamOption> = emptyList(),
    val assamPattaType: AssamOption? = null,
    val assamPattaNumbers: List<AssamOption> = emptyList(),
    val assamPattaNumber: AssamOption? = null,
    val assamDagNumbers: List<AssamOption> = emptyList(),
    val assamDagNumber: AssamOption? = null,
    val assamCaptchaBitmap: Bitmap? = null,
    val assamCaptchaBusy: Boolean = false,
    val assamCaptchaInput: String = "",
    val assamLoading: Boolean = false,
    val assamError: String? = null,
    val assamJamabandi: AssamJamabandiResult? = null,

    // Odisha Native Land Records (Bhulekh Form 39-A, CAPTCHA-free)
    val odishaSearchMode: OdishaSearchMode = OdishaSearchMode.KHATIYAN,
    val odishaDistricts: List<OdishaOption> = emptyList(),
    val odishaDistrict: OdishaOption? = null,
    val odishaTahasils: List<OdishaOption> = emptyList(),
    val odishaTahasil: OdishaOption? = null,
    val odishaVillages: List<OdishaOption> = emptyList(),
    val odishaVillage: OdishaOption? = null,
    val odishaRiCircles: List<OdishaOption> = emptyList(),
    val odishaRiCircle: OdishaOption? = null,
    val odishaRecords: List<OdishaOption> = emptyList(),
    val odishaRecord: OdishaOption? = null,
    val odishaLoading: Boolean = false,
    val odishaError: String? = null,
    val odishaRor: OdishaRorResult? = null,

    // Punjab Native Land Records (PLRS Jamabandi, user-entered CAPTCHA)
    val punjabDistricts: List<PunjabOption> = emptyList(),
    val punjabDistrict: PunjabOption? = null,
    val punjabTehsils: List<PunjabOption> = emptyList(),
    val punjabTehsil: PunjabOption? = null,
    val punjabVillages: List<PunjabOption> = emptyList(),
    val punjabVillage: PunjabOption? = null,
    val punjabYears: List<PunjabOption> = emptyList(),
    val punjabYear: PunjabOption? = null,
    val punjabKhasras: List<PunjabOption> = emptyList(),
    val punjabKhasra: PunjabOption? = null,
    val punjabCaptchaBitmap: Bitmap? = null,
    val punjabCaptchaBusy: Boolean = false,
    val punjabCaptchaInput: String = "",
    val punjabLoading: Boolean = false,
    val punjabError: String? = null,
    val punjabJamabandi: PunjabJamabandiResult? = null,


    // Non-UP Block/Village pickers (Offline Pincode DB first)
    val nonUpLocalities: List<PostOfficeItem> = emptyList(),
    val nonUpBlocks: List<String> = emptyList(),
    val nonUpBlock: String? = null,
    val nonUpVillage: PostOfficeItem? = null,
    val nonUpLocLoading: Boolean = false,
    val nonUpMatchScope: LocalityMatchScope = LocalityMatchScope.NONE,
    val nonUpError: String? = null,
    val nonUpLocGeneration: Int = 0,

    // Edu & Offline+Live NCERT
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
    val mandiAliasUsed: String? = null,

    // Court: eCourts CNR + Native UP RCCMS/Vaad
    val courtSubMode: CourtSubMode = CourtSubMode.ECOURTS_CNR,
    val ecourtsCaptchaBitmap: Bitmap? = null,
    val ecourtsCaptchaInput: String = "",
    val ecourtsCaptchaBusy: Boolean = false,
    val ecourtsCaptchaDecodeError: Boolean = false,
    val ecourtsResult: EcourtsResult? = null,

    val vaadMode: Int = UpVaadApi.MODE_CASE,
    val vaadLoading: Boolean = false,
    val vaadError: String? = null,
    val vaadResult: VaadResult? = null,
    val vaadDetail: VaadDetail? = null,
    val vaadDistricts: List<VaadOption> = emptyList(),
    val vaadTehsils: List<VaadOption> = emptyList(),
    val vaadParganas: List<VaadOption> = emptyList(),
    val vaadVillages: List<VaadOption> = emptyList(),
    val vaadDistrict: VaadOption? = null,
    val vaadTehsil: VaadOption? = null,
    val vaadPargana: VaadOption? = null,
    val vaadVillage: VaadOption? = null,
    val vaadPartyLevel: String = "3",
    val vaadPetType: String = "P",
    val vaadMandals: List<VaadOption> = emptyList(),
    val vaadCourts: List<VaadOption> = emptyList(),
    val vaadYears: List<VaadOption> = emptyList(),
    val vaadMandal: VaadOption? = null,
    val vaadCourt: VaadOption? = null,
    val vaadYear: VaadOption = VaadOption("0", "All Years"),

    // Govt Schemes
    val selectedScheme: GovtScheme = StatePortals.govtSchemes.first(),

    // Native ECI Voter / EPIC Electoral Roll Search
    val voterStates: List<EciVoterState> = emptyList(),
    val voterState: EciVoterState? = null,
    val voterStatesLoading: Boolean = false,
    val voterCaptchaId: String = "",
    val voterCaptchaBitmap: Bitmap? = null,
    val voterCaptchaInput: String = "",
    val voterCaptchaBusy: Boolean = false,
    val voterCaptchaError: String? = null,
    val voterResults: List<EciVoterRecord> = emptyList(),
    val voterSearched: Boolean = false,

    // In-app overlays & dialogs (replaces external browser redirects!)
    val activeOverlay: ActiveOverlay? = null,
    val showConverter: Boolean = false,
    val converterInitialValue: String = "1",
    val showInfo: Boolean = false
)
