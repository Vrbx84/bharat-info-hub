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
import com.bharatinfohub.app.data.EcourtsNativeApi
import com.bharatinfohub.app.data.EducationBoard
import com.bharatinfohub.app.data.FavoriteEntry
import com.bharatinfohub.app.data.GeoRepository
import com.bharatinfohub.app.data.GovtScheme
import com.bharatinfohub.app.data.IfscApi
import com.bharatinfohub.app.data.LocalityMatchScope
import com.bharatinfohub.app.data.MandiApiException
import com.bharatinfohub.app.data.MandiNativeApi
import com.bharatinfohub.app.data.NcertBookItem
import com.bharatinfohub.app.data.NcertNativeApi
import com.bharatinfohub.app.data.PostOfficeItem
import com.bharatinfohub.app.data.PostalPinApi
import com.bharatinfohub.app.data.StateEntry
import com.bharatinfohub.app.data.ThemeMode
import com.bharatinfohub.app.data.UpBhulekhNativeApi
import com.bharatinfohub.app.data.UpDistrict
import com.bharatinfohub.app.data.UpRecordRow
import com.bharatinfohub.app.data.UpTehsil
import com.bharatinfohub.app.data.UpVillage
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

sealed interface SearchSideEffect {
    data class OpenPortal(val url: String, val copyLabelRes: Int? = null, val copyText: String? = null) : SearchSideEffect
}

class MainViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val app = application as BharatInfoHubApp
    private val prefsStore = app.preferencesStore
    private val networkMonitor = app.networkMonitor
    private val ecourtsSession = EcourtsNativeApi.Session()

    private var searchJob: Job? = null
    private var rorJob: Job? = null
    private var upTehsilsJob: Job? = null
    private var upVillagesJob: Job? = null
    private var nonUpLocalitiesJob: Job? = null
    private var ncertJob: Job? = null
    private var captchaJob: Job? = null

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
            query = savedStateHandle.get<String>(KEY_QUERY).orEmpty(),
            isOnline = networkMonitor.isOnline.value,
            mandiUsingSampleKey = MandiNativeApi.isUsingSampleKey
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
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
                if (isUp) loadUpTehsils() else loadNonUpLocalities()
            } else if (_uiState.value.activeCat == SearchCat.EDU && _uiState.value.selectedBoard.isNcert) {
                loadNcertCatalog()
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
        _uiState.update { it.copy(query = newValue) }
    }

    fun applyRecentSearch(text: String) {
        updateQuery(text)
    }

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
                pinResults = emptyList(),
                ifscResult = null,
                weatherReport = null,
                mandiResults = emptyList(),
                mandiDistrictFallback = false,
                upRows = emptyList(),
                upRor = null,
                ecourtsResult = null,
                ecourtsCaptchaInput = ""
            )
        }
        val cur = _uiState.value
        when (cat) {
            SearchCat.LAND -> {
                val st = cur.selectedState ?: return
                if (GeoRepository.isUttarPradesh(st.nameEn)) {
                    if (cur.upTehsils.isEmpty() && !cur.upTehsilsLoading) loadUpTehsils()
                } else {
                    if (cur.nonUpLocalities.isEmpty() && !cur.nonUpLocLoading) loadNonUpLocalities()
                }
            }
            SearchCat.EDU -> {
                if (cur.selectedBoard.isNcert && cur.ncertCatalog.isEmpty() && !cur.ncertLoading) {
                    loadNcertCatalog()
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
                weatherReport = null,
                mandiResults = emptyList(),
                mandiDistrictFallback = false
            )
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
                upRor = null
            )
        }
    }

    fun selectState(state: StateEntry) {
        cancelSearchAndResults()
        upTehsilsJob?.cancel()
        upVillagesJob?.cancel()
        nonUpLocalitiesJob?.cancel()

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
                upRor = null,
                nonUpLocalities = emptyList(),
                nonUpBlocks = emptyList(),
                nonUpBlock = null,
                nonUpVillage = null,
                nonUpMatchScope = LocalityMatchScope.NONE,
                nonUpError = null,
                weatherReport = null,
                mandiResults = emptyList(),
                mandiDistrictFallback = false,
                error = null,
                resultFromCache = false
            )
        }
        viewModelScope.launch { prefsStore.setLocation(state.nameEn, dist) }
        if (_uiState.value.activeCat == SearchCat.LAND) {
            if (isUp) loadUpTehsils() else loadNonUpLocalities()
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
                error = null,
                resultFromCache = false
            )
        }
        viewModelScope.launch { prefsStore.setLocation(state.nameEn, district) }
        if (_uiState.value.activeCat == SearchCat.LAND && !GeoRepository.isUttarPradesh(state.nameEn)) {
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
                upRor = null,
                error = null
            )
        }
    }

    fun selectNonUpBlock(block: String) {
        val locs = _uiState.value.nonUpLocalities
        val firstVillage = locs.firstOrNull { PostalPinApi.groupLabel(it) == block }
        _uiState.update { it.copy(nonUpBlock = block, nonUpVillage = firstVillage) }
    }

    fun selectNonUpVillage(item: PostOfficeItem) {
        _uiState.update { it.copy(nonUpVillage = item) }
    }

    fun selectBoard(board: EducationBoard) {
        _uiState.update {
            it.copy(
                selectedBoard = board,
                error = null,
                ncertError = null
            )
        }
        if (board.isNcert && _uiState.value.ncertCatalog.isEmpty() && !_uiState.value.ncertLoading) {
            loadNcertCatalog()
        }
    }

    fun selectNcertClass(classValue: Int) {
        _uiState.update {
            it.copy(ncertClass = classValue, ncertSubject = null, ncertBook = null)
        }
    }

    fun selectNcertSubject(subject: String) {
        _uiState.update {
            it.copy(ncertSubject = subject, ncertBook = null)
        }
    }

    fun selectNcertBook(book: NcertBookItem) {
        _uiState.update { it.copy(ncertBook = book) }
    }

    fun selectScheme(scheme: GovtScheme) {
        _uiState.update { it.copy(selectedScheme = scheme, error = null) }
    }

    fun updateEcourtsCaptchaInput(value: String) {
        _uiState.update { it.copy(ecourtsCaptchaInput = value) }
    }

    fun openConverter(initialValue: String = "1") {
        val clean = extractDecimalNumber(initialValue).ifEmpty { "1" }
        _uiState.update { it.copy(showConverter = true, converterInitialValue = clean) }
    }

    fun dismissConverter() {
        _uiState.update { it.copy(showConverter = false) }
    }

    fun openInfo() {
        _uiState.update { it.copy(showInfo = true) }
    }

    fun dismissInfo() {
        _uiState.update { it.copy(showInfo = false) }
    }

    fun loadUpTehsils(forceRefresh: Boolean = false) {
        val dist = _uiState.value.upDistrict ?: return
        upTehsilsJob?.cancel()
        upVillagesJob?.cancel()
        _uiState.update {
            it.copy(
                upTehsilsLoading = true,
                upTehsilsError = null,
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
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline
                )
                val first = list.firstOrNull()
                _uiState.update {
                    it.copy(
                        upTehsils = list,
                        upTehsil = first,
                        upTehsilsLoading = false,
                        upTehsilsError = null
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
                        upTehsilsError = e.message ?: "Request failed"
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
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline
                )
                _uiState.update {
                    it.copy(
                        upVillages = list,
                        upVillage = list.firstOrNull(),
                        upVillagesLoading = false,
                        upVillagesError = null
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
                        upVillagesError = e.message ?: "Request failed"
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
                nonUpMatchScope = LocalityMatchScope.NONE
            )
        }
        nonUpLocalitiesJob = viewModelScope.launch {
            try {
                val res = PostalPinApi.localitiesForDistrictDetailed(
                    stateNameEn = state.nameEn,
                    districtNameEn = dist,
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline
                )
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
                        resultFromCache = res.fromCache
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        nonUpLocLoading = false,
                        nonUpError = e.message ?: "Failed to load localities"
                    )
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
                    forceRefresh = forceRefresh,
                    allowStaleOffline = !forceRefresh && !_uiState.value.isOnline
                )
                _uiState.update {
                    it.copy(
                        ncertCatalog = res.data,
                        ncertLoading = false,
                        resultFromCache = res.fromCache,
                        ncertError = if (res.data.isEmpty()) UiError.Res(R.string.ncert_error_empty) else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        ncertLoading = false,
                        ncertError = e.message?.let { msg -> UiError.Text(msg) }
                            ?: UiError.Res(R.string.ncert_error_fetch)
                    )
                }
            }
        }
    }

    fun loadEcourtsCaptcha() {
        captchaJob?.cancel()
        _uiState.update {
            it.copy(
                ecourtsCaptchaBusy = true,
                ecourtsCaptchaDecodeError = false,
                error = null
            )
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
                        error = e.message?.let { msg -> UiError.Text(msg) }
                            ?: UiError.Res(R.string.error_captcha_load)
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
                        resultFromCache = res.fromCache
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        rorLoading = false,
                        error = e.message?.let { msg -> UiError.Text(msg) }
                            ?: UiError.Res(R.string.error_up_server)
                    )
                }
            }
        }
    }

    /** Refreshes the currently active tab bypassing TTL and HTTP caches. */
    fun refreshActive(onSideEffect: (SearchSideEffect) -> Unit = {}) {
        val s = _uiState.value
        _uiState.update { it.copy(isRefreshing = true) }
        when (s.activeCat) {
            SearchCat.LAND -> {
                val st = s.selectedState
                if (st != null && GeoRepository.isUttarPradesh(st.nameEn)) {
                    if (s.query.isNotBlank() && s.upVillage != null) {
                        executeSearch(forceRefresh = true, onSideEffect = onSideEffect)
                    } else {
                        loadUpTehsils(forceRefresh = true)
                    }
                } else {
                    loadNonUpLocalities(forceRefresh = true)
                }
            }
            SearchCat.EDU -> {
                if (s.selectedBoard.isNcert) loadNcertCatalog(forceRefresh = true)
            }
            SearchCat.WEATHER -> executeSearch(forceRefresh = true, onSideEffect = onSideEffect)
            SearchCat.PIN_IFSC -> {
                if (s.query.isNotBlank()) executeSearch(forceRefresh = true, onSideEffect = onSideEffect)
            }
            SearchCat.COURT -> loadEcourtsCaptcha()
            SearchCat.GOVT -> Unit
        }
        _uiState.update { it.copy(isRefreshing = false) }
    }

    fun executeSearch(
        forceRefresh: Boolean = false,
        onSideEffect: (SearchSideEffect) -> Unit
    ) {
        val s = _uiState.value
        val q = s.query.trim()
        searchJob?.cancel()
        rorJob?.cancel()
        _uiState.update { it.copy(error = null, resultFromCache = false) }

        val allowStale = !forceRefresh && !s.isOnline

        when (s.activeCat) {
            SearchCat.PIN_IFSC -> {
                when (s.pinSubMode) {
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
                                        resultFromCache = res.fromCache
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
            }

            SearchCat.WEATHER -> {
                val stateName = s.selectedState?.nameEn.orEmpty()
                if (s.weatherSubMode == WeatherSubMode.MANDI) {
                    _uiState.update {
                        it.copy(
                            loading = true,
                            weatherReport = null,
                            mandiResults = emptyList(),
                            mandiDistrictFallback = false
                        )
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
                                    resultFromCache = res.fromCache,
                                    error = if (res.rows.isEmpty()) UiError.Res(R.string.mandi_no_rates) else null
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: MandiApiException) {
                            _uiState.update {
                                it.copy(loading = false, error = UiError.Mandi(e.kind, e.httpCode))
                            }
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
                                    resultFromCache = res.fromCache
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
                    _uiState.update { it.copy(loading = true, upRows = emptyList(), upRor = null) }
                    searchJob = viewModelScope.launch {
                        try {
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
                } else {
                    val portal = com.bharatinfohub.app.data.StatePortals.byState[st.nameEn] ?: return
                    val clip = listOfNotNull(
                        q.takeIf { it.isNotEmpty() },
                        s.nonUpVillage?.name,
                        s.nonUpBlock,
                        s.selectedDistrict.takeIf { it.isNotBlank() },
                        st.nameEn
                    ).joinToString(", ")
                    onSideEffect(
                        SearchSideEffect.OpenPortal(
                            url = portal.landUrl,
                            copyLabelRes = R.string.clip_label_location_query,
                            copyText = clip.takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            SearchCat.EDU -> {
                if (s.selectedBoard.isNcert) {
                    loadNcertCatalog(forceRefresh = forceRefresh)
                } else {
                    onSideEffect(
                        SearchSideEffect.OpenPortal(
                            url = s.selectedBoard.resultUrl,
                            copyLabelRes = R.string.clip_label_query,
                            copyText = q.takeIf { it.isNotEmpty() }
                        )
                    )
                }
            }

            SearchCat.COURT -> {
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
                onSideEffect(
                    SearchSideEffect.OpenPortal(
                        url = s.selectedScheme.url,
                        copyLabelRes = R.string.clip_label_app_no,
                        copyText = q.takeIf { it.isNotEmpty() }
                    )
                )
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
}
