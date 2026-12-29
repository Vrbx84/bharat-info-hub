# Bharat Info Hub (Unofficial)

A frosted-glass, bilingual (English / Hindi) Pan-India citizen utility Android app built with Kotlin, Jetpack Compose, ViewModel/StateFlow, and DataStore.

## Features
- **Dynamic Frosted-Glass Master Search** — Pick what you need and only relevant fields & strictly scoped `LazyColumn` results appear
- **2026 All-India Administrative List** — All **28 States + 8 Union Territories (786 districts)** bundled offline with legacy-name search aliases (e.g., Allahabad → Prayagraj, Hoshangabad → Narmadapuram, Aurangabad → Chhatrapati Sambhajinagar)
- **Live Native APIs (No WebView):**
  - **Postal PIN Lookup** (`https://api.postalpincode.in/`) — 6-digit PIN, Post Office/City lookup, plus **Non-UP Block/Village pickers** across 35 States/UTs
  - **Bank IFSC Lookup** (`https://ifsc.razorpay.com/`) with UPI/IMPS/NEFT/RTGS badges
  - **7-Day Weather Forecast** (`https://api.open-meteo.com/`) with `admin1` state disambiguation for duplicate city names
  - **AGMARKNET Daily Mandi Rates** (`https://api.data.gov.in/`) with district-to-state fallback notice and configurable `DATA_GOV_IN_API_KEY`
  - **UP Bhulekh Land Records** (`https://upbhulekh.gov.in/WS_bhulekh/api`) — Tehsil › Village › Gata/Khata/Name › Bilingual Native Khatauni RoR card
  - **NCERT Textbooks Catalog** (`https://ncert.nic.in/textbook.php`) — Cascading Class › Subject › Book › Prelims/Chapter PDF links
  - **eCourts CNR Case Status** (`https://services.ecourts.gov.in/ecourtindia_v6/`) — Native session, captcha refresh, and 16-char CNR validation
- **In-App Official Portals (Chrome Custom Tabs w/ `ACTION_VIEW` fallback):** Audited land records & maps for all 36 States/UTs (incl. MP Bhulekh WebGIS 2.0 `webgis2.mpbhulekh.gov.in`), 18 Education Boards, and 9 Central Govt Schemes
- **Offline Pan-India Land Unit Converter (16 units)** — Hectare, Acre, Sq. Meter, **Sq. Yard (Gaj)**, Sq. Feet, **Decimal/Dismil**, UP Bigha/Biswa, Bihar/WB Katha, MP/RJ Bigha, Kanal, Marla, Guntha, Cent, Ground (tap any UP Khatauni plot area to convert directly)
- **Resilience & UX:** System/Light/Dark theme toggle, Edge-to-Edge system bars, Splash screen, Adaptive monochrome icons, Offline banner with stale-cache fallback, Pull-to-Refresh + cache-bypass button, Recent searches & Favorites (DataStore), Copy/Share actions on result cards, and sensitive-clipboard tagging on Android 13+

## Build Configuration & Secrets
- **Optional `DATA_GOV_IN_API_KEY`:** Add `data.gov.in.api.key=<KEY>` in `local.properties` or set `DATA_GOV_IN_API_KEY` in GitHub Actions Secrets to unlock higher AGMARKNET Mandi rate limits (defaults to the 10-record public sample key with an in-app notice).
- **Release Signing (GitHub Actions):** Set `RELEASE_KEYSTORE_B64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` in GitHub Actions Secrets. Without them, CI publishes a clearly labeled **debug-signed prerelease** APK.

## Verification
```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon
```

## Disclaimer & Official Data Sources
Bharat Info Hub is an **unofficial informational app** and is **NOT affiliated with, endorsed by, or representing** the Government of India or any State Government.

- https://api.postalpincode.in/ (India Post PIN Lookup)
- https://ifsc.razorpay.com/ (RBI Bank IFSC Directory)
- https://api.open-meteo.com/ (Open-Meteo Weather)
- https://api.data.gov.in/ (AGMARKNET Daily Mandi Rates)
- https://upbhulekh.gov.in/ (UP Land Records)
- https://ncert.nic.in/ (NCERT Textbooks)
- https://services.ecourts.gov.in/ (eCourts District Courts)
- https://pmkisan.gov.in/ | https://nfsa.gov.in/ | https://voters.eci.gov.in/
- https://www.india.gov.in/ | https://boardresults.education.gov.in/
