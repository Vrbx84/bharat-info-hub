package com.bharatinfohub.app.data

import java.net.URI
import java.util.Locale

data class StatePortalInfo(
    val stateEn: String,
    val landPortalName: String,
    val landUrl: String,
    val mapUrl: String? = null,
    val edistrictUrl: String? = null,
    val boardName: String? = null,
    val boardUrl: String? = null,
    val hasNativeLandApi: Boolean = false
)

data class EducationBoard(
    val id: String,
    val nameEn: String,
    val nameHi: String,
    val resultUrl: String,
    val portalUrl: String,
    val isNcert: Boolean = false
)

data class GovtScheme(
    val id: String,
    val titleHi: String,
    val titleEn: String,
    val descHi: String,
    val descEn: String,
    val url: String
)

/**
 * Audited official portal directory covering ALL 28 States + 8 UTs (2026 domains).
 * Used via the built-in HTTPS-only In-App Portal Viewer (WebView) whenever a portal
 * is CAPTCHA/session-locked without a public JSON API.
 */
object StatePortals {
    val byState: Map<String, StatePortalInfo> = mapOf(
        "Andaman and Nicobar Islands (UT)" to StatePortalInfo("Andaman and Nicobar Islands (UT)", "Dweep Bhoomi (Form-F — Native)", "https://dweepbhoomi.andamannicobar.gov.in/RORView.php", edistrictUrl = "https://edistrict.andaman.gov.in/", hasNativeLandApi = true),
        "Andhra Pradesh" to StatePortalInfo("Andhra Pradesh", "MeeBhoomi (Adangal / 1-B)", "https://meebhoomi.ap.gov.in/", mapUrl = "https://meebhoomi.ap.gov.in/", edistrictUrl = "https://gramawardsachivalayam.ap.gov.in/", boardName = "BSEAP", boardUrl = "https://www.bse.ap.gov.in/"),
        "Arunachal Pradesh" to StatePortalInfo("Arunachal Pradesh", "LISA Arunachal Land Records", "https://lisa.arunachal.gov.in/", edistrictUrl = "https://eservice.arunachal.gov.in/"),
        "Assam" to StatePortalInfo("Assam", "Dharitree / ILRMS (Jamabandi — Native)", "https://landhub.assam.gov.in/jamabandiLanguage/index.php/Welcome/SelectLOC", edistrictUrl = "https://edistrict.assam.gov.in/", boardName = "ASSEB (SEBA / AHSEC)", boardUrl = "https://ahsec.assam.gov.in/", hasNativeLandApi = true),
        "Bihar" to StatePortalInfo("Bihar", "Bihar Bhumi (Jamabandi / LPC)", "https://biharbhumi.bihar.gov.in/", mapUrl = "https://bhunaksha.bihar.gov.in/", edistrictUrl = "https://serviceonline.bihar.gov.in/", boardName = "BSEB", boardUrl = "https://biharboardonline.bihar.gov.in/"),
        "Chandigarh (UT)" to StatePortalInfo("Chandigarh (UT)", "Chandigarh Revenue / Jamabandi", "https://revenue.chd.gov.in/", edistrictUrl = "https://edistrict.chd.gov.in/"),
        "Chhattisgarh" to StatePortalInfo("Chhattisgarh", "Bhuiyan (Khasra / B-1)", "https://bhuiyan.cg.nic.in/", mapUrl = "https://bhunaksha.cg.nic.in/", edistrictUrl = "https://edistrict.cgstate.gov.in/", boardName = "CGBSE", boardUrl = "https://cgbse.nic.in/"),
        "Dadra and Nagar Haveli and Daman and Diu (UT)" to StatePortalInfo("Dadra and Nagar Haveli and Daman and Diu (UT)", "SUGAM Land Records (DNHDD)", "https://sugam.dddgov.in/", edistrictUrl = "https://sugam.dddgov.in/"),
        "Delhi (NCT)" to StatePortalInfo("Delhi (NCT)", "DLRC (Khasra / Khatauni)", "https://dlrc.delhi.gov.in/", edistrictUrl = "https://edistrict.delhigovt.nic.in/", boardName = "CBSE / Delhi", boardUrl = "https://www.cbse.gov.in/"),
        "Goa" to StatePortalInfo("Goa", "DSLR (Form I & XIV)", "https://dslr.goa.gov.in/", mapUrl = "https://bhunaksha.goa.gov.in/", edistrictUrl = "https://goaonline.gov.in/", boardName = "GBSHSE", boardUrl = "https://www.gbshse.in/"),
        "Gujarat" to StatePortalInfo("Gujarat", "AnyROR (7/12 & 8A)", "https://anyror.gujarat.gov.in/", edistrictUrl = "https://www.digitalgujarat.gov.in/", boardName = "GSEB", boardUrl = "https://www.gseb.org/"),
        "Haryana" to StatePortalInfo("Haryana", "Jamabandi Haryana", "https://jamabandi.nic.in/", edistrictUrl = "https://saralharyana.gov.in/", boardName = "BSEH", boardUrl = "https://bseh.org.in/"),
        "Himachal Pradesh" to StatePortalInfo("Himachal Pradesh", "Himbhoomi (Jamabandi)", "https://himbhoomilmk.nic.in/", mapUrl = "https://bhunakshahp.nic.in/", edistrictUrl = "https://edistrict.hp.gov.in/", boardName = "HPBOSE", boardUrl = "https://hpbose.org/"),
        "Jammu and Kashmir" to StatePortalInfo("Jammu and Kashmir", "Aapki Zameen Aapki Nigrani", "https://landrecords.jk.gov.in/", edistrictUrl = "https://jansugam.jk.gov.in/", boardName = "JKBOSE", boardUrl = "https://jkbose.nic.in/"),
        "Jharkhand" to StatePortalInfo("Jharkhand", "Jharbhoomi (Khatiyan / Register II)", "https://jharbhoomi.jharkhand.gov.in/", mapUrl = "https://jharbhunaksha.jharkhand.gov.in/", edistrictUrl = "https://jharsewa.jharkhand.gov.in/", boardName = "JAC", boardUrl = "https://jac.jharkhand.gov.in/"),
        "Karnataka" to StatePortalInfo("Karnataka", "Bhoomi (RTC / Pahani)", "https://landrecords.karnataka.gov.in/", edistrictUrl = "https://sevasindhu.karnataka.gov.in/", boardName = "KSEAB", boardUrl = "https://kseab.karnataka.gov.in/"),
        "Kerala" to StatePortalInfo("Kerala", "E-Rekha (Land Records)", "https://erekha.kerala.gov.in/", edistrictUrl = "https://edistrict.kerala.gov.in/", boardName = "Kerala Pareeksha", boardUrl = "https://keralapareekshabhavan.in/"),
        "Ladakh (UT)" to StatePortalInfo("Ladakh (UT)", "Ladakh Land Records (LaLR)", "https://landrecords.ladakh.gov.in/lalr/", edistrictUrl = "https://serviceonline.gov.in/ladakh/"),
        "Lakshadweep (UT)" to StatePortalInfo("Lakshadweep (UT)", "Lakshadweep Land Records", "https://land.utl.gov.in/", edistrictUrl = "https://edistrict.lakshadweep.gov.in/"),
        "Madhya Pradesh" to StatePortalInfo("Madhya Pradesh", "MP Bhulekh (WebGIS 2.0)", "https://webgis2.mpbhulekh.gov.in/", mapUrl = "https://webgis2.mpbhulekh.gov.in/", edistrictUrl = "https://mpedistrict.gov.in/", boardName = "MPBSE", boardUrl = "https://mpbse.nic.in/"),
        "Maharashtra" to StatePortalInfo("Maharashtra", "Mahabhulekh (7/12 & 8A)", "https://bhulekh.mahabhumi.gov.in/", mapUrl = "https://mahabhunakasha.mahabhumi.gov.in/", edistrictUrl = "https://aaplesarkar.mahaonline.gov.in/", boardName = "MSBSHSE", boardUrl = "https://mahahsscboard.in/"),
        "Manipur" to StatePortalInfo("Manipur", "Loucha Pathap (Jamabandi)", "https://louchapathap.nic.in/", edistrictUrl = "https://eservicesmanipur.gov.in/"),
        "Meghalaya" to StatePortalInfo("Meghalaya", "Meghalaya Revenue & DM", "https://megrevenuedm.gov.in/", edistrictUrl = "https://megedistrict.gov.in/"),
        "Mizoram" to StatePortalInfo("Mizoram", "Mizoram Land Revenue", "https://landrevenue.mizoram.gov.in/", edistrictUrl = "https://edistrict.mizoram.gov.in/"),
        "Nagaland" to StatePortalInfo("Nagaland", "Nagaland Land Records (DLRS)", "https://dlrs.nagaland.gov.in/", edistrictUrl = "https://edistrict.nagaland.gov.in/"),
        "Odisha" to StatePortalInfo("Odisha", "Bhulekh Odisha (RoR — Native)", "https://bhulekh.ori.nic.in/", mapUrl = "https://bhunakshaodisha.nic.in/", edistrictUrl = "https://edistrict.odisha.gov.in/", boardName = "BSE / CHSE Odisha", boardUrl = "https://bseodisha.ac.in/", hasNativeLandApi = true),
        "Puducherry (UT)" to StatePortalInfo("Puducherry (UT)", "Nilamagal (Land Records)", "https://nilamagal.py.gov.in/", edistrictUrl = "https://edistrict.py.gov.in/"),
        "Punjab" to StatePortalInfo("Punjab", "PLRS (Jamabandi — Native)", "https://jamabandi.punjab.gov.in/Jamabandi.aspx?section=Khasra-Number-Wise&itemID=9&itemPID=3", edistrictUrl = "https://connect.punjab.gov.in/", boardName = "PSEB", boardUrl = "https://www.pseb.ac.in/", hasNativeLandApi = true),
        "Rajasthan" to StatePortalInfo("Rajasthan", "Apna Khata (Jamabandi)", "https://apnakhata.rajasthan.gov.in/", mapUrl = "https://bhunaksha.rajasthan.gov.in/", edistrictUrl = "https://emitra.rajasthan.gov.in/", boardName = "RBSE", boardUrl = "https://rajeduboard.rajasthan.gov.in/"),
        "Sikkim" to StatePortalInfo("Sikkim", "ILRMS Sikkim Land Records", "https://ilrms.sikkim.gov.in/", edistrictUrl = "https://eservices.sikkim.gov.in/"),
        "Tamil Nadu" to StatePortalInfo("Tamil Nadu", "e-Services (Patta / Chitta)", "https://eservices.tn.gov.in/", edistrictUrl = "https://www.tnesevai.tn.gov.in/", boardName = "TN DGE", boardUrl = "https://dge.tn.gov.in/"),
        "Telangana" to StatePortalInfo("Telangana", "Bhu Bharati (Land Records)", "https://bhubharati.telangana.gov.in/", edistrictUrl = "https://ts.meeseva.telangana.gov.in/", boardName = "TGBIE", boardUrl = "https://tgbie.cgg.gov.in/"),
        "Tripura" to StatePortalInfo("Tripura", "Jami Tripura (Khatian)", "https://jami.tripura.gov.in/", edistrictUrl = "https://edistrict.tripura.gov.in/"),
        "Uttar Pradesh" to StatePortalInfo("Uttar Pradesh", "UP Bhulekh (Khatauni — Native API)", "https://upbhulekh.gov.in/", mapUrl = "https://upbhunaksha.gov.in/", edistrictUrl = "https://edistrict.up.gov.in/", boardName = "UPMSP", boardUrl = "https://upmsp.edu.in/", hasNativeLandApi = true),
        "Uttarakhand" to StatePortalInfo("Uttarakhand", "Devbhoomi Bhulekh", "https://bhulekh.uk.gov.in/", mapUrl = "https://bhunaksha.uk.gov.in/", edistrictUrl = "https://eservices.uk.gov.in/", boardName = "UBSE", boardUrl = "https://ubse.uk.gov.in/"),
        "West Bengal" to StatePortalInfo("West Bengal", "BanglarBhumi (Khatian / Plot)", "https://banglarbhumi.gov.in/", edistrictUrl = "https://edistrict.wb.gov.in/", boardName = "WBBSE / WBCHSE", boardUrl = "https://wbbse.wb.gov.in/")
    )

