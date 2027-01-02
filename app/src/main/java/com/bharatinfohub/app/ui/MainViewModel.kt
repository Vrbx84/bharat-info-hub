package com.bharatinfohub.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.bharatinfohub.app.BharatInfoHubApp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.AndamanDweepBhoomiApi
import com.bharatinfohub.app.data.AndamanOption
import com.bharatinfohub.app.data.AndamanSearchMode
import com.bharatinfohub.app.data.AssamApiException
import com.bharatinfohub.app.data.AssamDharitreeApi
import com.bharatinfohub.app.data.AssamOption
import com.bharatinfohub.app.data.AssamSearchMode
import com.bharatinfohub.app.data.OdishaBhulekhApi
import com.bharatinfohub.app.data.OdishaOption
import com.bharatinfohub.app.data.OdishaSearchMode
import com.bharatinfohub.app.data.PunjabJamabandiApi
import com.bharatinfohub.app.data.PunjabOption
import com.bharatinfohub.app.data.EciVoterNativeApi
import com.bharatinfohub.app.data.EciVoterState
import com.bharatinfohub.app.data.EcourtsNativeApi
import com.bharatinfohub.app.data.EducationBoard
import com.bharatinfohub.app.data.EducationSearch
import com.bharatinfohub.app.data.FavoriteEntry
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.GovtScheme
import com.bharatinfohub.app.data.HindiMatcher
import com.bharatinfohub.app.data.IfscApi
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.MandiApiException
import com.bharatinfohub.app.data.MandiNativeApi
import com.bharatinfohub.app.data.NcertBookItem
import com.bharatinfohub.app.data.NcertNativeApi
import com.bharatinfohub.app.data.OfflineDataRepository
import com.bharatinfohub.app.data.OfflinePincodeDb
import com.bharatinfohub.app.data.OfflineGuideItem
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.SchemeSearch
import com.bharatinfohub.app.data.StateEntry
import com.bharatinfohub.app.data.StatePortals
import com.bharatinfohub.app.data.ThemeMode
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import com.bharatinfohub.app.data.UpDistrict
import com.bharatinfohub.app.data.UpOwner
import com.bharatinfohub.app.data.UpRecordRow
import com.bharatinfohub.app.data.UpRorSummary
import com.bharatinfohub.app.data.UpTehsil
import com.bharatinfohub.app.data.UpVaadApi
import com.bharatinfohub.app.data.UpVillage
import com.bharatinfohub.app.data.VaadOption
import com.bharatinfohub.app.data.WeatherApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val app = application as BharatInfoHubApp
    private val prefsStore = app.preferencesStore
    private val networkMonitor = app.networkMonitor
    private val ecourtsSession = EcourtsNativeApi.Session()
    private val vaadCaseSession = UpVaadApi.Session()
    private val vaadGataSession = UpVaadApi.Session()
    private val vaadPartySession = UpVaadApi.Session()

    private var searchJob: Job? = null
    private var rorJob: Job? = null
    private var upTehsilsJob: Job? = null
    private var upVillagesJob: Job? = null
    private var nonUpLocalitiesJob: Job? = null
    private var andamanJob: Job? = null
    private var assamJob: Job? = null
    private var odishaJob: Job? = null
    private var punjabJob: Job? = null
    private var ncertJob: Job? = null
    private var captchaJob: Job? = null
    private var voterStatesJob: Job? = null
    private var voterCaptchaJob: Job? = null
    private var vaadJob: Job? = null

    private val _uiState = MutableStateFlow(
        MainUiState(
            activeCat = savedStateHandle.get<String>(KEY_CAT)
                ?.let { runCatching { SearchCat.valueOf(it) }.getOrNull() }
                ?: SearchCat.LAND,
            pinSubMode = savedStateHandle.get<String>(KEY_PIN_MODE)
                ?.let { runCatching { PinSubMode.valueOf(it) }.getOrNull() }
                ?: PinSubMode.PIN_CODE,
            weatherSubMode = savedStateHandle.get<String>(KEY_WEATHER_MODE)
                ?.let { runCatching { WeatherSubMode.valueOf(it) }.getOrNull() }
                ?: WeatherSubMode.WEATHER,
            upSearchMode = savedStateHandle.get<String>(KEY_UP_MODE)
                ?.let { runCatching { UpSearchMode.valueOf(it) }.getOrNull() }
                ?: UpSearchMode.GATA,
            courtSubMode = savedStateHandle.get<String>(KEY_COURT_MODE)
                ?.let { runCatching { CourtSubMode.valueOf(it) }.getOrNull() }
                ?: CourtSubMode.ECOURTS_CNR,
            query = savedStateHandle.get<String>(KEY_QUERY).orEmpty(),
            isOnline = networkMonitor.isOnline.value,
            mandiUsingSampleKey = MandiNativeApi.isUsingSampleKey,
            pincodeDbReady = OfflinePincodeDb.isReady(app)
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
        // Extract bundled 154,787-row India Post SQLite DB once on IO with progress reporting
        viewModelScope.launch {
            val alreadyReady = OfflinePincodeDb.isReady(app)
            if (!alreadyReady) {
                _uiState.update { it.copy(pincodeDbExtracting = true, pincodeDbProgress = 0.02f) }
            }
            val ok = OfflinePincodeDb.ensureReady(app) { pct ->
                _uiState.update { it.copy(pincodeDbExtracting = pct < 1f, pincodeDbProgress = pct) }
            }
            _uiState.update {
                it.copy(
                    pincodeDbExtracting = false,
                    pincodeDbProgress = if (ok) 1f else 0f,
                    pincodeDbReady = ok
                )
            }
            // Refresh non-UP localities once DB finishes extracting if still empty
            val cur = _uiState.value
            val st = cur.selectedState
            if (ok && cur.activeCat == SearchCat.LAND && st != null &&
                !GeoRepository.hasNativeLandRecords(st.nameEn) && cur.nonUpLocalities.isEmpty()
            ) {
                loadNonUpLocalities()
            }
        }
        // Load bundled offline guides, banks directory, and instant NCERT catalog on IO
        viewModelScope.launch {
            val guides = runCatching { OfflineDataRepository.loadSchemesAndBoards(app) }.getOrNull()
            val banks = runCatching { OfflineDataRepository.loadBanks(app) }.getOrDefault(emptyList())
            val ncert = runCatching { OfflineDataRepository.loadBundledNcert(app) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    offlineGuides = guides,
                    offlineBanks = banks,
                    ncertCatalog = it.ncertCatalog.ifEmpty { ncert }
                )
            }
        }
        viewModelScope.launch {
            val prefs = prefsStore.preferencesFlow.first()
            val states = GeoRepository.loadAllAsync(app)
            val chosenState = states.firstOrNull { it.nameEn.equals(prefs.selectedStateEn, ignoreCase = true) }
                ?: states.firstOrNull { GeoRepository.isUttarPradesh(it.nameEn) }
                ?: states.first()
            val isUp = GeoRepository.isUttarPradesh(chosenState.nameEn)
            val chosenUpDist = if (isUp) {
                UpBhulekhNativeApi.findByName(prefs.selectedDistrict)
                    ?: UpBhulekhNativeApi.findByName("Pratapgarh")
                    ?: UpBhulekhNativeApi.districts.first()
            } else null
            val chosenDistrict = if (isUp && chosenUpDist != null) {
                chosenUpDist.en
            } else {
                GeoRepository.resolveDistrictName(chosenState, prefs.selectedDistrict)
            }
            _uiState.update {
                it.copy(
                    statesLoaded = true,
                    states = states,
                    isHindi = prefs.isHindi,
                    themeMode = prefs.themeMode,
                    selectedState = chosenState,
                    selectedDistrict = chosenDistrict,
                    upDistrict = chosenUpDist,
                    recentSearches = prefs.recentSearches,
                    favorites = prefs.favorites
                )
            }
            if (_uiState.value.activeCat == SearchCat.LAND) {
                dispatchLandLoader(chosenState, forceRefresh = false)
            }
        }
        viewModelScope.launch {
            prefsStore.preferencesFlow.collect { prefs ->
                _uiState.update {
                    it.copy(
                        isHindi = prefs.isHindi,
                        themeMode = prefs.themeMode,
                        recentSearches = prefs.recentSearches,
                        favorites = prefs.favorites
                    )
                }
            }
        }
    }

    // ---- Overlays (eliminates ALL external browser redirects!) ----
    fun openPortalInApp(url: String, title: String, copyLabel: String? = null, copyValue: String? = null) {
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.Portal(url, title, copyLabel, copyValue)) }
    }

    fun openPdfInApp(source: String, title: String) {
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.PdfViewer(source, title)) }
    }

    fun openBhunaksha(initialPlot: String = "") {
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.Bhunaksha(initialPlot)) }
    }

    fun closeOverlay() {
        _uiState.update { it.copy(activeOverlay = null) }
    }

    fun exportKhatauniPdf(ror: UpRorSummary) {
        val s = _uiState.value
        val distLabel = s.upDistrict?.let { if (s.isHindi) it.hi else it.en }.orEmpty()
        val tehLabel = s.upTehsil?.let { if (s.isHindi) it.hi else it.en }.orEmpty()
        val vilLabel = s.upVillage?.let { if (s.isHindi) it.hi else it.en }.orEmpty()
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    KhatauniPdfExporter.saveToAppPdfs(app, ror, distLabel, tehLabel, vilLabel, s.isHindi)
                }
                val title = if (s.isHindi) "खतौनी_${ror.khata}" else "Khatauni_${ror.khata}"
                openPdfInApp(file.absolutePath, title)
            } catch (e: Exception) {
                _uiState.update { it.copy(error = UiError.Text(e.message ?: "PDF export failed")) }
            }
        }
    }

    fun toggleLanguage() {
        val next = !_uiState.value.isHindi
        _uiState.update { it.copy(isHindi = next) }
        viewModelScope.launch { prefsStore.setHindi(next) }
    }

    fun cycleThemeMode() {
        val next = when (_uiState.value.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        _uiState.update { it.copy(themeMode = next) }
        viewModelScope.launch { prefsStore.setThemeMode(next) }
    }

    fun updateQuery(newValue: String) {
        savedStateHandle[KEY_QUERY] = newValue
        _uiState.update { cur ->
            val clearErr = cur.activeCat == SearchCat.GOVT && cur.error != null && (
                newValue.isBlank() ||
                    SchemeSearch.filterSchemes(
                        newValue,
                        StatePortals.govtSchemes,
                        cur.offlineGuides?.schemesById.orEmpty()
                    ).isNotEmpty()
                )
            cur.copy(query = newValue, error = if (clearErr) null else cur.error)
        }
    }

    fun applyRecentSearch(text: String) = updateQuery(text)

    fun clearRecentSearches() {
        viewModelScope.launch { prefsStore.clearRecentSearches() }
    }

    fun toggleFavorite(entry: FavoriteEntry) {
        viewModelScope.launch { prefsStore.toggleFavorite(entry) }
    }

    fun applyFavorite(entry: FavoriteEntry) {
        when (entry.type) {
            "PIN" -> {
                selectCategory(SearchCat.PIN_IFSC)
                selectPinSubMode(PinSubMode.PIN_CODE)
                updateQuery(entry.key.substringBefore("_"))
            }
            "IFSC" -> {
                selectCategory(SearchCat.PIN_IFSC)
                selectPinSubMode(PinSubMode.IFSC)
                updateQuery(entry.key)
            }
            "WEATHER" -> {
                selectCategory(SearchCat.WEATHER)
                selectWeatherSubMode(WeatherSubMode.WEATHER)
                updateQuery(entry.key.substringBefore(",").trim())
            }
        }
    }

    fun selectCategory(cat: SearchCat) {
        if (_uiState.value.activeCat == cat) return
        cancelSearchAndResults()
        savedStateHandle[KEY_CAT] = cat.name
        savedStateHandle[KEY_QUERY] = ""
        _uiState.update {
            it.copy(
                activeCat = cat,
                query = "",
                error = null,
                loading = false,
                isRefreshing = false,
                resultFromCache = false,
                resultSourceLabel = "",
                pinResults = emptyList(),
                ifscResult = null,
                weatherReport = null,
                mandiResults = emptyList(),
                mandiDistrictFallback = false,
                mandiAliasUsed = null,
                upRows = emptyList(),
                upOwnerMatches = emptyList(),
                upSelectedOwner = null,
                upRor = null,
                ecourtsResult = null,
                ecourtsCaptchaInput = "",
                voterResults = emptyList(),
                voterSearched = false,
                voterCaptchaInput = "",
                voterCaptchaError = null,
                vaadError = null,
                vaadResult = null
            )
        }
        val cur = _uiState.value
        when (cat) {
            SearchCat.LAND -> {
                val st = cur.selectedState ?: return
                dispatchLandLoader(st, forceRefresh = false, onlyIfEmpty = true)
            }
            SearchCat.EDU -> {
                if (cur.selectedBoard.isNcert && cur.ncertCatalog.isEmpty() && !cur.ncertLoading) {
                    loadNcertCatalog(forceRefresh = false)
                }
            }
            SearchCat.COURT -> {
                if (cur.courtSubMode == CourtSubMode.UP_VAAD) {
                    ensureVaadListsLoaded()
                } else if (cur.ecourtsCaptchaBitmap == null && !cur.ecourtsCaptchaBusy) {
                    loadEcourtsCaptcha()
                }
            }
            SearchCat.GOVT -> {
                if (cur.selectedScheme.id == "voter") {
                    ensureVoterReady()
                }
            }
            else -> Unit
        }
    }

    fun selectPinSubMode(mode: PinSubMode) {
        if (_uiState.value.pinSubMode == mode) return
        searchJob?.cancel()
        savedStateHandle[KEY_PIN_MODE] = mode.name
        savedStateHandle[KEY_QUERY] = ""
        _uiState.update {
            it.copy(
                pinSubMode = mode,
                query = "",
                error = null,
                loading = false,
                resultFromCache = false,
                resultSourceLabel = "",
                pinResults = emptyList(),
                ifscResult = null
            )
        }
    }

    fun selectWeatherSubMode(mode: WeatherSubMode) {
        if (_uiState.value.weatherSubMode == mode) return
        searchJob?.cancel()
        savedStateHandle[KEY_WEATHER_MODE] = mode.name
        savedStateHandle[KEY_QUERY] = ""
        _uiState.update {
            it.copy(
                weatherSubMode = mode,
                query = "",
                error = null,
                loading = false,
                resultFromCache = false,
                resultSourceLabel = "",
                weatherReport = null,
                mandiResults = emptyList(),
                mandiDistrictFallback = false,
                mandiAliasUsed = null
            )
        }
    }

    fun selectCourtSubMode(mode: CourtSubMode) {
        if (_uiState.value.courtSubMode == mode) return
        searchJob?.cancel()
        vaadJob?.cancel()
        savedStateHandle[KEY_COURT_MODE] = mode.name
        savedStateHandle[KEY_QUERY] = ""
        _uiState.update {
            it.copy(
                courtSubMode = mode,
                query = "",
                error = null,
                ecourtsResult = null,
                vaadError = null,
                vaadLoading = false,
                vaadDistricts = emptyList(),
                vaadTehsils = emptyList(),
                vaadParganas = emptyList(),
                vaadVillages = emptyList(),
                vaadMandals = emptyList(),
                vaadCourts = emptyList(),
                vaadYears = emptyList(),
                vaadDistrict = null,
                vaadTehsil = null,
                vaadPargana = null,
                vaadVillage = null,
                vaadMandal = null,
                vaadCourt = null,
                vaadYear = VaadOption("0", "All Years"),
                loading = false
            )
        }
        if (mode == CourtSubMode.UP_VAAD) {
            ensureVaadListsLoaded()
        } else if (_uiState.value.ecourtsCaptchaBitmap == null && !_uiState.value.ecourtsCaptchaBusy) {
            loadEcourtsCaptcha()
        }
    }

    fun selectUpSearchMode(mode: UpSearchMode) {
        if (_uiState.value.upSearchMode == mode) return
        searchJob?.cancel()
        rorJob?.cancel()
        savedStateHandle[KEY_UP_MODE] = mode.name
        savedStateHandle[KEY_QUERY] = ""
        _uiState.update {
            it.copy(
                upSearchMode = mode,
                query = "",
                error = null,
                loading = false,
                rorLoading = false,
                resultFromCache = false,
                upRows = emptyList(),
                upOwnerMatches = emptyList(),
                upSelectedOwner = null,
                upRor = null
            )
        }
    }

    private fun dispatchLandLoader(
        state: StateEntry,
        forceRefresh: Boolean = false,
        onlyIfEmpty: Boolean = false
    ) {
        val cur = _uiState.value
        val name = state.nameEn
        when {
            GeoRepository.isUttarPradesh(name) -> {
                UpBhulekhNativeApi.warmUp()
                if (!onlyIfEmpty || (cur.upTehsils.isEmpty() && !cur.upTehsilsLoading)) {
                    loadUpTehsils(forceRefresh = forceRefresh)
                }
            }
            GeoRepository.isAndaman(name) -> {
                if (!onlyIfEmpty || (cur.andamanDistricts.isEmpty() && !cur.andamanLoading)) {
                    loadAndamanDistricts()
                }
            }
            GeoRepository.isAssam(name) -> {
                if (!onlyIfEmpty || (cur.assamDistricts.isEmpty() && !cur.assamLoading)) {
                    loadAssamDistricts()
                }
            }
            GeoRepository.isOdisha(name) -> {
                if (!onlyIfEmpty || (cur.odishaDistricts.isEmpty() && !cur.odishaLoading)) {
                    loadOdishaDistricts()
                }
            }
            GeoRepository.isPunjab(name) -> {
                if (!onlyIfEmpty || (cur.punjabDistricts.isEmpty() && !cur.punjabLoading)) {
                    loadPunjabDistricts()
                }
            }
            else -> {
                if (!onlyIfEmpty || (cur.nonUpLocalities.isEmpty() && !cur.nonUpLocLoading)) {
                    loadNonUpLocalities(forceRefresh = forceRefresh)
                }
            }
        }
    }

    fun selectState(state: StateEntry) {
        cancelSearchAndResults()
        upTehsilsJob?.cancel()
        upVillagesJob?.cancel()
        nonUpLocalitiesJob?.cancel()
        andamanJob?.cancel()
        assamJob?.cancel()
        odishaJob?.cancel()
        punjabJob?.cancel()

        val isUp = GeoRepository.isUttarPradesh(state.nameEn)
        val upDist = if (isUp) {
            UpBhulekhNativeApi.findByName("Pratapgarh") ?: UpBhulekhNativeApi.districts.first()
        } else null
        val dist = if (isUp && upDist != null) upDist.en else state.districts.firstOrNull().orEmpty()

        _uiState.update {
            it.copy(
                selectedState = state,
                selectedDistrict = dist,
                upDistrict = upDist,
                upTehsils = emptyList(),
                upTehsil = null,
                upTehsilsError = null,
                upVillages = emptyList(),
                upVillage = null,
                upVillagesError = null,
                upRows = emptyList(),
                upOwnerMatches = emptyList(),
                upSelectedOwner = null,
                upRor = null,
                andamanRor = null,
                andamanError = null,
                assamJamabandi = null,
                assamError = null,
                odishaRor = null,
                odishaError = null,
                punjabJamabandi = null,
                punjabError = null,
                nonUpLocalities = emptyList(),
                nonUpBlocks = emptyList(),
                nonUpBlock = null,
                nonUpVillage = null,
                nonUpMatchScope = LocalityMatchScope.NONE,
                nonUpError = null,
                weatherReport = null,
                mandiResults = emptyList(),
                mandiDistrictFallback = false,
                mandiAliasUsed = null,
                error = null,
                resultFromCache = false
            )
        }
        viewModelScope.launch { prefsStore.setLocation(state.nameEn, dist) }
        if (_uiState.value.activeCat == SearchCat.LAND) {
            dispatchLandLoader(state, forceRefresh = false)
        }
    }

    fun selectDistrict(district: String) {
        val state = _uiState.value.selectedState ?: return
        cancelSearchAndResults()
        nonUpLocalitiesJob?.cancel()
        _uiState.update {
            it.copy(
                selectedDistrict = district,
                nonUpLocalities = emptyList(),
                nonUpBlocks = emptyList(),
                nonUpBlock = null,
                nonUpVillage = null,
                nonUpMatchScope = LocalityMatchScope.NONE,
                nonUpError = null,
                weatherReport = null,
                mandiResults = emptyList(),
                mandiDistrictFallback = false,
                mandiAliasUsed = null,
                error = null,
                resultFromCache = false
            )
        }
        viewModelScope.launch { prefsStore.setLocation(state.nameEn, district) }
        if (_uiState.value.activeCat == SearchCat.LAND && !GeoRepository.hasNativeLandRecords(state.nameEn)) {
            loadNonUpLocalities()
        }
    }

    fun selectUpDistrict(district: UpDistrict) {
        val state = _uiState.value.selectedState ?: return
        cancelSearchAndResults()
        upTehsilsJob?.cancel()
        upVillagesJob?.cancel()
        _uiState.update {
            it.copy(
                upDistrict = district,
                selectedDistrict = district.en,
                upTehsils = emptyList(),
                upTehsil = null,
                upTehsilsError = null,
                upVillages = emptyList(),
                upVillage = null,
                upVillagesError = null,
                upRows = emptyList(),
                upOwnerMatches = emptyList(),
                upSelectedOwner = null,
                upRor = null,
                error = null,
                resultFromCache = false
            )
        }
        viewModelScope.launch { prefsStore.setLocation(state.nameEn, district.en) }
        loadUpTehsils()
    }

    fun selectUpTehsil(tehsil: UpTehsil) {
        cancelSearchAndResults()
        upVillagesJob?.cancel()
        _uiState.update {
            it.copy(
                upTehsil = tehsil,
                upVillages = emptyList(),
                upVillage = null,
                upVillagesError = null,
                upRows = emptyList(),
                upOwnerMatches = emptyList(),
                upSelectedOwner = null,
                upRor = null,
                error = null
            )
        }
        loadUpVillages()
    }

    fun selectUpVillage(village: UpVillage) {
        searchJob?.cancel()
        rorJob?.cancel()
        _uiState.update {
            it.copy(
                upVillage = village,
                upRows = emptyList(),
                upOwnerMatches = emptyList(),
                upSelectedOwner = null,
                upRor = null,
                error = null
            )
        }
    }

    fun selectNonUpBlock(block: String) {
        val firstVillage = _uiState.value.nonUpLocalities.firstOrNull { PostalPinApi.groupLabel(it) == block }
        _uiState.update { it.copy(nonUpBlock = block, nonUpVillage = firstVillage) }
    }

    fun selectNonUpVillage(item: PostOfficeItem) {
        _uiState.update { it.copy(nonUpVillage = item) }
    }

    fun selectBoard(board: EducationBoard) {
        _uiState.update { it.copy(selectedBoard = board, error = null, ncertError = null) }
        if (board.isNcert && _uiState.value.ncertCatalog.isEmpty() && !_uiState.value.ncertLoading) {
            loadNcertCatalog(forceRefresh = false)
        }
    }

    fun selectNcertClass(classValue: Int) {
        _uiState.update { it.copy(ncertClass = classValue, ncertSubject = null, ncertBook = null) }
    }

    fun selectNcertSubject(subject: String) {
        _uiState.update { it.copy(ncertSubject = subject, ncertBook = null) }
    }

    fun selectNcertBook(book: NcertBookItem) {
        _uiState.update { it.copy(ncertBook = book) }
    }

    fun selectScheme(scheme: GovtScheme) {
        _uiState.update {
            it.copy(
                selectedScheme = scheme,
                error = null,
                voterResults = if (scheme.id == "voter") it.voterResults else emptyList(),
                voterSearched = if (scheme.id == "voter") it.voterSearched else false,
                voterCaptchaError = if (scheme.id == "voter") it.voterCaptchaError else null
            )
        }
        if (scheme.id == "voter") {
            ensureVoterReady()
        }
    }

    // ---- Native ECI Voter / EPIC Electoral Roll Search ----

    fun ensureVoterReady() {
        val s = _uiState.value
        if (s.voterStates.isEmpty() && !s.voterStatesLoading) {
            loadVoterStates(forceRefresh = false)
        }
        if (s.voterCaptchaBitmap == null && !s.voterCaptchaBusy) {
            refreshVoterCaptcha()
        }
    }

    fun selectVoterState(voterState: EciVoterState?) {
        _uiState.update {
            it.copy(
                voterState = voterState,
                voterResults = emptyList(),
                voterSearched = false,
                error = null
            )
        }
    }

    fun updateVoterCaptchaInput(value: String) {
        _uiState.update { it.copy(voterCaptchaInput = value) }
    }

    fun loadVoterStates(forceRefresh: Boolean = false) {
        voterStatesJob?.cancel()
        _uiState.update { it.copy(voterStatesLoading = true) }
        voterStatesJob = viewModelScope.launch {
            try {
                val list = EciVoterNativeApi.fetchStates(
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline
                )
                _uiState.update { it.copy(voterStates = list, voterStatesLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep "All India" usable even if states endpoint temporarily fails.
                _uiState.update { it.copy(voterStatesLoading = false) }
            }
        }
    }

    fun refreshVoterCaptcha() {
        voterCaptchaJob?.cancel()
        _uiState.update {
            it.copy(
                voterCaptchaBusy = true,
                voterCaptchaError = null,
                voterCaptchaInput = "",
                voterCaptchaId = ""
            )
        }
        voterCaptchaJob = viewModelScope.launch {
            try {
                val captcha = EciVoterNativeApi.fetchCaptcha()
                val bmp = decodeBitmapOnIo(captcha.imageBytes)
                if (bmp == null) {
                    _uiState.update {
                        it.copy(
                            voterCaptchaBusy = false,
                            voterCaptchaBitmap = null,
                            voterCaptchaId = "",
                            voterCaptchaError = app.getString(R.string.error_captcha_decode)
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            voterCaptchaBusy = false,
                            voterCaptchaBitmap = bmp,
                            voterCaptchaId = captcha.id,
                            voterCaptchaInput = "",
                            voterCaptchaError = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        voterCaptchaBusy = false,
                        voterCaptchaBitmap = null,
                        voterCaptchaId = "",
                        voterCaptchaError = e.message?.takeIf { m -> m.isNotBlank() }
                            ?: app.getString(R.string.error_voter_captcha_load)
                    )
                }
            }
        }
    }

    fun searchVoterByEpic() {
        val s = _uiState.value
        val epic = s.query.trim()
        if (s.voterCaptchaBitmap == null || s.voterCaptchaId.isBlank()) {
            refreshVoterCaptcha()
            return
        }
        if (!EciVoterNativeApi.isValidEpic(epic)) {
            _uiState.update { it.copy(error = UiError.Res(R.string.error_voter_invalid_epic)) }
            return
        }
        val captchaCode = s.voterCaptchaInput.trim()
        if (captchaCode.isEmpty()) {
            _uiState.update { it.copy(error = UiError.Res(R.string.error_enter_captcha)) }
            return
        }
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                loading = true,
                error = null,
                voterResults = emptyList(),
                voterSearched = false
            )
        }
        searchJob = viewModelScope.launch {
            try {
                val outcome = EciVoterNativeApi.searchByEpic(
                    rawEpic = epic,
                    stateCd = s.voterState?.stateCd,
                    captchaId = s.voterCaptchaId,
                    captchaInput = captchaCode
                )
                if (outcome.errorMessage != null) {
                    _uiState.update {
                        it.copy(
                            loading = false,
                            voterResults = emptyList(),
                            voterSearched = false,
                            error = UiError.Text(outcome.errorMessage)
                        )
                    }
                    // ECI captchas are single-use; refresh automatically after errors.
                    refreshVoterCaptcha()
                } else {
                    prefsStore.addRecentSearch(EciVoterNativeApi.normalizeEpic(epic))
                    _uiState.update {
                        it.copy(
                            loading = false,
                            voterResults = outcome.records,
                            voterSearched = true,
                            error = null
                        )
                    }
                    refreshVoterCaptcha()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        voterResults = emptyList(),
                        voterSearched = false,
                        error = e.message?.takeIf { m -> m.isNotBlank() }?.let { UiError.Text(it) }
                            ?: UiError.Res(R.string.error_voter_search)
                    )
                }
                refreshVoterCaptcha()
            }
        }
    }

    fun updateEcourtsCaptchaInput(value: String) {
        _uiState.update { it.copy(ecourtsCaptchaInput = value) }
    }

    fun openConverter(initialValue: String = "1") {
        val clean = extractDecimalNumber(initialValue).ifEmpty { "1" }
        _uiState.update { it.copy(showConverter = true, converterInitialValue = clean) }
    }

    fun dismissConverter() = _uiState.update { it.copy(showConverter = false) }
    fun openInfo() = _uiState.update { it.copy(showInfo = true) }
    fun dismissInfo() = _uiState.update { it.copy(showInfo = false) }

    // ---- UP Bhulekh (PublicBhuApi encrypted) ----

    fun loadUpTehsils(forceRefresh: Boolean = false) {
        val dist = _uiState.value.upDistrict ?: return
        upTehsilsJob?.cancel()
        upVillagesJob?.cancel()
        _uiState.update {
            it.copy(
                upTehsilsLoading = true,
                upTehsilsError = null,
                upTehsilsAttempt = 1,
                upTehsilsMaxAttempts = 4,
                upTehsils = if (forceRefresh) emptyList() else it.upTehsils,
                upTehsil = null,
                upVillages = emptyList(),
                upVillage = null,
                upVillagesError = null
            )
        }
        upTehsilsJob = viewModelScope.launch {
            try {
                val list = UpBhulekhNativeApi.tehsils(
                    districtCode = dist.code,
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline,
                    onAttempt = { attempt, total ->
                        _uiState.update { it.copy(upTehsilsAttempt = attempt, upTehsilsMaxAttempts = total) }
                    }
                )
                val first = list.firstOrNull()
                _uiState.update {
                    it.copy(
                        upTehsils = list,
                        upTehsil = first,
                        upTehsilsLoading = false,
                        upTehsilsError = null,
                        upTehsilsAttempt = 0
                    )
                }
                if (first != null) loadUpVillages(forceRefresh = forceRefresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        upTehsils = emptyList(),
                        upTehsil = null,
                        upVillages = emptyList(),
                        upVillage = null,
                        upTehsilsLoading = false,
                        upTehsilsError = e.message ?: "Request failed",
                        upTehsilsAttempt = 0
                    )
                }
            }
        }
    }

    fun loadUpVillages(forceRefresh: Boolean = false) {
        val dist = _uiState.value.upDistrict ?: return
        val teh = _uiState.value.upTehsil ?: return
        upVillagesJob?.cancel()
        _uiState.update {
            it.copy(
                upVillagesLoading = true,
                upVillagesError = null,
                upVillagesAttempt = 1,
                upVillagesMaxAttempts = 4,
                upVillages = emptyList(),
                upVillage = null
            )
        }
        upVillagesJob = viewModelScope.launch {
            try {
                val list = UpBhulekhNativeApi.villages(
                    districtCode = dist.code,
                    tehsilCode = teh.code,
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline,
                    onAttempt = { attempt, total ->
                        _uiState.update { it.copy(upVillagesAttempt = attempt, upVillagesMaxAttempts = total) }
                    }
                )
                _uiState.update {
                    it.copy(
                        upVillages = list,
                        upVillage = list.firstOrNull(),
                        upVillagesLoading = false,
                        upVillagesError = null,
                        upVillagesAttempt = 0
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        upVillages = emptyList(),
                        upVillage = null,
                        upVillagesLoading = false,
                        upVillagesError = e.message ?: "Request failed",
                        upVillagesAttempt = 0
                    )
                }
            }
        }
    }

    fun loadNonUpLocalities(forceRefresh: Boolean = false) {
        val state = _uiState.value.selectedState ?: return
        val dist = _uiState.value.selectedDistrict
        if (GeoRepository.isUttarPradesh(state.nameEn) || dist.isBlank()) return
        nonUpLocalitiesJob?.cancel()
        _uiState.update {
            it.copy(
                nonUpLocLoading = true,
                nonUpError = null,
                nonUpLocalities = emptyList(),
                nonUpBlocks = emptyList(),
                nonUpBlock = null,
                nonUpVillage = null,
                nonUpMatchScope = LocalityMatchScope.NONE,
                nonUpLocGeneration = _uiState.value.nonUpLocGeneration + 1
            )
        }
        val currentGen = _uiState.value.nonUpLocGeneration
        nonUpLocalitiesJob = viewModelScope.launch {
            try {
                val res = PostalPinApi.localitiesForDistrictDetailed(
                    stateNameEn = state.nameEn,
                    districtNameEn = dist,
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh
                )
                if (currentGen != _uiState.value.nonUpLocGeneration) return@launch
                val blocks = res.items.map { PostalPinApi.groupLabel(it) }.distinct().sorted()
                val firstBlock = blocks.firstOrNull()
                val firstVillage = res.items.firstOrNull { PostalPinApi.groupLabel(it) == firstBlock }
                    ?: res.items.firstOrNull()
                _uiState.update {
                    it.copy(
                        nonUpLocalities = res.items,
                        nonUpBlocks = blocks,
                        nonUpBlock = firstBlock,
                        nonUpVillage = firstVillage,
                        nonUpMatchScope = res.matchScope,
                        nonUpLocLoading = false,
                        nonUpError = null,
                        resultFromCache = res.fromCache,
                        resultSourceLabel = res.sourceLabel
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentGen != _uiState.value.nonUpLocGeneration) return@launch
                _uiState.update {
                    it.copy(nonUpLocLoading = false, nonUpError = e.message ?: "Failed to load localities")
                }
            }
        }
    }

    fun loadNcertCatalog(forceRefresh: Boolean = false) {
        ncertJob?.cancel()
        _uiState.update { it.copy(ncertLoading = true, ncertError = null) }
        ncertJob = viewModelScope.launch {
            try {
                val res = NcertNativeApi.fetchCatalogDetailed(
                    context = app,
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh
                )
                _uiState.update {
                    it.copy(
                        ncertCatalog = res.data,
                        ncertLoading = false,
                        resultFromCache = res.fromCache,
                        resultSourceLabel = res.sourceLabel,
                        ncertError = if (res.data.isEmpty()) UiError.Res(R.string.ncert_error_empty) else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        ncertLoading = false,
                        ncertError = e.message?.let { m -> UiError.Text(m) }
                            ?: UiError.Res(R.string.ncert_error_fetch)
                    )
                }
            }
        }
    }

    fun loadEcourtsCaptcha() {
        captchaJob?.cancel()
        _uiState.update {
            it.copy(ecourtsCaptchaBusy = true, ecourtsCaptchaDecodeError = false, error = null)
        }
        captchaJob = viewModelScope.launch {
            try {
                val bytes = ecourtsSession.loadCaptcha()
                val bmp = decodeBitmapOnIo(bytes)
                _uiState.update {
                    it.copy(
                        ecourtsCaptchaBitmap = bmp,
                        ecourtsCaptchaInput = "",
                        ecourtsCaptchaBusy = false,
                        ecourtsCaptchaDecodeError = (bmp == null),
                        error = if (bmp == null) UiError.Res(R.string.error_captcha_decode) else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        ecourtsCaptchaBusy = false,
                        ecourtsCaptchaBitmap = null,
                        error = e.message?.let { m -> UiError.Text(m) }
                            ?: UiError.Res(R.string.error_captcha_load)
                    )
                }
            }
        }
    }

    // ---- Native UP RCCMS / Vaad ----

    fun selectVaadMode(mode: Int) {
        _uiState.update { it.copy(vaadMode = mode, vaadResult = null, vaadError = null, query = "") }
        savedStateHandle[KEY_QUERY] = ""
        ensureVaadListsLoaded()
    }

    private fun ensureVaadListsLoaded() {
        val s = _uiState.value
        when (s.vaadMode) {
            UpVaadApi.MODE_GATA -> {
                _uiState.update { it.copy(vaadLoading = true, vaadError = null) }
                loadVaadGataDistricts()
            }
            UpVaadApi.MODE_PARTY -> {
                _uiState.update { it.copy(vaadLoading = true, vaadError = null) }
                loadVaadPartyMandals()
            }
            else -> {
                _uiState.update { it.copy(vaadLoading = false, vaadError = null) }
            }
        }
    }

    fun loadVaadGataDistricts() {
        vaadJob?.cancel()
        vaadJob = viewModelScope.launch {
            _uiState.update { it.copy(vaadLoading = true, vaadError = null) }
            try {
                val dists = vaadGataSession.startGata()
                _uiState.update { it.copy(vaadDistricts = dists, vaadLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(vaadLoading = false, vaadError = e.message ?: "UP RCCMS unreachable") }
            }
        }
    }

    fun pickVaadGata(level: Int, opt: VaadOption) {
        vaadJob?.cancel()
        vaadJob = viewModelScope.launch {
            _uiState.update {
                when (level) {
                    0 -> it.copy(vaadDistrict = opt, vaadTehsil = null, vaadPargana = null, vaadVillage = null, vaadTehsils = emptyList(), vaadParganas = emptyList(), vaadVillages = emptyList(), vaadLoading = true, vaadError = null)
                    1 -> it.copy(vaadTehsil = opt, vaadPargana = null, vaadVillage = null, vaadParganas = emptyList(), vaadVillages = emptyList(), vaadLoading = true, vaadError = null)
                    2 -> it.copy(vaadPargana = opt, vaadVillage = null, vaadVillages = emptyList(), vaadLoading = true, vaadError = null)
                    else -> {
                        vaadGataSession.setGataVillage(opt.value)
                        it.copy(vaadVillage = opt)
                    }
                }
            }
            if (level >= 3) return@launch
            try {
                val next = vaadGataSession.gataCascade(level, opt.value)
                _uiState.update {
                    when (level) {
                        0 -> it.copy(vaadTehsils = next, vaadLoading = false)
                        1 -> it.copy(vaadParganas = next, vaadLoading = false)
                        else -> it.copy(vaadVillages = next, vaadLoading = false)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(vaadLoading = false, vaadError = e.message ?: "Failed to load list") }
            }
        }
    }

    fun loadVaadPartyMandals(level: String = _uiState.value.vaadPartyLevel) {
        vaadJob?.cancel()
        vaadJob = viewModelScope.launch {
            _uiState.update { it.copy(vaadLoading = true, vaadError = null, vaadPartyLevel = level) }
            try {
                val (mandals, years) = vaadPartySession.startParty(level)
                _uiState.update {
                    it.copy(
                        vaadMandals = mandals,
                        vaadYears = years.ifEmpty { it.vaadYears },
                        vaadYear = years.firstOrNull() ?: it.vaadYear,
                        vaadLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(vaadLoading = false, vaadError = e.message ?: "UP RCCMS unreachable") }
            }
        }
    }

    fun pickVaadParty(level: Int, opt: VaadOption) {
        vaadJob?.cancel()
        vaadJob = viewModelScope.launch {
            _uiState.update {
                when (level) {
                    0 -> it.copy(vaadMandal = opt, vaadDistrict = null, vaadTehsil = null, vaadCourt = null, vaadDistricts = emptyList(), vaadTehsils = emptyList(), vaadCourts = emptyList(), vaadLoading = true, vaadError = null)
                    1 -> it.copy(vaadDistrict = opt, vaadTehsil = null, vaadCourt = null, vaadTehsils = emptyList(), vaadCourts = emptyList(), vaadLoading = true, vaadError = null)
                    2 -> it.copy(vaadTehsil = opt, vaadCourt = null, vaadCourts = emptyList(), vaadLoading = true, vaadError = null)
                    else -> {
                        vaadPartySession.setPartyCourt(opt.value)
                        it.copy(vaadCourt = opt)
                    }
                }
            }
            if (level >= 3) return@launch
            try {
                val next = vaadPartySession.partyCascade(level, opt.value)
                _uiState.update {
                    when (level) {
                        0 -> it.copy(vaadDistricts = next, vaadLoading = false)
                        1 -> it.copy(vaadTehsils = next, vaadLoading = false)
                        else -> it.copy(vaadCourts = next, vaadLoading = false)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(vaadLoading = false, vaadError = e.message ?: "Failed to load list") }
            }
        }
    }

    fun setVaadPetType(type: String) = _uiState.update { it.copy(vaadPetType = type) }
    fun setVaadYear(year: VaadOption) = _uiState.update { it.copy(vaadYear = year) }
    fun dismissVaadDetail() = _uiState.update { it.copy(vaadDetail = null) }

    fun openVaadCaseDetail(detailUrl: String) {
        val s = _uiState.value
        val session = when (s.vaadMode) {
            UpVaadApi.MODE_CASE -> vaadCaseSession
            UpVaadApi.MODE_GATA -> vaadGataSession
            else -> vaadPartySession
        }
        vaadJob?.cancel()
        vaadJob = viewModelScope.launch {
            _uiState.update { it.copy(vaadLoading = true, vaadError = null) }
            try {
                val detail = session.caseDetail(detailUrl)
                _uiState.update { it.copy(vaadLoading = false, vaadDetail = detail) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(vaadLoading = false, vaadError = e.message ?: "Failed to load case detail") }
            }
        }
    }

    fun openUpOwnerRecords(owner: UpOwner, forceRefresh: Boolean = false) {
        val state = _uiState.value
        val dist = state.upDistrict ?: return
        val v = state.upVillage ?: return
        searchJob?.cancel()
        rorJob?.cancel()
        _uiState.update {
            it.copy(
                loading = true,
                upSelectedOwner = owner,
                upRows = emptyList(),
                upRor = null,
                error = null
            )
        }
        searchJob = viewModelScope.launch {
            try {
                val res = UpBhulekhNativeApi.ownerRecords(
                    districtCode = dist.code,
                    villageCode = v.code,
                    ownerName = owner.name,
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline
                )
                _uiState.update {
                    it.copy(
                        loading = false,
                        upRows = res.data,
                        resultFromCache = res.fromCache,
                        resultSourceLabel = res.sourceLabel,
                        error = if (res.data.isEmpty()) UiError.Res(R.string.error_no_record_found) else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = e.message?.let { m -> UiError.Text(m) }
                            ?: UiError.Res(R.string.error_up_server)
                    )
                }
            }
        }
    }

    fun openUpKhatauni(row: UpRecordRow, forceRefresh: Boolean = false) {
        val state = _uiState.value
        val dist = state.upDistrict ?: return
        val v = state.upVillage ?: return
        rorJob?.cancel()
        _uiState.update { it.copy(rorLoading = true, error = null) }
        rorJob = viewModelScope.launch {
            try {
                val res = UpBhulekhNativeApi.rorDetailDetailed(
                    districtCode = dist.code,
                    tehsilCode = state.upTehsil?.code.orEmpty(),
                    villageCode = v.code,
                    khata = row.khata,
                    uniqueCode = row.uniqueCode,
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline
                )
                _uiState.update {
                    it.copy(
                        upRor = res.data,
                        rorLoading = false,
                        resultFromCache = res.fromCache,
                        resultSourceLabel = res.sourceLabel
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        rorLoading = false,
                        error = e.message?.let { m -> UiError.Text(m) }
                            ?: UiError.Res(R.string.error_up_server)
                    )
                }
            }
        }
    }

    fun refreshActive() {
        val s = _uiState.value
        _uiState.update { it.copy(isRefreshing = true) }
        when (s.activeCat) {
            SearchCat.LAND -> {
                val st = s.selectedState
                when {
                    st != null && GeoRepository.isUttarPradesh(st.nameEn) -> {
                        if (s.query.isNotBlank() && s.upVillage != null) executeSearch(forceRefresh = true)
                        else loadUpTehsils(forceRefresh = true)
                    }
                    st != null -> dispatchLandLoader(st, forceRefresh = true)
                    else -> loadNonUpLocalities(forceRefresh = true)
                }
            }
            SearchCat.EDU -> if (s.selectedBoard.isNcert) loadNcertCatalog(forceRefresh = true)
            SearchCat.WEATHER -> executeSearch(forceRefresh = true)
            SearchCat.PIN_IFSC -> if (s.query.isNotBlank()) executeSearch(forceRefresh = true)
            SearchCat.COURT -> {
                if (s.courtSubMode == CourtSubMode.ECOURTS_CNR) loadEcourtsCaptcha()
                else ensureVaadListsLoaded()
            }
            SearchCat.GOVT -> if (s.selectedScheme.id == "voter") {
                loadVoterStates(forceRefresh = true)
                refreshVoterCaptcha()
            }
        }
        _uiState.update { it.copy(isRefreshing = false) }
    }

    fun executeSearch(forceRefresh: Boolean = false) {
        val s = _uiState.value
        val q = s.query.trim()
        searchJob?.cancel()
        rorJob?.cancel()
        _uiState.update { it.copy(error = null, resultFromCache = false, resultSourceLabel = "") }
        val allowStale = !forceRefresh && !s.isOnline

        when (s.activeCat) {
            SearchCat.PIN_IFSC -> when (s.pinSubMode) {
                PinSubMode.PIN_CODE -> {
                    if (!q.matches(Regex("^\\d{6}$"))) {
                        _uiState.update { it.copy(error = UiError.Res(R.string.error_invalid_pin)) }
                        return
                    }
                    runPinLookup(q, forceRefresh, allowStale)
                }
                PinSubMode.AREA_NAME -> {
                    if (q.isEmpty()) {
                        _uiState.update { it.copy(error = UiError.Res(R.string.error_enter_pin_or_area)) }
                        return
                    }
                    runPinLookup(q, forceRefresh, allowStale)
                }
                PinSubMode.IFSC -> {
                    if (q.length != 11) {
                        _uiState.update { it.copy(error = UiError.Res(R.string.error_enter_ifsc)) }
                        return
                    }
                    _uiState.update { it.copy(loading = true, pinResults = emptyList(), ifscResult = null) }
                    searchJob = viewModelScope.launch {
                        try {
                            val res = IfscApi.lookupDetailed(q, forceRefresh, allowStale)
                            prefsStore.addRecentSearch(q.uppercase())
                            _uiState.update {
                                it.copy(
                                    ifscResult = res.data,
                                    loading = false,
                                    resultFromCache = res.fromCache,
                                    resultSourceLabel = res.sourceLabel
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    error = e.message?.let { m -> UiError.Text(m) }
                                        ?: UiError.Res(R.string.error_lookup_failed)
                                )
                            }
                        }
                    }
                }
            }

            SearchCat.WEATHER -> {
                val stateName = s.selectedState?.nameEn.orEmpty()
                if (s.weatherSubMode == WeatherSubMode.MANDI) {
                    _uiState.update {
                        it.copy(loading = true, weatherReport = null, mandiResults = emptyList(), mandiDistrictFallback = false, mandiAliasUsed = null)
                    }
                    searchJob = viewModelScope.launch {
                        try {
                            val res = MandiNativeApi.fetchRatesDetailed(
                                stateEn = stateName,
                                district = s.selectedDistrict,
                                commodity = q,
                                forceRefresh = forceRefresh,
                                allowStaleOffline = allowStale
                            )
                            if (q.isNotEmpty()) prefsStore.addRecentSearch(q)
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    mandiResults = res.rows,
                                    mandiUsingSampleKey = res.usingSampleKey,
                                    mandiDistrictFallback = res.districtFallbackUsed,
                                    mandiAliasUsed = res.aliasUsed,
                                    resultFromCache = res.fromCache,
                                    error = if (res.rows.isEmpty()) UiError.Res(R.string.mandi_no_rates) else null
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: MandiApiException) {
                            _uiState.update { it.copy(loading = false, error = UiError.Mandi(e.kind, e.httpCode)) }
                        } catch (e: Exception) {
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    error = e.message?.let { m -> UiError.Text(m) }
                                        ?: UiError.Res(R.string.mandi_error_generic)
                                )
                            }
                        }
                    }
                } else {
                    val city = q.ifEmpty { s.selectedDistrict.ifEmpty { "Lucknow" } }
                    _uiState.update { it.copy(loading = true, weatherReport = null, mandiResults = emptyList()) }
                    searchJob = viewModelScope.launch {
                        try {
                            val res = WeatherApi.fetchForCityDetailed(
                                cityQuery = city,
                                stateHint = stateName.ifBlank { null },
                                forceRefresh = forceRefresh,
                                allowStaleOffline = allowStale
                            )
                            prefsStore.addRecentSearch(city)
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    weatherReport = res.data,
                                    resultFromCache = res.fromCache,
                                    resultSourceLabel = res.sourceLabel
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    error = e.message?.let { m -> UiError.Text(m) }
                                        ?: UiError.Res(R.string.error_weather_unavailable)
                                )
                            }
                        }
                    }
                }
            }

            SearchCat.LAND -> {
                val st = s.selectedState ?: return
                if (GeoRepository.isUttarPradesh(st.nameEn)) {
                    val dist = s.upDistrict ?: return
                    val v = s.upVillage
                    if (v == null) {
                        _uiState.update { it.copy(error = UiError.Res(R.string.error_select_tehsil_village)) }
                        return
                    }
                    if (q.isEmpty()) {
                        _uiState.update { it.copy(error = UiError.Res(R.string.error_enter_land_query)) }
                        return
                    }
                    _uiState.update {
                        it.copy(
                            loading = true,
                            upRows = emptyList(),
                            upOwnerMatches = emptyList(),
                            upSelectedOwner = null,
                            upRor = null
                        )
                    }
                    searchJob = viewModelScope.launch {
                        try {
                            if (s.upSearchMode == UpSearchMode.NAME) {
                                val hasDevanagari = HindiMatcher.containsDevanagari(q)
                                // Fast path when user enters Devanagari Hindi directly
                                if (hasDevanagari) {
                                    val direct = UpBhulekhNativeApi.searchDetailed(
                                        districtCode = dist.code,
                                        villageCode = v.code,
                                        query = q,
                                        mode = "name",
                                        forceRefresh = forceRefresh,
                                        allowStaleOffline = allowStale
                                    )
                                    if (direct.data.isNotEmpty()) {
                                        prefsStore.addRecentSearch(q)
                                        _uiState.update {
                                            it.copy(
                                                loading = false,
                                                upRows = direct.data,
                                                resultFromCache = direct.fromCache,
                                                resultSourceLabel = direct.sourceLabel,
                                                error = null
                                            )
                                        }
                                        return@launch
                                    }
                                }
                                // Bilingual Roman <-> Devanagari phonetic search over village owner list
                                val ownersRes = UpBhulekhNativeApi.searchOwnersByName(
                                    districtCode = dist.code,
                                    villageCode = v.code,
                                    query = q,
                                    forceRefresh = forceRefresh,
                                    allowStaleOffline = allowStale
                                )
                                prefsStore.addRecentSearch(q)
                                when (ownersRes.data.size) {
                                    0 -> _uiState.update {
                                        it.copy(
                                            loading = false,
                                            resultFromCache = ownersRes.fromCache,
                                            resultSourceLabel = ownersRes.sourceLabel,
                                            error = UiError.Res(R.string.error_no_record_found)
                                        )
                                    }
                                    1 -> {
                                        val singleOwner = ownersRes.data.first()
                                        val recs = UpBhulekhNativeApi.ownerRecords(
                                            districtCode = dist.code,
                                            villageCode = v.code,
                                            ownerName = singleOwner.name,
                                            forceRefresh = forceRefresh,
                                            allowStaleOffline = allowStale
                                        )
                                        _uiState.update {
                                            it.copy(
                                                loading = false,
                                                upSelectedOwner = singleOwner,
                                                upOwnerMatches = listOf(singleOwner),
                                                upRows = recs.data,
                                                resultFromCache = recs.fromCache || ownersRes.fromCache,
                                                resultSourceLabel = recs.sourceLabel,
                                                error = if (recs.data.isEmpty()) UiError.Res(R.string.error_no_record_found) else null
                                            )
                                        }
                                    }
                                    else -> _uiState.update {
                                        it.copy(
                                            loading = false,
                                            upOwnerMatches = ownersRes.data,
                                            resultFromCache = ownersRes.fromCache,
                                            resultSourceLabel = ownersRes.sourceLabel,
                                            error = null
                                        )
                                    }
                                }
                            } else {
                                val res = UpBhulekhNativeApi.searchDetailed(
                                    districtCode = dist.code,
                                    villageCode = v.code,
                                    query = q,
                                    mode = s.upSearchMode.apiMode,
                                    forceRefresh = forceRefresh,
                                    allowStaleOffline = allowStale
                                )
                                prefsStore.addRecentSearch(q)
                                _uiState.update {
                                    it.copy(
                                        loading = false,
                                        upRows = res.data,
                                        resultFromCache = res.fromCache,
                                        resultSourceLabel = res.sourceLabel,
                                        error = if (res.data.isEmpty()) UiError.Res(R.string.error_no_record_found) else null
                                    )
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    error = e.message?.let { m -> UiError.Text(m) }
                                        ?: UiError.Res(R.string.error_up_server)
                                )
                            }
                        }
                    }
                } else if (GeoRepository.isAndaman(st.nameEn)) {
                    viewAndamanRor()
                } else if (GeoRepository.isAssam(st.nameEn)) {
                    viewAssamJamabandi()
                } else if (GeoRepository.isOdisha(st.nameEn)) {
                    viewOdishaRor()
                } else if (GeoRepository.isPunjab(st.nameEn)) {
                    viewPunjabJamabandi()
                } else {
                    val portal = StatePortals.byState[st.nameEn] ?: return
                    val clip = listOfNotNull(
                        q.takeIf { it.isNotEmpty() },
                        s.nonUpVillage?.name,
                        s.nonUpBlock,
                        s.selectedDistrict.takeIf { it.isNotBlank() },
                        st.nameEn
                    ).joinToString(", ")
                    openPortalInApp(
                        url = portal.landUrl,
                        title = portal.landPortalName,
                        copyLabel = if (clip.isNotBlank()) app.getString(R.string.clip_label_location_query) else null,
                        copyValue = clip.takeIf { it.isNotBlank() }
                    )
                }
            }

            SearchCat.EDU -> {
                val s = _uiState.value
                val q = s.query.trim()
                _uiState.update { it.copy(error = null, loading = true) }
                searchJob = viewModelScope.launch {
                    try {
                        if (s.selectedBoard.isNcert) {
                            // NCERT book search
                            val ncertRes = EducationSearch.searchNcert(s.ncertCatalog, q, s.isHindi)
                            if (ncertRes.books.isEmpty()) {
                                _uiState.update {
                                    it.copy(
                                        loading = false,
                                        error = UiError.Text(app.getString(R.string.edu_no_matching_book, q))
                                    )
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        loading = false,
                                        ncertCatalog = ncertRes.books,
                                        error = null
                                    )
                                }
                            }
                        } else {
                            // Board/Exam search or Roll Number validation
                            val guides = s.offlineGuides?.schemesById.orEmpty()
                            val boardRes = EducationSearch.searchBoards(q, StatePortals.educationBoards, guides, s.isHindi)
                            
                            if (boardRes.boards.isNotEmpty()) {
                                // Found matching board(s) - switch to top match
                                val topMatch = boardRes.boards.first()
                                _uiState.update {
                                    it.copy(
                                        loading = false,
                                        selectedBoard = topMatch.board,
                                        error = null
                                    )
                                }
                            } else if (EducationSearch.looksLikeRollNumber(q)) {
                                // Validate roll number format
                                val detectedBoard = EducationSearch.detectBoardFromQuery(q) ?: "ncert"
                                val validation = EducationSearch.validateRollNumber(detectedBoard, q)
                                _uiState.update {
                                    it.copy(
                                        loading = false,
                                        error = if (validation.isValid) {
                                            UiError.Text(app.getString(R.string.edu_valid_roll_format, validation.boardId ?: detectedBoard, validation.message))
                                        } else {
                                            UiError.Text(validation.message)
                                        }
                                    )
                                }
                                if (validation.isValid) {
                                    viewModelScope.launch { prefsStore.addRecentSearch(q) }
                                }
                            } else if (q.isEmpty()) {
                                _uiState.update {
                                    it.copy(
                                        loading = false,
                                        error = UiError.Text(app.getString(R.string.edu_enter_book_board_roll))
                                    )
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        loading = false,
                                        error = UiError.Text(app.getString(R.string.edu_no_roll_or_board))
                                    )
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update {
                            it.copy(
                                loading = false,
                                error = e.message?.let { m -> UiError.Text(m) }
                                    ?: UiError.Res(R.string.error_lookup_failed)
                            )
                        }
                    }
                }
            }

            SearchCat.COURT -> {
                if (s.courtSubMode == CourtSubMode.UP_VAAD) {
                    if (q.isEmpty()) {
                        _uiState.update { it.copy(vaadError = "Enter Case No., Gata No., or Party name.") }
                        return
                    }
                    vaadJob?.cancel()
                    vaadJob = viewModelScope.launch {
                        _uiState.update { it.copy(vaadLoading = true, vaadError = null, vaadResult = null) }
                        try {
                            val res = when (s.vaadMode) {
                                UpVaadApi.MODE_CASE -> vaadCaseSession.searchByCaseNo(q)
                                UpVaadApi.MODE_GATA -> vaadGataSession.searchByGata(q)
                                else -> vaadPartySession.searchByParty(s.vaadPetType, s.vaadYear.value, q)
                            }
                            _uiState.update { it.copy(vaadLoading = false, vaadResult = res) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _uiState.update { it.copy(vaadLoading = false, vaadError = e.message ?: "UP RCCMS lookup failed") }
                        }
                    }
                    return
                }
                if (s.ecourtsCaptchaBitmap == null) {
                    loadEcourtsCaptcha()
                    return
                }
                if (!EcourtsNativeApi.isValidCnr(q)) {
                    _uiState.update { it.copy(error = UiError.Res(R.string.error_invalid_cnr)) }
                    return
                }
                if (s.ecourtsCaptchaInput.trim().isEmpty()) {
                    _uiState.update { it.copy(error = UiError.Res(R.string.error_enter_captcha)) }
                    return
                }
                _uiState.update { it.copy(loading = true, ecourtsResult = null) }
                searchJob = viewModelScope.launch {
                    try {
                        val outcome = ecourtsSession.searchByCnr(q, s.ecourtsCaptchaInput)
                        val decodedNext = outcome.nextCaptcha?.let { decodeBitmapOnIo(it) }
                        val decodeFailed = outcome.nextCaptcha != null && decodedNext == null
                        if (outcome.errorMessage != null) {
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    ecourtsCaptchaInput = "",
                                    ecourtsCaptchaBitmap = decodedNext ?: it.ecourtsCaptchaBitmap,
                                    ecourtsCaptchaDecodeError = decodeFailed,
                                    error = UiError.Text(outcome.errorMessage)
                                )
                            }
                        } else {
                            prefsStore.addRecentSearch(EcourtsNativeApi.normalizeCnr(q))
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    ecourtsResult = outcome.result,
                                    ecourtsCaptchaInput = "",
                                    ecourtsCaptchaBitmap = decodedNext ?: it.ecourtsCaptchaBitmap,
                                    ecourtsCaptchaDecodeError = decodeFailed,
                                    error = if (decodeFailed) UiError.Res(R.string.error_captcha_decode) else null
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update {
                            it.copy(
                                loading = false,
                                error = e.message?.let { m -> UiError.Text(m) }
                                    ?: UiError.Res(R.string.error_case_lookup)
                            )
                        }
                    }
                }
            }

            SearchCat.GOVT -> {
                val guides = s.offlineGuides?.schemesById.orEmpty()
                if (s.selectedScheme.id == "voter") {
                    when {
                        q.isEmpty() -> ensureVoterReady()
                        EciVoterNativeApi.isValidEpic(q) || s.voterCaptchaInput.trim().isNotEmpty() -> searchVoterByEpic()
                        else -> {
                            val matches = SchemeSearch.filterSchemes(q, StatePortals.govtSchemes, guides)
                            when {
                                matches.size == 1 && matches.first().id != "voter" -> {
                                    selectScheme(matches.first())
                                }
                                matches.size > 1 -> {
                                    selectScheme(matches.first())
                                }
                                else -> {
                                    _uiState.update { it.copy(error = UiError.Res(R.string.error_voter_invalid_epic)) }
                                }
                            }
                        }
                    }
                    return
                }
                if (q.isEmpty()) {
                    val scheme = s.selectedScheme
                    openPortalInApp(
                        url = scheme.url,
                        title = if (s.isHindi) scheme.titleHi else scheme.titleEn,
                        copyLabel = null,
                        copyValue = null
                    )
                    return
                }
                val matches = SchemeSearch.filterSchemes(q, StatePortals.govtSchemes, guides)
                when {
                    matches.size == 1 -> {
                        val match = matches.first()
                        _uiState.update { it.copy(selectedScheme = match, error = null) }
                        viewModelScope.launch { prefsStore.addRecentSearch(q) }
                        if (match.id == "voter") {
                            ensureVoterReady()
                        } else {
                            openPortalInApp(
                                url = match.url,
                                title = if (s.isHindi) match.titleHi else match.titleEn,
                                copyLabel = null,
                                copyValue = null
                            )
                        }
                    }
                    matches.size > 1 -> {
                        val first = matches.first()
                        _uiState.update { it.copy(selectedScheme = first, error = null) }
                        viewModelScope.launch { prefsStore.addRecentSearch(q) }
                        if (first.id == "voter") ensureVoterReady()
                    }
                    SchemeSearch.looksLikeReferenceId(q) -> {
                        val scheme = s.selectedScheme
                        viewModelScope.launch { prefsStore.addRecentSearch(q) }
                        openPortalInApp(
                            url = scheme.url,
                            title = if (s.isHindi) scheme.titleHi else scheme.titleEn,
                            copyLabel = app.getString(R.string.clip_label_app_no),
                            copyValue = q
                        )
                    }
                    else -> {
                        _uiState.update { it.copy(error = UiError.Res(R.string.error_no_matching_scheme)) }
                    }
                }
            }
        }
    }

    private fun runPinLookup(q: String, forceRefresh: Boolean, allowStale: Boolean) {
        _uiState.update { it.copy(loading = true, pinResults = emptyList(), ifscResult = null) }
        searchJob = viewModelScope.launch {
            try {
                val res = PostalPinApi.lookupDetailed(q, forceRefresh, allowStale)
                prefsStore.addRecentSearch(q)
                _uiState.update {
                    it.copy(
                        loading = false,
                        pinResults = res.data,
                        resultFromCache = res.fromCache,
                        resultSourceLabel = res.sourceLabel,
                        error = if (res.data.isEmpty()) UiError.Res(R.string.error_no_post_office) else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = e.message?.let { m -> UiError.Text(m) }
                            ?: UiError.Res(R.string.error_lookup_failed)
                    )
                }
            }
        }
    }

    private fun cancelSearchAndResults() {
        searchJob?.cancel()
        rorJob?.cancel()
        vaadJob?.cancel()
        voterCaptchaJob?.cancel()
    }

    private suspend fun decodeBitmapOnIo(bytes: ByteArray): Bitmap? = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) return@withContext null
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }

    companion object {
        private const val KEY_CAT = "active_cat"
        private const val KEY_PIN_MODE = "pin_sub_mode"
        private const val KEY_WEATHER_MODE = "weather_sub_mode"
        private const val KEY_UP_MODE = "up_search_mode"
        private const val KEY_COURT_MODE = "court_sub_mode"
        private const val KEY_QUERY = "query"

        val Factory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val app = checkNotNull(extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                val savedState = extras.createSavedStateHandle()
                return MainViewModel(app, savedState) as T
            }
        }
    }

    // ---- Andaman & Nicobar native land records (Dweep Bhoomi Form-F, CAPTCHA-free) ----

    fun loadAndamanDistricts() {
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update { it.copy(andamanLoading = true, andamanError = null, andamanRor = null) }
            try {
                val list = AndamanDweepBhoomiApi.fetchDistricts()
                _uiState.update { it.copy(andamanDistricts = list, andamanLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        andamanDistricts = it.andamanDistricts.ifEmpty { AndamanDweepBhoomiApi.defaultDistricts },
                        andamanLoading = false,
                        andamanError = e.message
                    )
                }
            }
        }
    }

    fun selectAndamanSearchMode(mode: AndamanSearchMode) {
        if (_uiState.value.andamanSearchMode == mode) return
        _uiState.update {
            it.copy(
                andamanSearchMode = mode,
                andamanRor = null,
                andamanError = null
            )
        }
        val s = _uiState.value
        val d = s.andamanDistrict ?: return
        val t = s.andamanTehsil ?: return
        val v = s.andamanVillage ?: return
        if (mode == AndamanSearchMode.SURVEY && s.andamanSurveys.isEmpty()) {
            loadAndamanSurveys(d.value, t.value, v.value)
        } else if (mode == AndamanSearchMode.HOLDING && s.andamanHoldings.isEmpty()) {
            loadAndamanHoldings(d.value, t.value, v.value)
        }
    }

    fun selectAndamanDistrict(option: AndamanOption) {
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    andamanDistrict = option,
                    andamanTehsils = emptyList(), andamanTehsil = null,
                    andamanVillages = emptyList(), andamanVillage = null,
                    andamanSurveys = emptyList(), andamanSurvey = null,
                    andamanSubdivs = emptyList(), andamanSubdiv = null,
                    andamanComputerNos = emptyList(), andamanComputerNo = null,
                    andamanHoldings = emptyList(), andamanHolding = null,
                    andamanRor = null, andamanLoading = true, andamanError = null
                )
            }
            try {
                val list = AndamanDweepBhoomiApi.fetchTehsils(option.value)
                _uiState.update { it.copy(andamanTehsils = list, andamanLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(andamanLoading = false, andamanError = e.message) }
            }
        }
    }

    fun selectAndamanTehsil(option: AndamanOption) {
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    andamanTehsil = option,
                    andamanVillages = emptyList(), andamanVillage = null,
                    andamanSurveys = emptyList(), andamanSurvey = null,
                    andamanSubdivs = emptyList(), andamanSubdiv = null,
                    andamanComputerNos = emptyList(), andamanComputerNo = null,
                    andamanHoldings = emptyList(), andamanHolding = null,
                    andamanRor = null, andamanLoading = true, andamanError = null
                )
            }
            try {
                val list = AndamanDweepBhoomiApi.fetchVillages(option.value)
                _uiState.update { it.copy(andamanVillages = list, andamanLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(andamanLoading = false, andamanError = e.message) }
            }
        }
    }

    fun selectAndamanVillage(option: AndamanOption) {
        val s = _uiState.value
        val distCode = s.andamanDistrict?.value ?: return
        val tehsilCode = s.andamanTehsil?.value ?: return
        _uiState.update {
            it.copy(
                andamanVillage = option,
                andamanSurveys = emptyList(), andamanSurvey = null,
                andamanSubdivs = emptyList(), andamanSubdiv = null,
                andamanComputerNos = emptyList(), andamanComputerNo = null,
                andamanHoldings = emptyList(), andamanHolding = null,
                andamanRor = null, andamanError = null
            )
        }
        if (s.andamanSearchMode == AndamanSearchMode.SURVEY) {
            loadAndamanSurveys(distCode, tehsilCode, option.value)
        } else {
            loadAndamanHoldings(distCode, tehsilCode, option.value)
        }
    }

    private fun loadAndamanSurveys(distCode: String, tehsilCode: String, villCode: String) {
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update { it.copy(andamanLoading = true, andamanError = null) }
            try {
                val list = AndamanDweepBhoomiApi.fetchSurveyNumbers(distCode, tehsilCode, villCode)
                _uiState.update { it.copy(andamanSurveys = list, andamanLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(andamanLoading = false, andamanError = e.message) }
            }
        }
    }

    private fun loadAndamanHoldings(distCode: String, tehsilCode: String, villCode: String) {
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update { it.copy(andamanLoading = true, andamanError = null) }
            try {
                val list = AndamanDweepBhoomiApi.fetchHoldingNumbers(distCode, tehsilCode, villCode)
                _uiState.update { it.copy(andamanHoldings = list, andamanLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(andamanLoading = false, andamanError = e.message) }
            }
        }
    }

    fun selectAndamanSurvey(option: AndamanOption) {
        val s = _uiState.value
        val distCode = s.andamanDistrict?.value ?: return
        val tehsilCode = s.andamanTehsil?.value ?: return
        val villCode = s.andamanVillage?.value ?: return
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    andamanSurvey = option,
                    andamanSubdivs = emptyList(), andamanSubdiv = null,
                    andamanComputerNos = emptyList(), andamanComputerNo = null,
                    andamanRor = null, andamanLoading = true, andamanError = null
                )
            }
            try {
                val subdivs = AndamanDweepBhoomiApi.fetchSubdivisions(distCode, tehsilCode, villCode, option.value)
                val firstSub = subdivs.firstOrNull()
                var compNos: List<AndamanOption> = emptyList()
                var firstComp: AndamanOption? = null
                if (firstSub != null) {
                    compNos = runCatching {
                        AndamanDweepBhoomiApi.fetchComputerNumbers(distCode, tehsilCode, villCode, option.value, firstSub.value)
                    }.getOrDefault(emptyList())
                    firstComp = compNos.firstOrNull()
                }
                _uiState.update {
                    it.copy(
                        andamanSubdivs = subdivs,
                        andamanSubdiv = firstSub,
                        andamanComputerNos = compNos,
                        andamanComputerNo = firstComp,
                        andamanLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(andamanLoading = false, andamanError = e.message) }
            }
        }
    }

    fun selectAndamanSubdiv(option: AndamanOption) {
        val s = _uiState.value
        val distCode = s.andamanDistrict?.value ?: return
        val tehsilCode = s.andamanTehsil?.value ?: return
        val villCode = s.andamanVillage?.value ?: return
        val surveyNo = s.andamanSurvey?.value ?: return
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    andamanSubdiv = option,
                    andamanComputerNos = emptyList(), andamanComputerNo = null,
                    andamanRor = null, andamanLoading = true, andamanError = null
                )
            }
            try {
                val compNos = AndamanDweepBhoomiApi.fetchComputerNumbers(
                    distCode, tehsilCode, villCode, surveyNo, option.value
                )
                _uiState.update {
                    it.copy(
                        andamanComputerNos = compNos,
                        andamanComputerNo = compNos.firstOrNull(),
                        andamanLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(andamanLoading = false, andamanError = e.message) }
            }
        }
    }

    fun selectAndamanComputerNo(option: AndamanOption) {
        _uiState.update { it.copy(andamanComputerNo = option, andamanRor = null, andamanError = null) }
    }

    fun selectAndamanHolding(option: AndamanOption) {
        _uiState.update { it.copy(andamanHolding = option, andamanRor = null, andamanError = null) }
    }

    fun viewAndamanRor() {
        val s = _uiState.value
        val d = s.andamanDistrict
        val t = s.andamanTehsil
        val v = s.andamanVillage
        if (d == null || t == null || v == null) {
            _uiState.update { it.copy(andamanError = app.getString(R.string.native_land_error_location)) }
            return
        }
        andamanJob?.cancel()
        andamanJob = viewModelScope.launch {
            _uiState.update { it.copy(andamanLoading = true, andamanError = null, andamanRor = null) }
            try {
                val result = if (s.andamanSearchMode == AndamanSearchMode.SURVEY) {
                    val sv = s.andamanSurvey ?: throw IllegalStateException(app.getString(R.string.native_land_error_select_survey))
                    val sd = s.andamanSubdiv ?: AndamanOption("-", "-")
                    val cn = s.andamanComputerNo ?: AndamanOption("-", "-")
                    AndamanDweepBhoomiApi.viewRorBySurvey(d, t, v, sv, sd, cn)
                } else {
                    val hl = s.andamanHolding ?: throw IllegalStateException(app.getString(R.string.native_land_error_select_holding))
                    AndamanDweepBhoomiApi.viewRorByHolding(d, t, v, hl)
                }
                _uiState.update { it.copy(andamanLoading = false, andamanRor = result) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(andamanLoading = false, andamanError = e.message) }
            }
        }
    }

    // ---- Assam native land records (Dharitree / ILRMS Jamabandi, user-entered CAPTCHA) ----

    private fun decodeBitmapOrNull(bytes: ByteArray?): Bitmap? =
        if (bytes == null || bytes.isEmpty()) null
        else runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()

    fun loadAssamDistricts() {
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamLoading = true, assamCaptchaBusy = true, assamError = null, assamJamabandi = null
                )
            }
            try {
                val boot = AssamDharitreeApi.bootstrap()
                val bmp = decodeBitmapOrNull(boot.captchaBytes)
                _uiState.update {
                    it.copy(
                        assamDistricts = boot.districts,
                        assamCaptchaBitmap = bmp ?: it.assamCaptchaBitmap,
                        assamLoading = false,
                        assamCaptchaBusy = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(assamLoading = false, assamCaptchaBusy = false, assamError = e.message)
                }
            }
        }
    }

    fun refreshAssamCaptcha() {
        viewModelScope.launch {
            _uiState.update { it.copy(assamCaptchaBusy = true, assamCaptchaInput = "", assamError = null) }
            try {
                val bytes = AssamDharitreeApi.fetchCaptchaImageBytes()
                val bmp = decodeBitmapOrNull(bytes)
                _uiState.update {
                    it.copy(
                        assamCaptchaBitmap = bmp,
                        assamCaptchaBusy = false,
                        assamError = if (bmp == null) "Could not decode Assam CAPTCHA image." else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamCaptchaBusy = false, assamError = e.message) }
            }
        }
    }

    fun selectAssamSearchMode(mode: AssamSearchMode) {
        _uiState.update { it.copy(assamSearchMode = mode, assamJamabandi = null, assamError = null) }
    }

    fun selectAssamDistrict(option: AssamOption) {
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamDistrict = option,
                    assamSubdivisions = emptyList(), assamSubdivision = null,
                    assamCircles = emptyList(), assamCircle = null,
                    assamMouzas = emptyList(), assamMouza = null,
                    assamLots = emptyList(), assamLot = null,
                    assamVillages = emptyList(), assamVillage = null,
                    assamPattaTypes = emptyList(), assamPattaType = null,
                    assamPattaNumbers = emptyList(), assamPattaNumber = null,
                    assamDagNumbers = emptyList(), assamDagNumber = null,
                    assamJamabandi = null, assamLoading = true, assamError = null
                )
            }
            try {
                val list = AssamDharitreeApi.fetchSubdivisions(option.value)
                _uiState.update { it.copy(assamSubdivisions = list, assamLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    fun selectAssamSubdivision(option: AssamOption) {
        val distCode = _uiState.value.assamDistrict?.value ?: return
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamSubdivision = option,
                    assamCircles = emptyList(), assamCircle = null,
                    assamMouzas = emptyList(), assamMouza = null,
                    assamLots = emptyList(), assamLot = null,
                    assamVillages = emptyList(), assamVillage = null,
                    assamPattaTypes = emptyList(), assamPattaType = null,
                    assamPattaNumbers = emptyList(), assamPattaNumber = null,
                    assamDagNumbers = emptyList(), assamDagNumber = null,
                    assamJamabandi = null, assamLoading = true, assamError = null
                )
            }
            try {
                val list = AssamDharitreeApi.fetchCircles(distCode, option.value)
                _uiState.update { it.copy(assamCircles = list, assamLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    fun selectAssamCircle(option: AssamOption) {
        val distCode = _uiState.value.assamDistrict?.value ?: return
        val subdivCode = _uiState.value.assamSubdivision?.value ?: return
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamCircle = option,
                    assamMouzas = emptyList(), assamMouza = null,
                    assamLots = emptyList(), assamLot = null,
                    assamVillages = emptyList(), assamVillage = null,
                    assamPattaTypes = emptyList(), assamPattaType = null,
                    assamPattaNumbers = emptyList(), assamPattaNumber = null,
                    assamDagNumbers = emptyList(), assamDagNumber = null,
                    assamJamabandi = null, assamLoading = true, assamError = null
                )
            }
            try {
                val list = AssamDharitreeApi.fetchMouzas(distCode, subdivCode, option.value)
                _uiState.update { it.copy(assamMouzas = list, assamLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    fun selectAssamMouza(option: AssamOption) {
        val distCode = _uiState.value.assamDistrict?.value ?: return
        val subdivCode = _uiState.value.assamSubdivision?.value ?: return
        val cirCode = _uiState.value.assamCircle?.value ?: return
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamMouza = option,
                    assamLots = emptyList(), assamLot = null,
                    assamVillages = emptyList(), assamVillage = null,
                    assamPattaTypes = emptyList(), assamPattaType = null,
                    assamPattaNumbers = emptyList(), assamPattaNumber = null,
                    assamDagNumbers = emptyList(), assamDagNumber = null,
                    assamJamabandi = null, assamLoading = true, assamError = null
                )
            }
            try {
                val list = AssamDharitreeApi.fetchLots(distCode, subdivCode, cirCode, option.value)
                _uiState.update { it.copy(assamLots = list, assamLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    fun selectAssamLot(option: AssamOption) {
        val distCode = _uiState.value.assamDistrict?.value ?: return
        val subdivCode = _uiState.value.assamSubdivision?.value ?: return
        val cirCode = _uiState.value.assamCircle?.value ?: return
        val mzaCode = _uiState.value.assamMouza?.value ?: return
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamLot = option,
                    assamVillages = emptyList(), assamVillage = null,
                    assamPattaTypes = emptyList(), assamPattaType = null,
                    assamPattaNumbers = emptyList(), assamPattaNumber = null,
                    assamDagNumbers = emptyList(), assamDagNumber = null,
                    assamJamabandi = null, assamLoading = true, assamError = null
                )
            }
            try {
                val list = AssamDharitreeApi.fetchVillages(distCode, subdivCode, cirCode, mzaCode, option.value)
                _uiState.update { it.copy(assamVillages = list, assamLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    fun selectAssamVillage(option: AssamOption) {
        val distCode = _uiState.value.assamDistrict?.value ?: return
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamVillage = option,
                    assamPattaTypes = emptyList(), assamPattaType = null,
                    assamPattaNumbers = emptyList(), assamPattaNumber = null,
                    assamDagNumbers = emptyList(), assamDagNumber = null,
                    assamJamabandi = null, assamLoading = true, assamError = null
                )
            }
            try {
                val list = AssamDharitreeApi.fetchPattaTypes(distCode)
                _uiState.update { it.copy(assamPattaTypes = list, assamLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    fun selectAssamPattaType(option: AssamOption) {
        val s = _uiState.value
        val distCode = s.assamDistrict?.value ?: return
        val subdivCode = s.assamSubdivision?.value ?: return
        val cirCode = s.assamCircle?.value ?: return
        val mzaCode = s.assamMouza?.value ?: return
        val lotNo = s.assamLot?.value ?: return
        val villCode = s.assamVillage?.value ?: return
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    assamPattaType = option,
                    assamPattaNumbers = emptyList(), assamPattaNumber = null,
                    assamDagNumbers = emptyList(), assamDagNumber = null,
                    assamJamabandi = null, assamLoading = true, assamError = null
                )
            }
            try {
                val lists = AssamDharitreeApi.fetchPattaAndDagNumbers(
                    distCode, subdivCode, cirCode, mzaCode, lotNo, villCode, option.value
                )
                val capBmp = if (itHasNoAssamCaptcha()) {
                    decodeBitmapOrNull(runCatching { AssamDharitreeApi.fetchCaptchaImageBytes() }.getOrNull())
                } else null
                _uiState.update {
                    it.copy(
                        assamPattaNumbers = lists.pattaNumbers,
                        assamPattaNumber = lists.pattaNumbers.firstOrNull(),
                        assamDagNumbers = lists.dagNumbers,
                        assamDagNumber = lists.dagNumbers.firstOrNull(),
                        assamCaptchaBitmap = capBmp ?: it.assamCaptchaBitmap,
                        assamLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    private fun itHasNoAssamCaptcha(): Boolean = _uiState.value.assamCaptchaBitmap == null

    fun selectAssamPattaNumber(option: AssamOption) {
        _uiState.update { it.copy(assamPattaNumber = option, assamJamabandi = null, assamError = null) }
    }

    fun selectAssamDagNumber(option: AssamOption) {
        _uiState.update { it.copy(assamDagNumber = option, assamJamabandi = null, assamError = null) }
    }

    fun updateAssamCaptchaInput(text: String) {
        _uiState.update { it.copy(assamCaptchaInput = text) }
    }

    fun viewAssamJamabandi() {
        val s = _uiState.value
        val d = s.assamDistrict
        val sd = s.assamSubdivision
        val c = s.assamCircle
        val m = s.assamMouza
        val l = s.assamLot
        val v = s.assamVillage
        val pt = s.assamPattaType
        if (d == null || sd == null || c == null || m == null || l == null || v == null || pt == null) {
            _uiState.update { it.copy(assamError = app.getString(R.string.native_land_error_location)) }
            return
        }
        val selectedNo = if (s.assamSearchMode == AssamSearchMode.PATTA) s.assamPattaNumber else s.assamDagNumber
        if (selectedNo == null) {
            _uiState.update { it.copy(assamError = app.getString(R.string.native_land_error_select_record)) }
            return
        }
        if (s.assamCaptchaInput.isBlank()) {
            _uiState.update { it.copy(assamError = app.getString(R.string.error_enter_captcha)) }
            return
        }
        assamJob?.cancel()
        assamJob = viewModelScope.launch {
            _uiState.update { it.copy(assamLoading = true, assamError = null, assamJamabandi = null) }
            try {
                val result = AssamDharitreeApi.viewJamabandi(
                    districtLabel = d.label,
                    subdivLabel = sd.label,
                    circleLabel = c.label,
                    mouzaLabel = m.label,
                    villageLabel = v.label,
                    distCode = d.value,
                    subdivCode = sd.value,
                    cirCode = c.value,
                    mouzaCode = m.value,
                    lotNo = l.value,
                    villCode = v.value,
                    pattaType = pt.value,
                    searchMode = s.assamSearchMode,
                    pattaNo = if (s.assamSearchMode == AssamSearchMode.PATTA) selectedNo.value else "",
                    dagNo = if (s.assamSearchMode == AssamSearchMode.DAG) selectedNo.value else "",
                    captcha = s.assamCaptchaInput
                )
                _uiState.update { it.copy(assamLoading = false, assamJamabandi = result) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AssamApiException) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
                if (e.message?.contains("CAPTCHA", ignoreCase = true) == true) refreshAssamCaptcha()
            } catch (e: Exception) {
                _uiState.update { it.copy(assamLoading = false, assamError = e.message) }
            }
        }
    }

    // ---- Odisha native land records (Bhulekh Form 39-A, CAPTCHA-free) ----

    fun loadOdishaDistricts() {
        odishaJob?.cancel()
        odishaJob = viewModelScope.launch {
            _uiState.update { it.copy(odishaLoading = true, odishaError = null, odishaRor = null) }
            try {
                val list = OdishaBhulekhApi.fetchDistricts()
                _uiState.update { it.copy(odishaDistricts = list, odishaLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(odishaLoading = false, odishaError = e.message) }
            }
        }
    }

    fun selectOdishaDistrict(option: OdishaOption) {
        odishaJob?.cancel()
        odishaJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    odishaDistrict = option,
                    odishaTahasils = emptyList(), odishaTahasil = null,
                    odishaVillages = emptyList(), odishaVillage = null,
                    odishaRiCircles = emptyList(), odishaRiCircle = null,
                    odishaRecords = emptyList(), odishaRecord = null,
                    odishaRor = null, odishaLoading = true, odishaError = null
                )
            }
            try {
                val list = OdishaBhulekhApi.fetchTahasils(option.value)
                _uiState.update { it.copy(odishaTahasils = list, odishaLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(odishaLoading = false, odishaError = e.message) }
            }
        }
    }

    fun selectOdishaTahasil(option: OdishaOption) {
        val distCode = _uiState.value.odishaDistrict?.value ?: return
        odishaJob?.cancel()
        odishaJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    odishaTahasil = option,
                    odishaVillages = emptyList(), odishaVillage = null,
                    odishaRiCircles = emptyList(), odishaRiCircle = null,
                    odishaRecords = emptyList(), odishaRecord = null,
                    odishaRor = null, odishaLoading = true, odishaError = null
                )
            }
            try {
                val list = OdishaBhulekhApi.fetchVillages(distCode, option.value)
                _uiState.update { it.copy(odishaVillages = list, odishaLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(odishaLoading = false, odishaError = e.message) }
            }
        }
    }

    fun selectOdishaVillage(option: OdishaOption) {
        val distCode = _uiState.value.odishaDistrict?.value ?: return
        val tahCode = _uiState.value.odishaTahasil?.value ?: return
        odishaJob?.cancel()
        odishaJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    odishaVillage = option,
                    odishaRiCircles = emptyList(), odishaRiCircle = null,
                    odishaRecords = emptyList(), odishaRecord = null,
                    odishaSearchMode = OdishaSearchMode.KHATIYAN,
                    odishaRor = null, odishaLoading = true, odishaError = null
                )
            }
            try {
                val data = OdishaBhulekhApi.fetchVillageRecords(distCode, tahCode, option.value)
                _uiState.update {
                    it.copy(
                        odishaRiCircles = data.riCircles,
                        odishaRiCircle = data.riCircles.firstOrNull(),
                        odishaRecords = data.records,
                        odishaRecord = data.records.firstOrNull(),
                        odishaLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(odishaLoading = false, odishaError = e.message) }
            }
        }
    }

    fun selectOdishaRiCircle(option: OdishaOption) {
        _uiState.update { it.copy(odishaRiCircle = option) }
    }

    fun selectOdishaSearchMode(mode: OdishaSearchMode) {
        val s = _uiState.value
        if (s.odishaSearchMode == mode) return
        val distCode = s.odishaDistrict?.value ?: run {
            _uiState.update { it.copy(odishaSearchMode = mode) }
            return
        }
        val tahCode = s.odishaTahasil?.value ?: return
        val villCode = s.odishaVillage?.value ?: return
        odishaJob?.cancel()
        odishaJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    odishaSearchMode = mode,
                    odishaRecords = emptyList(), odishaRecord = null,
                    odishaRor = null, odishaLoading = true, odishaError = null
                )
            }
            try {
                val list = OdishaBhulekhApi.switchSearchMode(
                    distCode, tahCode, villCode, s.odishaRiCircle?.value.orEmpty(), mode
                )
                _uiState.update {
                    it.copy(
                        odishaRecords = list,
                        odishaRecord = list.firstOrNull(),
                        odishaLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(odishaLoading = false, odishaError = e.message) }
            }
        }
    }

    fun selectOdishaRecord(option: OdishaOption) {
        _uiState.update { it.copy(odishaRecord = option, odishaRor = null, odishaError = null) }
    }

    fun viewOdishaRor() {
        val s = _uiState.value
        val d = s.odishaDistrict
        val t = s.odishaTahasil
        val v = s.odishaVillage
        val r = s.odishaRecord
        if (d == null || t == null || v == null || r == null) {
            _uiState.update { it.copy(odishaError = app.getString(R.string.native_land_error_select_record)) }
            return
        }
        odishaJob?.cancel()
        odishaJob = viewModelScope.launch {
            _uiState.update { it.copy(odishaLoading = true, odishaError = null, odishaRor = null) }
            try {
                val res = OdishaBhulekhApi.viewRor(d, t, v, s.odishaRiCircle, s.odishaSearchMode, r)
                _uiState.update { it.copy(odishaLoading = false, odishaRor = res) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(odishaLoading = false, odishaError = e.message) }
            }
        }
    }

    // ---- Punjab native land records (PLRS Jamabandi, user-entered CAPTCHA) ----

    fun loadPunjabDistricts() {
        punjabJob?.cancel()
        punjabJob = viewModelScope.launch {
            _uiState.update { it.copy(punjabLoading = true, punjabError = null, punjabJamabandi = null) }
            try {
                val list = PunjabJamabandiApi.fetchDistricts()
                _uiState.update { it.copy(punjabDistricts = list, punjabLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(punjabLoading = false, punjabError = e.message) }
            }
        }
    }

    fun selectPunjabDistrict(option: PunjabOption) {
        punjabJob?.cancel()
        punjabJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    punjabDistrict = option,
                    punjabTehsils = emptyList(), punjabTehsil = null,
                    punjabVillages = emptyList(), punjabVillage = null,
                    punjabYears = emptyList(), punjabYear = null,
                    punjabKhasras = emptyList(), punjabKhasra = null,
                    punjabCaptchaBitmap = null, punjabCaptchaInput = "",
                    punjabJamabandi = null, punjabLoading = true, punjabError = null
                )
            }
            try {
                val list = PunjabJamabandiApi.fetchTehsils(option.value)
                _uiState.update { it.copy(punjabTehsils = list, punjabLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(punjabLoading = false, punjabError = e.message) }
            }
        }
    }

    fun selectPunjabTehsil(option: PunjabOption) {
        val distCode = _uiState.value.punjabDistrict?.value ?: return
        punjabJob?.cancel()
        punjabJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    punjabTehsil = option,
                    punjabVillages = emptyList(), punjabVillage = null,
                    punjabYears = emptyList(), punjabYear = null,
                    punjabKhasras = emptyList(), punjabKhasra = null,
                    punjabCaptchaBitmap = null, punjabCaptchaInput = "",
                    punjabJamabandi = null, punjabLoading = true, punjabError = null
                )
            }
            try {
                val list = PunjabJamabandiApi.fetchVillages(distCode, option.value)
                _uiState.update { it.copy(punjabVillages = list, punjabLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(punjabLoading = false, punjabError = e.message) }
            }
        }
    }

    fun selectPunjabVillage(option: PunjabOption) {
        val distCode = _uiState.value.punjabDistrict?.value ?: return
        val tehCode = _uiState.value.punjabTehsil?.value ?: return
        punjabJob?.cancel()
        punjabJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    punjabVillage = option,
                    punjabYears = emptyList(), punjabYear = null,
                    punjabKhasras = emptyList(), punjabKhasra = null,
                    punjabCaptchaBitmap = null, punjabCaptchaInput = "",
                    punjabJamabandi = null, punjabLoading = true, punjabError = null
                )
            }
            try {
                val list = PunjabJamabandiApi.fetchYears(distCode, tehCode, option.value)
                _uiState.update {
                    it.copy(
                        punjabYears = list,
                        punjabYear = list.firstOrNull(),
                        punjabLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(punjabLoading = false, punjabError = e.message) }
            }
        }
    }

    fun selectPunjabYear(option: PunjabOption) {
        _uiState.update {
            it.copy(
                punjabYear = option,
                punjabKhasras = emptyList(), punjabKhasra = null,
                punjabCaptchaBitmap = null, punjabCaptchaInput = "",
                punjabJamabandi = null, punjabError = null
            )
        }
        loadPunjabKhasras()
    }

    fun loadPunjabKhasras() {
        val s = _uiState.value
        val d = s.punjabDistrict?.value ?: return
        val t = s.punjabTehsil?.value ?: return
        val v = s.punjabVillage?.value ?: return
        val y = s.punjabYear?.value ?: return
        punjabJob?.cancel()
        punjabJob = viewModelScope.launch {
            _uiState.update {
                it.copy(punjabLoading = true, punjabCaptchaBusy = true, punjabError = null, punjabJamabandi = null)
            }
            try {
                val res = PunjabJamabandiApi.selectRegionAndLoadKhasras(d, t, v, y)
                val bmp = decodeBitmapOrNull(res.captchaBytes)
                _uiState.update {
                    it.copy(
                        punjabKhasras = res.khasraNumbers,
                        punjabKhasra = res.khasraNumbers.firstOrNull(),
                        punjabCaptchaBitmap = bmp,
                        punjabLoading = false,
                        punjabCaptchaBusy = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(punjabLoading = false, punjabCaptchaBusy = false, punjabError = e.message)
                }
            }
        }
    }

    fun selectPunjabKhasra(option: PunjabOption) {
        _uiState.update { it.copy(punjabKhasra = option, punjabJamabandi = null, punjabError = null) }
    }

    fun refreshPunjabCaptcha() {
        val khasraVal = _uiState.value.punjabKhasra?.value.orEmpty()
        viewModelScope.launch {
            _uiState.update { it.copy(punjabCaptchaBusy = true, punjabCaptchaInput = "", punjabError = null) }
            try {
                val bytes = PunjabJamabandiApi.refreshCaptcha(khasraVal)
                val bmp = decodeBitmapOrNull(bytes)
                _uiState.update {
                    it.copy(
                        punjabCaptchaBitmap = bmp,
                        punjabCaptchaBusy = false,
                        punjabError = if (bmp == null) "Could not decode Punjab CAPTCHA image." else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(punjabCaptchaBusy = false, punjabError = e.message) }
            }
        }
    }

    fun updatePunjabCaptchaInput(text: String) {
        _uiState.update { it.copy(punjabCaptchaInput = text) }
    }

    fun viewPunjabJamabandi() {
        val s = _uiState.value
        val d = s.punjabDistrict
        val t = s.punjabTehsil
        val v = s.punjabVillage
        val y = s.punjabYear
        val k = s.punjabKhasra
        if (d == null || t == null || v == null || y == null || k == null) {
            _uiState.update { it.copy(punjabError = app.getString(R.string.native_land_error_location)) }
            return
        }
        if (s.punjabCaptchaInput.isBlank()) {
            _uiState.update { it.copy(punjabError = app.getString(R.string.error_enter_captcha)) }
            return
        }
        punjabJob?.cancel()
        punjabJob = viewModelScope.launch {
            _uiState.update { it.copy(punjabLoading = true, punjabError = null, punjabJamabandi = null) }
            try {
                val res = PunjabJamabandiApi.viewJamabandi(d, t, v, y, k, s.punjabCaptchaInput)
                _uiState.update { it.copy(punjabLoading = false, punjabJamabandi = res) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(punjabLoading = false, punjabError = e.message) }
            }
        }
    }
}
