package com.bharatinfohub.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.KeyFactory
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

data class EciVoterState(
    val stateCd: String,
    val stateName: String,
    val stateNameHindi: String
) {
    fun displayName(isHindi: Boolean): String =
        if (isHindi && stateNameHindi.isNotBlank()) stateNameHindi else stateName
}

data class EciCaptcha(
    val id: String,
    val imageBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is EciCaptcha && id == other.id && imageBytes.contentEquals(other.imageBytes))

    override fun hashCode(): Int = 31 * id.hashCode() + imageBytes.contentHashCode()
}

data class EciVoterRecord(
    val epicNumber: String,
    val nameEn: String,
    val nameHi: String,
    val relativeEn: String,
    val relativeHi: String,
    val relationType: String,
    val age: String,
    val gender: String,
    val stateCd: String,
    val stateName: String,
    val district: String,
    val acNumber: String,
    val assemblyName: String,
    val pcNumber: String,
    val parliamentName: String,
    val partNumber: String,
    val partName: String,
    val partSerialNumber: String,
    val pollingStation: String,
    val pollingDate: String
)

data class EciSearchOutcome(
    val records: List<EciVoterRecord> = emptyList(),
    val errorMessage: String? = null,
    val isCaptchaError: Boolean = false
)

/**
 * Native client for Election Commission of India (ECI) public electoral roll EPIC search.
 *
 * Verified 2026 gateway contract (`electoralsearch.eci.gov.in` -> `gateway-voters.eci.gov.in`):
 *  - Zero external dependencies; uses existing [HttpPool] OkHttp client and pure-Kotlin [Base64Codec].
 *  - Strict system TLS only (`*.eci.gov.in` uses GoDaddy CA trusted by Android system store).
 *    Never installs a trust-all TrustManager or bypasses hostname verification.
 *  - No CAPTCHA bypass: decrypts the official ECI JPEG captcha envelope solely to render it
 *    natively for manual user entry.
 *  - Hybrid payload encryption uses explicit `MGF1ParameterSpec.SHA256` for RSA-OAEP so Android
 *    matches browser WebCrypto byte-for-byte.
 */
object EciVoterNativeApi {
    private const val BASE_URL = "https://gateway-voters.eci.gov.in"
    private const val ORIGIN = "https://electoralsearch.eci.gov.in"
    private const val REFERER = "https://electoralsearch.eci.gov.in/"
    private const val APP_NAME = "ELECTORAL-SEARCH"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private const val STATES_PATH = "/api/v1/common/states"
    private const val CAPTCHA_PATH = "/api/v1/captcha-service/getCaptcha/sir"
    private const val SEARCH_PATH = "/api/v1/elastic/search-by-epic-from-national-display-v1"

    private const val STATES_CACHE_KEY = "eci_voter_states_v1"
    private const val FRESH_STATES_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val STALE_STATES_TTL_MS = 30L * 24L * 60L * 60L * 1000L
    private const val MAX_RETRIES = 2

    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val AES_KEY_LEN = 32

    private const val CAPTCHA_KEY_OBF =
        "SFfIO0YsOlOKawZe855n97lc4tcPkj7WWsi38yNWpalLBLZzQdkqHWYbZ0=GhSJk2raUo"

    private const val SEARCH_RSA_SPKI_B64 =
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEArb7++BxL/YN8OIln+6FL" +
            "9Gnw5DNmQ/VFZXss+J+TuQyJc891JbqbijxYQNEin2c2u+CnpXpoGQ/1gUSzDMJe" +
            "NS3sNSlIUykp2dt7xIm/cmV4sZ/c769vCxVRosMfRaZJnBAah+m1X26lEhnOo0wp" +
            "AB9Txr8RIyBe6h7PiQWykeJeh6UacOBBX28kgkq7+vJhW8HgB38lt32XRocznRYw" +
            "S9LqR7ZweFmQhTr1+EGrqiEKCOCxMYgHR2SQckb96hZ9kWzfzeun4bUO5oXKJciL" +
            "kiS1IgKieADEvYLgu129ZIpn1H+8H+8ikNNVETqEDDMtqcQcQmWppJvcWHaXAs+f8QIDAQAB"

    private val epicAllowedRe = Regex("^[A-Z0-9/]{6,20}$")
    private val epicStripRe = Regex("[^A-Z0-9/]")
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val secureRandom = SecureRandom()
    private val statesMemCache = TtlCache<List<EciVoterState>>(FRESH_STATES_TTL_MS, maxEntries = 2)