    val educationBoards: List<EducationBoard> = listOf(
        EducationBoard("NCERT", "NCERT Textbooks (Class 1–12 PDF)", "NCERT किताबें (कक्षा 1–12 PDF)", "https://ncert.nic.in/textbook.php", "https://ncert.nic.in/textbook.php", isNcert = true),
        EducationBoard("CBSE", "CBSE Board Results & Admit", "CBSE बोर्ड रिज़ल्ट व एडमिट कार्ड", "https://www.cbse.gov.in/", "https://www.cbse.gov.in/"),
        EducationBoard("UPMSP", "UP Board (UPMSP)", "UP बोर्ड (हाईस्कूल / इंटर)", "https://upmsp.edu.in/", "https://upmsp.edu.in/"),
        EducationBoard("DIGILOCKER", "DigiLocker Marksheets", "DigiLocker मार्कशीट व सर्टिफिकेट", "https://results.digilocker.gov.in/", "https://www.digilocker.gov.in/"),
        EducationBoard("BSEB", "Bihar Board (BSEB)", "बिहार बोर्ड (BSEB)", "https://biharboardonline.bihar.gov.in/", "https://biharboardonline.bihar.gov.in/"),
        EducationBoard("MPBSE", "MP Board (MPBSE)", "मध्य प्रदेश बोर्ड (MPBSE)", "https://mpbse.nic.in/", "https://mpbse.nic.in/"),
        EducationBoard("RBSE", "Rajasthan Board (RBSE)", "राजस्थान बोर्ड (RBSE)", "https://rajeduboard.rajasthan.gov.in/", "https://rajeduboard.rajasthan.gov.in/"),
        EducationBoard("MSBSHSE", "Maharashtra Board (SSC/HSC)", "महाराष्ट्र बोर्ड (SSC/HSC)", "https://mahahsscboard.in/", "https://mahahsscboard.in/"),
        EducationBoard("SSC", "SSC (CGL / CHSL / GD / MTS)", "SSC भर्ती व एडमिट कार्ड", "https://ssc.gov.in/", "https://ssc.gov.in/"),
        EducationBoard("UPSC", "UPSC (IAS / NDA / CDS)", "UPSC परीक्षा व रिज़ल्ट", "https://www.upsc.gov.in/", "https://www.upsc.gov.in/"),
        EducationBoard("RRB", "Railway Recruitment (RRB)", "रेलवे भर्ती बोर्ड (RRB)", "https://www.rrbapply.gov.in/", "https://www.rrbapply.gov.in/"),
        EducationBoard("NTA", "NTA (JEE / NEET / CUET)", "NTA परीक्षा (JEE / NEET / CUET)", "https://nta.ac.in/", "https://nta.ac.in/"),
        EducationBoard("IBPS", "IBPS Bank Exams", "IBPS बैंक परीक्षा", "https://www.ibps.in/", "https://www.ibps.in/"),
        EducationBoard("PRSU", "PRSU Prayagraj", "PRSU (रज्जू भैया, प्रयागराज)", "https://prsuniv.ac.in/", "https://prsuniv.ac.in/"),
        EducationBoard("AKTU", "AKTU Lucknow", "AKTU लखनऊ", "https://aktu.ac.in/", "https://aktu.ac.in/"),
        EducationBoard("DU", "Delhi University (DU)", "दिल्ली यूनिवर्सिटी (DU)", "https://exam.du.ac.in/", "https://www.du.ac.in/"),
        EducationBoard("IGNOU", "IGNOU Open University", "IGNOU रिज़ल्ट व ग्रेड कार्ड", "https://www.ignou.ac.in/", "https://www.ignou.ac.in/"),
        EducationBoard("ALL_BOARDS", "India Govt Board Results Hub", "भारत सरकार बोर्ड रिज़ल्ट पोर्टल", "https://boardresults.education.gov.in/", "https://boardresults.education.gov.in/")
    )

