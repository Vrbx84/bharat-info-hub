<p align="center">
  <img src="assets/icon.png" width="128" height="128" alt="Bharat Info Hub icon" />
</p>

# Bharat Info Hub (Unofficial Android App)

[![Build & Release Android APK](https://github.com/Vrbx84/bharat-info-hub/actions/workflows/build.yml/badge.svg)](https://github.com/Vrbx84/bharat-info-hub/actions/workflows/build.yml)
[![Latest Release](https://img.shields.io/github/v/release/Vrbx84/bharat-info-hub?label=Release)](https://github.com/Vrbx84/bharat-info-hub/releases/latest)
[![Total Downloads](https://img.shields.io/github/downloads/Vrbx84/bharat-info-hub/total?label=Total%20Downloads&color=3DDC84)](https://github.com/Vrbx84/bharat-info-hub/releases)
[![Latest Downloads](https://img.shields.io/github/downloads/Vrbx84/bharat-info-hub/latest/total?label=Latest%20Downloads&color=0EA5E9)](https://github.com/Vrbx84/bharat-info-hub/releases/latest)
[![Android](https://img.shields.io/badge/Android-API%2024%2B%20(Target%2035)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

<p align="center">
  <a href="https://github.com/Vrbx84/bharat-info-hub/releases/latest">
    <img src="https://img.shields.io/badge/Download%20APK-Latest%20Release-3DDC84?style=for-the-badge&logo=android&logoColor=white" height="42" alt="Download Bharat Info Hub APK - Latest Release" />
  </a>
</p>

Poore Bharat ki zameen, kisan aur nagrik sewayein — **PIN Code, Bank IFSC, Mausam, Mandi Bhav, UP Khatauni/Bhu-Naksha/Vaad, eCourts, Voter Search, NCERT Books aur 36 States/UTs ke sarkari portals** — ek hi clean **frosted-glass** Android app ke andar.

An unofficial, bilingual (English / Hindi) Pan-India citizen utility Android app built with Kotlin, Jetpack Compose, ViewModel/StateFlow, and DataStore. Package: `com.bharatinfohub.app`.

## Screenshots

| Land Records | Govt Schemes | Court Cases | School / Result |
| --- | --- | --- | --- |
| ![Land Records](assets/screenshot-land-records.jpg) | ![Govt Schemes](assets/screenshot-govt-schemes.jpg) | ![Court Cases](assets/screenshot-court-cases.jpg) | ![School / Result](assets/screenshot-school-result.jpg) |

---

## Download & Install

1. Upar wale **Download APK** button par tap karo, ya seedha [Latest Release](https://github.com/Vrbx84/bharat-info-hub/releases/latest) kholo.
2. Release assets mein se `.apk` file download karo (SHA-256 checksum file bhi saath milti hai, chaaho to verify kar lo).
3. APK kholo aur install karo. Android "unknown apps" ki permission maange to apne browser/file manager ke liye allow kar do — ye har GitHub se install hone wale app ke liye normal hai.
4. Update ke liye naya APK purane ke upar hi install ho jayega, app uninstall karne ki zaroorat nahi.

> **Requirement:** Android 7.0 (API 24) ya usse naya phone.

---

## Features

- **Dynamic Frosted-Glass Master Search** — Pick what you need and only relevant fields & strictly scoped `LazyColumn` results appear.
- **2026 All-India Administrative List** — All **28 States + 8 Union Territories (786 districts)** bundled offline with legacy-name search aliases (e.g., Allahabad → Prayagraj, Hoshangabad → Narmadapuram, Aurangabad → Chhatrapati Sambhajinagar).
- **Offline PIN Database** — PIN code lookup bina internet ke bhi, bundled offline database se.
- **Live Native APIs:**
  - **Postal PIN Lookup** (`https://api.postalpincode.in/`) — 6-digit PIN, Post Office/City lookup, plus **Non-UP Block/Village pickers** across 35 States/UTs
  - **Bank IFSC Lookup** (`https://ifsc.razorpay.com/`) with UPI/IMPS/NEFT/RTGS badges
  - **7-Day Weather Forecast** (`https://api.open-meteo.com/`) with `admin1` state disambiguation for duplicate city names
  - **AGMARKNET Daily Mandi Rates** (`https://api.data.gov.in/`) with district-to-state fallback notice and configurable `DATA_GOV_IN_API_KEY`
  - **UP Bhulekh Land Records** (`https://upbhulekh.gov.in/`) — Tehsil › Village › Gata/Khata/Name › Bilingual Native Khatauni RoR card, Bhu-Naksha aur Vaad status
  - **NCERT Textbooks Catalog** (`https://ncert.nic.in/textbook.php`) — Cascading Class › Subject › Book › Prelims/Chapter, in-app **PDF viewer** ke saath
  - **eCourts CNR Case Status** (`https://services.ecourts.gov.in/ecourtindia_v6/`) — Native session, captcha refresh, and 16-char CNR validation
  - **ECI Voter / EPIC Search** — Electoral roll mein apna naam/EPIC number khojo
- **In-App Official Portals (in-app WebView):** Audited land records & maps for all 36 States/UTs (incl. MP Bhulekh WebGIS 2.0 `webgis2.mpbhulekh.gov.in`), 18 Education Boards, and 9 Central Govt Schemes — app chhode bina, domain allowlist ke saath.
- **Offline Pan-India Land Unit Converter (16 units)** — Hectare, Acre, Sq. Meter, **Sq. Yard (Gaj)**, Sq. Feet, **Decimal/Dismil**, UP Bigha/Biswa, Bihar/WB Katha, MP/RJ Bigha, Kanal, Marla, Guntha, Cent, Ground (tap any UP Khatauni plot area to convert directly).
- **Resilience & UX:** System/Light/Dark theme toggle, Edge-to-Edge system bars, Splash screen, Adaptive monochrome icons, Offline banner with stale-cache fallback, Pull-to-Refresh + cache-bypass button, Recent searches & Favorites (DataStore), Copy/Share actions on result cards, and sensitive-clipboard tagging on Android 13+.
- **Kam Permissions:** Sirf `INTERNET` aur `ACCESS_NETWORK_STATE` — location, camera, contacts kuchh nahi maangta.

---

## Build Configuration & Secrets

- **Optional `DATA_GOV_IN_API_KEY`:** Add `data.gov.in.api.key=<KEY>` in `local.properties` or set `DATA_GOV_IN_API_KEY` in GitHub Actions Secrets to unlock higher AGMARKNET Mandi rate limits (defaults to the 10-record public sample key with an in-app notice).
- **Release Signing (GitHub Actions):** Set `RELEASE_KEYSTORE_B64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` in GitHub Actions Secrets. Without them, CI publishes a clearly labeled **debug-signed prerelease** APK.

## Verification

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon
```

---

## Disclaimer & Official Data Sources

Bharat Info Hub is an **unofficial informational app** and is **NOT affiliated with, endorsed by, or representing** the Government of India or any State Government. Records shown in the app are uncertified extracts for information only — for any legal, banking, or government work, always use the certified copy from the official portal/department.

Data sources:

- https://api.postalpincode.in/ (India Post PIN Lookup)
- https://ifsc.razorpay.com/ (RBI Bank IFSC Directory)
- https://api.open-meteo.com/ (Open-Meteo Weather)
- https://api.data.gov.in/ (AGMARKNET Daily Mandi Rates)
- https://upbhulekh.gov.in/ (UP Land Records)
- https://ncert.nic.in/ (NCERT Textbooks)
- https://services.ecourts.gov.in/ (eCourts District Courts)
- https://voters.eci.gov.in/ (ECI Voter Services)
- https://pmkisan.gov.in/ | https://nfsa.gov.in/
- https://www.india.gov.in/ | https://boardresults.education.gov.in/

---

## License

[MIT](LICENSE) © 2026 Feroz Alam