    private val captchaAesKey: ByteArray by lazy {
        val raw = Base64Codec.decode(CAPTCHA_KEY_OBF.substring(15, 59))
        require(raw.size == AES_KEY_LEN) { "Invalid ECI captcha AES key length: ${raw.size}" }
        raw
    }

    private val searchPublicKey: PublicKey by lazy {
        val der = Base64Codec.decode(SEARCH_RSA_SPKI_B64)
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
    }

    private val httpClient: OkHttpClient by lazy {
        HttpPool.client.newBuilder()
            .cache(null)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Uppercases EPIC and removes spaces and non-alphanumeric separators (keeps `/`). */
    fun normalizeEpic(input: String): String =
        input.uppercase().replace(epicStripRe, "")

    /** Valid EPIC format: 6..20 chars from `[A-Z0-9/]` containing at least 1 digit. */
    fun isValidEpic(input: String): Boolean {
        val epic = normalizeEpic(input)
        return epicAllowedRe.matches(epic) && epic.any { it.isDigit() }
    }

    /** Decrypts the `data` Base64 AES-256-GCM envelope (`iv[12] + ciphertext + tag[16]`). */
    fun decryptCaptchaEnvelope(envelopeB64: String, keyBytes: ByteArray = captchaAesKey): String {
        val combined = Base64Codec.decode(envelopeB64.trim())
        require(combined.size > GCM_IV_LEN + (GCM_TAG_BITS / 8)) {
            "Malformed ECI captcha envelope"
        }
        val iv = combined.copyOfRange(0, GCM_IV_LEN)
        val cipherTextAndTag = combined.copyOfRange(GCM_IV_LEN, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        return String(cipher.doFinal(cipherTextAndTag), Charsets.UTF_8)
    }

    /**
     * Encrypts the plain EPIC search JSON payload using hybrid AES-256-GCM +
     * RSA-2048-OAEP (explicit SHA-256 MGF1 to match browser WebCrypto).
     */
    fun encryptSearchPayload(
        plainJson: String,
        publicKey: PublicKey = searchPublicKey
    ): String {
        val aesKey = ByteArray(AES_KEY_LEN).also(secureRandom::nextBytes)
        val iv = ByteArray(GCM_IV_LEN).also(secureRandom::nextBytes)

        val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
        aesCipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(aesKey, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        val encryptedPayload = aesCipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        // Critical: specify MGF1ParameterSpec.SHA256 explicitly (Android defaults MGF1 to SHA-1).
        val oaepParams = OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT
        )
        val rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsaCipher.init(Cipher.ENCRYPT_MODE, publicKey, oaepParams)
        val encryptedKey = rsaCipher.doFinal(aesKey)

        return JSONObject().apply {
            put("encryptedPayload", Base64Codec.encode(encryptedPayload))
            put("encryptedKey", Base64Codec.encode(encryptedKey))
            put("iv", Base64Codec.encode(iv))
        }.toString()
    }

    fun buildSearchPlainJson(
        epic: String,
        stateCd: String?,
        captchaId: String,
        captchaData: String
    ): String = JSONObject().apply {
        put("isPortal", true)
        put("epicNumber", normalizeEpic(epic))
        if (!stateCd.isNullOrBlank()) {
            put("stateCd", stateCd.trim())
        }
        put("captchaId", captchaId.trim())
        put("captchaData", captchaData.trim())
        put("securityKey", "na")
        put("eSEARCHYNEFjd3S", "1021")
    }.toString()

    fun parseStates(rawJson: String): List<EciVoterState> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        val arr = try {
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("data") ?: obj.optJSONArray("states") ?: return emptyList()
            }
        } catch (_: JSONException) {
            return emptyList()
        }
        val out = ArrayList<EciVoterState>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val code = obj.optClean("stateCd")
            val name = obj.optClean("stateName")
            if (code.isEmpty() || name.isEmpty()) continue
            out.add(
                EciVoterState(
                    stateCd = code,
                    stateName = name,
                    stateNameHindi = obj.optClean("stateNameHindi")
                )
            )
        }
        return out
    }

    fun parseCaptchaJson(decryptedJson: String): EciCaptcha {
        val obj = try {
            JSONObject(decryptedJson.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed ECI captcha JSON")
        }
        val id = obj.optClean("id")
        val rawImage = obj.optClean("captcha")
        if (id.isEmpty() || rawImage.isEmpty()) {
            val msg = obj.optClean("message").ifEmpty { "ECI captcha unavailable" }
            throw IllegalStateException(msg)
        }
        val b64 = rawImage.substringAfter("base64,", missingDelimiterValue = rawImage).trim()
        val bytes = Base64Codec.decode(b64)
        if (bytes.size < 16) throw IllegalStateException("Empty ECI captcha image")
        return EciCaptcha(id = id, imageBytes = bytes)
    }

    fun parseSearchResponse(rawJson: String, httpCode: Int = 200): EciSearchOutcome {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return if (httpCode in 200..299) {
                EciSearchOutcome(records = emptyList())
            } else {
                EciSearchOutcome(
                    errorMessage = "ECI gateway HTTP $httpCode",
                    isCaptchaError = httpCode in listOf(400, 401, 403)
                )
            }
        }
        if (trimmed.startsWith("[")) {
            val arr = try {
                JSONArray(trimmed)
            } catch (_: JSONException) {
                return EciSearchOutcome(errorMessage = "Malformed response from ECI gateway")
            }
            return EciSearchOutcome(records = parseRecordArray(arr))
        }
        val obj = try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            return EciSearchOutcome(errorMessage = "Malformed response from ECI gateway")
        }
        val nested = obj.optJSONArray("content") ?: obj.optJSONArray("data")
        if (nested != null && httpCode in 200..299) {
            return EciSearchOutcome(records = parseRecordArray(nested))
        }
        val msg = obj.optClean("message")
            .ifEmpty { obj.optClean("error") }
            .ifEmpty { obj.optClean("status") }
        if (msg.isNotEmpty() || httpCode !in 200..299) {
            val err = msg.ifEmpty { "ECI gateway HTTP $httpCode" }
            val isCaptcha = httpCode in listOf(400, 401, 403) ||
                err.contains("captcha", ignoreCase = true) ||
                err.contains("invalid code", ignoreCase = true) ||
                err.contains("expired", ignoreCase = true)
            return EciSearchOutcome(errorMessage = err, isCaptchaError = isCaptcha)
        }
        return EciSearchOutcome(records = emptyList())
    }

    private fun parseRecordArray(arr: JSONArray): List<EciVoterRecord> {
        val out = ArrayList<EciVoterRecord>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val c = item.optJSONObject("content") ?: item
            val epic = c.optClean("epicNumber").ifEmpty { c.optClean("epicNo") }
            val nameEn = c.optClean("fullName").ifEmpty {
                joinName(c.optClean("applicantFirstName"), c.optClean("applicantLastName"))
            }
            val nameHi = c.optClean("fullNameL1").ifEmpty {
                joinName(c.optClean("applicantFirstNameL1"), c.optClean("applicantLastNameL1"))
            }
            val relEn = c.optClean("relativeFullName").ifEmpty {
                joinName(c.optClean("relationName"), c.optClean("relationLName"))
            }
            val relHi = c.optClean("relativeFullNameL1").ifEmpty {
                joinName(c.optClean("relationNameL1"), c.optClean("relationLNameL1"))
            }
            if (epic.isEmpty() && nameEn.isEmpty() && nameHi.isEmpty()) continue
            out.add(
                EciVoterRecord(
                    epicNumber = epic,
                    nameEn = nameEn,
                    nameHi = nameHi,
                    relativeEn = relEn,
                    relativeHi = relHi,
                    relationType = c.optClean("relationType"),
                    age = c.optClean("age"),
                    gender = c.optClean("gender"),
                    stateCd = c.optClean("stateCd"),
                    stateName = c.optClean("stateName"),
                    district = c.optClean("districtValue").ifEmpty { c.optClean("district") },
                    acNumber = c.optClean("acNumber"),
                    assemblyName = c.optClean("asmblyName").ifEmpty { c.optClean("assemblyName") },
                    pcNumber = c.optClean("prlmntNo").ifEmpty { c.optClean("pcNumber") },
                    parliamentName = c.optClean("prlmntName").ifEmpty { c.optClean("parliamentName") },
                    partNumber = c.optClean("partNumber"),
                    partName = c.optClean("partName"),
                    partSerialNumber = c.optClean("partSerialNumber"),
                    pollingStation = c.optClean("psbuildingName").ifEmpty { c.optClean("psBuildingName") },
                    pollingDate = c.optClean("pollingDate")
                )
            )
        }
        return out
    }

    private fun joinName(first: String, last: String): String =
        listOf(first, last).filter { it.isNotBlank() }.joinToString(" ")

    private fun JSONObject.optClean(key: String): String {
        if (!has(key) || isNull(key)) return ""
        val raw = optString(key, "").trim()
        return if (raw.equals("null", ignoreCase = true)) "" else raw
    }

    private fun Request.Builder.withEciHeaders(): Request.Builder = this
        .header("Origin", ORIGIN)
        .header("Referer", REFERER)
        .header("Accept", "application/json, text/plain, */*")
        .header("applicationName", APP_NAME)
        .header("appName", APP_NAME)
        .header("channelidobo", APP_NAME)
        .header("User-Agent", UA)

    private fun getRaw(path: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(BASE_URL + path)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .withEciHeaders()
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            return resp.code to (resp.body?.string().orEmpty())
        }
    }

    private suspend fun getWithRetry(path: String): String {
        var lastError: Exception? = null
        repeat(MAX_RETRIES + 1) { attempt ->
            try {
                val (code, body) = getRaw(path)
                if (code in 200..299) return body
                val msg = runCatching { JSONObject(body).optClean("message") }.getOrNull().orEmpty()
                val ex = IllegalStateException(msg.ifEmpty { "ECI gateway HTTP $code" })
                if (code !in 500..599) throw ex
                lastError = ex
            } catch (e: IOException) {
                lastError = e
            }
            if (attempt < MAX_RETRIES) delay(400L * (attempt + 1))
        }
        throw lastError ?: IllegalStateException("ECI gateway unreachable")
    }

    /** Loads ECI state list from memory cache, [DiskJsonCache] (7d fresh / 30d stale), or live API. */
    suspend fun fetchStates(
        forceRefresh: Boolean = false,
        allowStaleOffline: Boolean = false
    ): List<EciVoterState> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            statesMemCache.get(STATES_CACHE_KEY)?.let { return@withContext it }
            DiskJsonCache.getInstance()
                ?.get(STATES_CACHE_KEY, FRESH_STATES_TTL_MS, allowStale = false)
                ?.let { hit ->
                    val parsed = parseStates(hit.payload)
                    if (parsed.isNotEmpty()) {
                        statesMemCache.put(STATES_CACHE_KEY, parsed)
                        return@withContext parsed
                    }
                }
        }
        try {
            val raw = getWithRetry(STATES_PATH)
            val parsed = parseStates(raw)
            if (parsed.isEmpty()) throw IllegalStateException("ECI states list was empty")
            statesMemCache.put(STATES_CACHE_KEY, parsed)
            DiskJsonCache.getInstance()?.put(STATES_CACHE_KEY, raw)
            parsed
        } catch (e: Exception) {
            if (allowStaleOffline) {
                DiskJsonCache.getInstance()
                    ?.get(STATES_CACHE_KEY, STALE_STATES_TTL_MS, allowStale = true)
                    ?.let { hit ->
                        val parsed = parseStates(hit.payload)
                        if (parsed.isNotEmpty()) return@withContext parsed
                    }
                statesMemCache.getWithMeta(STATES_CACHE_KEY, allowStale = true)?.let {
                    return@withContext it.value
                }
            }
            throw e
        }
    }

    /** Fetches and decrypts the official ECI JPEG captcha envelope for manual user entry. */
    suspend fun fetchCaptcha(): EciCaptcha = withContext(Dispatchers.IO) {
        val raw = getWithRetry(CAPTCHA_PATH)
        val outer = try {
            JSONObject(raw.trim())
        } catch (_: JSONException) {
            throw IllegalStateException("Malformed ECI captcha envelope response")
        }
        val data = outer.optClean("data")
        if (data.isEmpty()) {
            val msg = outer.optClean("message").ifEmpty { "ECI captcha response missing data" }
            throw IllegalStateException(msg)
        }
        val decrypted = decryptCaptchaEnvelope(data)
        parseCaptchaJson(decrypted)
    }

    /** Encrypts and submits an EPIC search request with the user-entered captcha. */
    suspend fun searchByEpic(
        rawEpic: String,
        stateCd: String?,
        captchaId: String,
        captchaInput: String
    ): EciSearchOutcome = withContext(Dispatchers.IO) {
        val epic = normalizeEpic(rawEpic)
        if (!isValidEpic(epic)) {
            return@withContext EciSearchOutcome(errorMessage = "Enter a valid EPIC number.")
        }
        val cleanCaptcha = captchaInput.trim()
        if (cleanCaptcha.isEmpty()) {
            return@withContext EciSearchOutcome(
                errorMessage = "Enter the captcha code.",
                isCaptchaError = true
            )
        }
        if (captchaId.isBlank()) {
            return@withContext EciSearchOutcome(
                errorMessage = "Captcha expired. Please refresh and try again.",
                isCaptchaError = true
            )
        }
        val plain = buildSearchPlainJson(epic, stateCd, captchaId, cleanCaptcha)
        val envelope = encryptSearchPayload(plain)
        val req = Request.Builder()
            .url(BASE_URL + SEARCH_PATH)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .withEciHeaders()
            .post(envelope.toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            parseSearchResponse(body, httpCode = resp.code)
        }
    }
}