    val govtSchemes: List<GovtScheme> = listOf(
        GovtScheme("pmkisan", "PM-Kisan सम्मान निधि", "PM-Kisan Samman Nidhi", "किस्त व Beneficiary स्टेटस", "Installment & beneficiary status", "https://pmkisan.gov.in/"),
        GovtScheme("ration", "राशन कार्ड (NFSA)", "Ration Card (NFSA)", "पूरे भारत की राशन कार्ड पात्रता सूची", "All-India ration card portal", "https://nfsa.gov.in/"),
        GovtScheme("voter", "वोटर पोर्टल (ECI)", "Voter Portal (ECI)", "EPIC खोज, मतदाता सूची व फॉर्म स्थिति", "EPIC search, electoral roll & forms", "https://voters.eci.gov.in/"),
        GovtScheme("digilocker", "DigiLocker दस्तावेज़", "DigiLocker Documents", "आधार, DL, RC व मार्कशीट", "Aadhaar, DL, RC & marksheets", "https://www.digilocker.gov.in/"),
        GovtScheme("nsp", "राष्ट्रीय छात्रवृत्ति (NSP)", "National Scholarship (NSP)", "केंद्रीय व राज्य छात्रवृत्ति आवेदन", "Central & state scholarships", "https://scholarships.gov.in/"),
        GovtScheme("epfo", "EPFO / PF पासबुक", "EPFO / PF Passbook", "UAN लॉगिन व PF बैलेंस", "UAN login & PF balance", "https://www.epfindia.gov.in/"),
        GovtScheme("passport", "पासपोर्ट सेवा", "Passport Seva", "आवेदन स्थिति व अपॉइंटमेंट", "Application status & appointments", "https://www.passportindia.gov.in/"),
        GovtScheme("umang", "UMANG पोर्टल", "UMANG Portal", "सैकड़ों केंद्रीय व राज्य सेवाएं एक जगह", "Unified govt services portal", "https://web.umang.gov.in/"),
        GovtScheme("india_gov", "भारत सरकार पोर्टल", "National Portal of India", "आधिकारिक सेवाएं व योजनाएं", "Official services directory", "https://www.india.gov.in/")
    )

