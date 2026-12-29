package com.bharatinfohub.app.data

/**
 * 100% offline Pan-India regional land area converter.
 * All conversions go through square meters (1 Hectare = 10,000 m²).
 */
enum class LandUnit(val labelEn: String, val labelHi: String, val sqMeters: Double) {
    HECTARE("Hectare", "हेक्टेयर", 10_000.0),
    ACRE("Acre", "एकड़", 4_046.8564224),
    SQ_METER("Sq. Meter", "वर्ग मीटर", 1.0),
    SQ_FEET("Sq. Feet", "वर्ग फुट", 0.09290304),
    UP_BIGHA("Bigha (UP/Pucca)", "बीघा (UP/पक्का)", 2_529.285264),
    UP_BISWA("Biswa (UP)", "बिस्वा (UP)", 126.4642632),
    BIHAR_KATHA("Katha (Bihar)", "कट्ठा (बिहार)", 126.441),
    WB_KATHA("Katha (WB)", "कट्ठा (प. बंगाल)", 66.8902),
    MP_BIGHA("Bigha (MP/RJ)", "बीघा (MP/RJ)", 1_114.83648),
    PUNJAB_KANAL("Kanal (PB/HR/JK)", "कनाल (PB/HR/JK)", 505.857),
    PUNJAB_MARLA("Marla (PB/HR/JK)", "मरला (PB/HR/JK)", 25.29285),
    GUNTHA("Guntha (MH/KA/GJ)", "गुंठा (MH/KA/GJ)", 101.17141),
    CENT("Cent (TN/KL/AP)", "सेंट (TN/KL/AP)", 40.468564224),
    GROUND("Ground (TN)", "ग्राउंड (TN)", 222.967296)
}

object LandUnitConverter {
    fun convert(value: Double, from: LandUnit, to: LandUnit): Double {
        if (!value.isFinite() || value < 0) return 0.0
        val sqm = value * from.sqMeters
        return sqm / to.sqMeters
    }

    fun convertAll(value: Double, from: LandUnit): List<Pair<LandUnit, Double>> =
        LandUnit.entries.map { it to convert(value, from, it) }
}
