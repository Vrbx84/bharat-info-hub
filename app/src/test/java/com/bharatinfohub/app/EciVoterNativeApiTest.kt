package com.bharatinfohub.app

import com.bharatinfohub.app.data.Base64Codec
import com.bharatinfohub.app.data.EciVoterNativeApi
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

class EciVoterNativeApiTest {

    @Test
    fun normalizeAndValidateEpic() {
        assertEquals("ABC1234567", EciVoterNativeApi.normalizeEpic(" abc-123 4567 "))
        assertEquals("UP/12/345/67890", EciVoterNativeApi.normalizeEpic("up/12/345/67890"))

        assertTrue(EciVoterNativeApi.isValidEpic("ABC1234567"))
        assertTrue(EciVoterNativeApi.isValidEpic("up/12/345/67890"))
        assertTrue(EciVoterNativeApi.isValidEpic("S12345"))

        assertFalse(EciVoterNativeApi.isValidEpic(""))
        assertFalse(EciVoterNativeApi.isValidEpic("ABC12"))           // too short
        assertFalse(EciVoterNativeApi.isValidEpic("ABCDEFGH"))        // no digits
        assertFalse(EciVoterNativeApi.isValidEpic("A".repeat(20) + "1")) // too long
    }

    @Test
    fun captchaEnvelopeRoundTripsWithAes256Gcm() {
        val keyLiteral = "SFfIO0YsOlOKawZe855n97lc4tcPkj7WWsi38yNWpalLBLZzQdkqHWYbZ0=GhSJk2raUo"
        val keyBytes = Base64Codec.decode(keyLiteral.substring(15, 59))
        assertEquals(32, keyBytes.size)

        val inner = """{"status":"Success","statusCode":200,"message":"OK","id":"cap-99","captcha":"data:image/jpeg;base64,${Base64Codec.encode(ByteArray(32) { it.toByte() })}"}"""
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(inner.toByteArray(Charsets.UTF_8))
        val envB64 = Base64Codec.encode(iv + ct)

        val decrypted = EciVoterNativeApi.decryptCaptchaEnvelope(envB64)
        assertEquals(inner, decrypted)

        val captcha = EciVoterNativeApi.parseCaptchaJson(decrypted)
        assertEquals("cap-99", captcha.id)
        assertArrayEquals(ByteArray(32) { it.toByte() }, captcha.imageBytes)
    }

    @Test
    fun encryptSearchPayloadProducesValidShapeAndDecryptsWithOaepSha256() {
        val plain = EciVoterNativeApi.buildSearchPlainJson(
            epic = "abc 1234567",
            stateCd = "S24",
            captchaId = "cid-42",
            captchaData = "AbCd1"
        )
        val plainObj = JSONObject(plain)
        assertTrue(plainObj.getBoolean("isPortal"))
        assertEquals("ABC1234567", plainObj.getString("epicNumber"))
        assertEquals("S24", plainObj.getString("stateCd"))
        assertEquals("cid-42", plainObj.getString("captchaId"))
        assertEquals("AbCd1", plainObj.getString("captchaData"))
        assertEquals("na", plainObj.getString("securityKey"))
        assertEquals("1021", plainObj.getString("eSEARCHYNEFjd3S"))

        // 1. Validate envelope shape with real production ECI RSA-2048 public key.
        val prodEnvelope = JSONObject(EciVoterNativeApi.encryptSearchPayload(plain))
        val iv = Base64Codec.decode(prodEnvelope.getString("iv"))
        val encryptedKey = Base64Codec.decode(prodEnvelope.getString("encryptedKey"))
        val encryptedPayload = Base64Codec.decode(prodEnvelope.getString("encryptedPayload"))
        assertEquals(12, iv.size)
        assertEquals(256, encryptedKey.size)
        assertTrue(encryptedPayload.size > 16)

        // 2. Full encrypt -> decrypt round-trip verifying explicit MGF1ParameterSpec.SHA256.
        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val kp = kpg.generateKeyPair()
        val testEnvelope = JSONObject(EciVoterNativeApi.encryptSearchPayload(plain, kp.public))

        val rsaDec = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsaDec.init(
            Cipher.DECRYPT_MODE,
            kp.private,
            OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)
        )
        val recoveredAesKey = rsaDec.doFinal(Base64Codec.decode(testEnvelope.getString("encryptedKey")))
        assertEquals(32, recoveredAesKey.size)

