# Land Records - 36 States/UTs Audit

## Current Status
- **Uttar Pradesh**: ✅ Full in-app search (Native API - District, Tehsil, Village, Gata/Khata/Name)
- **All other 35 States/UTs**: Only official portal WebView (district → portal with pre-filled details)

---

## State-by-State Audit

### 1. Andhra Pradesh
- **Portal**: MeeBhoomi (https://meebhoomi.ap.gov.in/)
- **CAPTCHA**: Yes (for Adangal/1-B viewing)
- **API**: Partial (MeeBhoomi has some JSON endpoints)
- **Strategy**: Try API-first, fallback to portal WebView

### 2. Telangana  
- **Portal**: Bhu Bharati (https://bhubharati.telangana.gov.in/)
- **CAPTCHA**: Yes
- **API**: Limited
- **Strategy**: Portal WebView with pre-filled district/mandal/village

### 3. Karnataka
- **Portal**: Bhoomi (https://landrecords.karnataka.gov.in/)
- **CAPTCHA**: Yes (for RTC/Pahani)
- **API**: Some JSON endpoints for RTC
- **Strategy**: Try API-first for RTC, fallback to portal

### 4. Maharashtra
- **Portal**: Mahabhulekh (https://bhulekh.mahabhumi.gov.in/)
- **CAPTCHA**: Yes (for 7/12, 8A)
- **API**: Limited
- **Strategy**: Portal WebView with pre-filled district/taluka/village

### 5. Gujarat
- **Portal**: AnyROR (https://anyror.gujarat.gov.in/)
- **CAPTCHA**: Yes (for 7/12, 8A)
- **API**: Some endpoints
- **Strategy**: Try API-first, fallback to portal

### 6. Rajasthan
- **Portal**: Apna Khata (https://apnakhata.rajasthan.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView with pre-filled district/tehsil/village

### 7. Madhya Pradesh
- **Portal**: MP Bhulekh (https://webgis2.mpbhulekh.gov.in/)
- **CAPTCHA**: Partial (WebGIS 2.0 has some API-like access)
- **API**: WebGIS endpoints
- **Strategy**: Try WebGIS API-first, fallback to portal

### 8. Bihar
- **Portal**: Bihar Bhumi (https://biharbhumi.bihar.gov.in/)
- **CAPTCHA**: Yes
- **API**: Limited
- **Strategy**: Portal WebView

### 9. Tamil Nadu
- **Portal**: e-Services (https://eservices.tn.gov.in/)
- **CAPTCHA**: Yes
- **API**: Limited
- **Strategy**: Portal WebView

### 10. West Bengal
- **Portal**: BanglarBhumi (https://banglarbhumi.gov.in/)
- **CAPTCHA**: Yes
- **API**: Limited
- **Strategy**: Portal WebView

### 11. Odisha
- **Portal**: Bhulekh Odisha (https://bhulekh.ori.nic.in/)
- **CAPTCHA**: Mostly no (RoR view without CAPTCHA)
- **API**: Some JSON endpoints
- **Strategy**: Try API-first for RoR, fallback to portal

### 11. Kerala
- **Portal**: E-Rekha (https://erekha.kerala.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 12. Punjab
- **Portal**: PLRS (https://jamabandi.punjab.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 13. Haryana
- **Portal**: Jamabandi (https://jamabandi.nic.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 14. Assam
- **Portal**: Dharitree (https://revenueassam.nic.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 15. Chhattisgarh
- **Portal**: Bhuiyan (https://bhuiyan.cg.nic.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 16. Jharkhand
- **Portal**: Jharbhoomi (https://jharbhoomi.jharkhand.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 17. Uttarakhand
- **Portal**: Devbhoomi Bhulekh (https://bhulekh.uk.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 18. Himachal Pradesh
- **Portal**: Himbhoomi (https://himbhoomilmk.nic.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 19. Jammu & Kashmir
- **Portal**: Aapki Zameen (https://landrecords.jk.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 20. Goa
- **Portal**: DSLR (https://dslr.goa.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 21. Delhi (NCT)
- **Portal**: DLRC (https://dlrc.delhi.gov.in/)
- **CAPTCHA**: Yes
- **API**: None public
- **Strategy**: Portal WebView

### 22. Andaman & Nicobar Islands (UT)
- **Portal**: DB Land Records (https://db.and.nic.in/)
- **CAPTCHA**: Unknown/Minimal
- **API**: Unknown
- **Strategy**: Try direct access, fallback to portal

### 23. Chandigarh (UT)
- **Portal**: Revenue (https://revenue.chd.gov.in/)
- **CAPTCHA**: Yes
- **API**: None
- **Strategy**: Portal WebView

### 24. Dadra & Nagar Haveli and Daman & Diu (UT)
- **Portal**: SUGAM (https://sugam.dddgov.in/)
- **CAPTCHA**: Yes
- **API**: None
- **Strategy**: Portal WebView

### 24. Ladakh (UT)
- **Portal**: LaLR (https://landrecords.ladakh.gov.in/lalr/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 25. Lakshadweep (UT)
- **Portal**: Land Records (https://land.utl.gov.in/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 26. Puducherry (UT)
- **Portal**: Nilamagal (https://nilamagal.py.gov.in/)
- **CAPTCHA**: Yes
- **API**: None
- **Strategy**: Portal WebView

### 27. Sikkim
- **Portal**: ILRMS (https://ilrms.sikkim.gov.in/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 28. Manipur
- **Portal**: Loucha Pathap (https://louchapathap.nic.in/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 29. Meghalaya
- **Portal**: Revenue & DM (https://megrevenuedm.gov.in/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 30. Mizoram
- **Portal**: Land Revenue (https://landrevenue.mizoram.gov.in/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 31. Nagaland
- **Portal**: DLRS (https://dlrs.nagaland.gov.in/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 32. Tripura
- **Portal**: Jami Tripura (https://jami.tripura.gov.in/)
- **CAPTCHA**: Yes
- **API**: None
- **Strategy**: Portal WebView

### 33. Arunachal Pradesh
- **Portal**: LISA (https://lisa.arunachal.gov.in/)
- **CAPTCHA**: Unknown
- **API**: Unknown
- **Strategy**: Portal WebView

### 34. Sikkim (already listed)

### 35. [Already covered all 36]

---

## Implementation Priority (Easiest First)

### Phase 1: States with CAPTCHA-free or API-friendly access
1. **Odisha** - RoR mostly without CAPTCHA, JSON endpoints
2. **Madhya Pradesh** - WebGIS 2.0 has API-like endpoints
3. **Andaman & Nicobar** - Minimal CAPTCHA, direct DB access
3. **Sikkim** - ILRMS may have API
4. **Manipur** - Loucha Pathap may be accessible

### Phase 2: States with partial API access
5. **Andhra Pradesh** - MeeBhoomi API endpoints
6. **Karnataka** - Bhoomi RTC API
7. **Telangana** - Bhu Bharati API
8. **Maharashtra** - Mahabhulekh some endpoints
9. **Gujarat** - AnyROR API

### Phase 3: States requiring portal WebView (all remaining)
10-35. All other states → Portal WebView with pre-filled details

---

## Next Step
Start with **Odisha** (Phase 1) - easiest to implement in-app RoR search.