    val officialDataSources: List<String> = listOf(
        "India Post All-India Pincode Directory (154,787 POs bundled offline + https://api.postalpincode.in/)",
        "https://ifsc.razorpay.com/ (RBI Bank IFSC Directory + 40 Major Banks offline)",
        "https://api.open-meteo.com/ + https://wttr.in/ (Weather primary & fallback)",
        "https://api.data.gov.in/ (AGMARKNET Daily Mandi Rates)",
        "https://upbhulekh.gov.in/PublicBhuApi/api (UP Khatauni RoR — uncertified extract)",
        "https://upbhunaksha.gov.in/ (UP Bhunaksha plot map)",
        "https://vaad.up.gov.in/ (UP RCCMS revenue courts)",
        "https://services.ecourts.gov.in/ (eCourts District Courts CNR)",
        "https://ncert.nic.in/ (NCERT Textbooks offline catalog + direct PDF)",
        "https://pmkisan.gov.in/ | https://nfsa.gov.in/ | https://voters.eci.gov.in/",
        "https://www.india.gov.in/ | https://boardresults.education.gov.in/"
    )

    private val allowedExactHosts: Set<String> by lazy {
        val set = HashSet<String>()
        fun addUrl(u: String?) {
            if (u.isNullOrBlank()) return
            runCatching { URI(u.trim()).host?.lowercase(Locale.ROOT) }.getOrNull()?.let { host ->
                set.add(host)
                if (host.startsWith("www.")) set.add(host.removePrefix("www.")) else set.add("www.$host")
            }
        }
        byState.values.forEach {
            addUrl(it.landUrl); addUrl(it.mapUrl); addUrl(it.edistrictUrl); addUrl(it.boardUrl)
        }
        educationBoards.forEach { addUrl(it.resultUrl); addUrl(it.portalUrl) }
        govtSchemes.forEach { addUrl(it.url) }
        listOf(
            "https://vaad.up.gov.in/",
            "https://upbhunaksha.gov.in/",
            "https://services.ecourts.gov.in/",
            "https://results.cbse.nic.in/",
            "https://cbseresults.nic.in/",
            "https://upresults.nic.in/",
            "https://rajresults.nic.in/"
        ).forEach { addUrl(it) }
        set
    }