        val aesDec = Cipher.getInstance("AES/GCM/NoPadding")
        aesDec.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(recoveredAesKey, "AES"),
            GCMParameterSpec(128, Base64Codec.decode(testEnvelope.getString("iv")))
        )
        val recoveredPlain = String(
            aesDec.doFinal(Base64Codec.decode(testEnvelope.getString("encryptedPayload"))),
            Charsets.UTF_8
        )
        assertEquals(plain, recoveredPlain)
    }

    @Test
    fun parseStatesReadsValidAndRejectsMalformed() {
        val raw = """
            [
              {"stateCd":"S24","stateName":"Uttar Pradesh","stateNameHindi":"उत्तर प्रदेश"},
              {"stateCd":"U05","stateName":"NCT OF Delhi","stateNameHindi":"दिल्ली"},
              {"stateCd":"","stateName":"Missing Code","stateNameHindi":""}
            ]
        """.trimIndent()
        val states = EciVoterNativeApi.parseStates(raw)
        assertEquals(2, states.size)
        assertEquals("S24", states[0].stateCd)
        assertEquals("Uttar Pradesh", states[0].displayName(isHindi = false))
        assertEquals("उत्तर प्रदेश", states[0].displayName(isHindi = true))
        assertTrue(EciVoterNativeApi.parseStates("not-json").isEmpty())
    }

    @Test
    fun parseCaptchaJsonSupportsPlainBase64AndRejectsMissingFields() {
        val bytes = ByteArray(24) { (it + 1).toByte() }
        val json = """{"id":"id-7","captcha":"${Base64Codec.encode(bytes)}"}"""
        val cap = EciVoterNativeApi.parseCaptchaJson(json)
        assertEquals("id-7", cap.id)
        assertArrayEquals(bytes, cap.imageBytes)

        var threw = false
        try {
            EciVoterNativeApi.parseCaptchaJson("""{"status":"Error","message":"Try again"}""")
        } catch (e: IllegalStateException) {
            threw = e.message == "Try again"
        }
        assertTrue(threw)
    }

    @Test
    fun parseSearchResponseHandlesSuccessFallbacksAndCaptchaErrors() {
        val successJson = """
            [
              {
                "content": {
                  "epicNumber": "ABC1234567",
                  "applicantFirstName": "RAMESH",
                  "applicantLastName": "SHARMA",
                  "applicantFirstNameL1": "रमेश",
                  "applicantLastNameL1": "शर्मा",
                  "relationName": "SURESH",
                  "relationLName": "SHARMA",
                  "relationNameL1": "सुरेश",
                  "relationLNameL1": "शर्मा",
                  "relationType": "FTHR",
                  "age": "42",
                  "gender": "M",
                  "stateCd": "S24",
                  "stateName": "Uttar Pradesh",
                  "districtValue": "PRATAPGARH",
                  "acNumber": "249",
                  "asmblyName": "Patti",
                  "prlmntNo": "39",
                  "prlmntName": "Pratapgarh",
                  "partNumber": "112",
                  "partName": "Kansapatti",
                  "partSerialNumber": "54",
                  "psBuildingName": "Primary School Kansapatti",
                  "pollingDate": "2024-05-25"
                }
              }
            ]
        """.trimIndent()

        val ok = EciVoterNativeApi.parseSearchResponse(successJson, httpCode = 200)
        assertEquals(null, ok.errorMessage)
        assertFalse(ok.isCaptchaError)
        assertEquals(1, ok.records.size)
        val r = ok.records.first()
        assertEquals("ABC1234567", r.epicNumber)
        assertEquals("RAMESH SHARMA", r.nameEn)
        assertEquals("रमेश शर्मा", r.nameHi)
        assertEquals("SURESH SHARMA", r.relativeEn)
        assertEquals("सुरेश शर्मा", r.relativeHi)
        assertEquals("FTHR", r.relationType)
        assertEquals("42", r.age)
        assertEquals("M", r.gender)
        assertEquals("PRATAPGARH", r.district)
        assertEquals("Uttar Pradesh", r.stateName)
        assertEquals("249", r.acNumber)
        assertEquals("Patti", r.assemblyName)
        assertEquals("39", r.pcNumber)
        assertEquals("Pratapgarh", r.parliamentName)
        assertEquals("112", r.partNumber)
        assertEquals("Kansapatti", r.partName)
        assertEquals("54", r.partSerialNumber)
        assertEquals("Primary School Kansapatti", r.pollingStation)
        assertEquals("2024-05-25", r.pollingDate)

        val err = EciVoterNativeApi.parseSearchResponse(
            """{"message":"Invalid Captcha"}""",
            httpCode = 400
        )
        assertEquals("Invalid Captcha", err.errorMessage)
        assertTrue(err.isCaptchaError)
        assertTrue(err.records.isEmpty())

        val empty = EciVoterNativeApi.parseSearchResponse("[]", httpCode = 200)
        assertEquals(null, empty.errorMessage)
        assertTrue(empty.records.isEmpty())
    }
}