    private val allowedSuffixes = listOf(
        ".gov.in",
        ".nic.in",
        ".ac.in",
        ".edu.in",
        ".org.in",
        ".co.in",
        ".digilocker.gov.in",
        ".mpbhulekh.gov.in",
        ".gbshse.in",
        ".ibps.in",
        ".mahahsscboard.in",
        ".gseb.org",
        ".hpbose.org",
        ".bseh.org.in",
        ".keralapareekshabhavan.in",
        ".sugam.dddgov.in",
        ".utkarsh.bank",
        ".sbi.co.in",
        ".canarabank.com",
        ".hdfcbank.com",
        ".icicibank.com",
        ".axisbank.com",
        ".kotak.com",
        ".yesbank.in",
        ".indusind.com",
        ".bandhanbank.com",
        ".aubank.in",
        ".idfcfirstbank.com",
        ".jkbank.com",
        ".karnatakabank.com",
        ".cityunionbank.com",
        ".rblbank.com",
        ".tmb.in",
        ".equitasbank.com",
        ".ujjivansfb.in",
        ".janabank.com",
        ".ippbonline.com",
        ".airtel.in",
        ".paytmbank.com",
        ".barodaupbank.in",
        ".aryavart-rrb.com",
        ".dbs.com"
    )

    /** Strict HTTPS allowlist validator used by InAppPortalScreen WebView. */
    fun isAllowedPortalUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        if (host.isBlank()) return false
        if (host in allowedExactHosts) return true
        return allowedSuffixes.any { sfx ->
            val bare = sfx.removePrefix(".")
            host == bare || host.endsWith(sfx)
        }
    }
}
