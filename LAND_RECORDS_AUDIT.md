# Land Records — 36 States/UTs Live Audit (Jan 2027)

## Summary
- **5 States/UTs with LIVE Verified Native In-App Search**:
  1. **Uttar Pradesh** (`upbhulekh.gov.in` — PublicBhuApi encrypted JSON, **no CAPTCHA**, Khatauni + Bhunaksha + PDF export)
  2. **Andaman & Nicobar Islands (UT)** (`dweepbhoomi.andamannicobar.gov.in/RORView.php` — Dweep Bhoomi AJAX + Form-F HTML parser, **no CAPTCHA**)
  3. **Odisha** (`bhulekh.ori.nic.in/RoRView.aspx` — ASP.NET WebForms cascading RoR Form 39-A, **no CAPTCHA**)
  4. **Assam** (`landhub.assam.gov.in/jamabandiLanguage/index.php/Welcome/SelectLOC` — Dharitree JSON cascade + **user-entered official CAPTCHA**)
  5. **Punjab** (`jamabandi.punjab.gov.in/Jamabandi.aspx` — PLRS ASP.NET WebForms Khasra cascade + **user-entered official CAPTCHA**)
- **31 Other States/UTs**:
  - Use the hardened HTTPS-only **In-App Portal Viewer** with instant offline **India Post DB** block/area pickers and auto-copy helper bar.
  - Why not native yet? Most remaining state portals either require OTP/login/SSO, deploy anti-bot/CAPTCHA gates, or are **geo-restricted / unreachable from outside India** (so internal endpoints cannot be safely verified without risking broken placeholder code).

## Verified Live Probe Results (2 Jan 2027)

| State / UT | Portal | Status | Mode |
| --- | --- | --- | --- |
| Uttar Pradesh | `upbhulekh.gov.in` | Live API | **Native (No CAPTCHA)** |
| Andaman & Nicobar (UT) | `dweepbhoomi.andamannicobar.gov.in/RORView.php` | HTTP 200 | **Native (No CAPTCHA)** |
| Odisha | `bhulekh.ori.nic.in/RoRView.aspx` | HTTP 200 | **Native (No CAPTCHA)** |
| Assam | `landhub.assam.gov.in/jamabandiLanguage/` | HTTP 200 | **Native + User CAPTCHA** |
| Punjab | `jamabandi.punjab.gov.in/Jamabandi.aspx` | HTTP 200 | **Native + User CAPTCHA** |
| Chhattisgarh | `revenue.cg.nic.in/bhuiyanuser/` | HTTP 200 (WebForms + CAPTCHA) | In-App Portal (candidate next) |
| DNHDD (UT) | `sugam.dddgov.in` | HTTP 200 | In-App Portal (candidate next) |
| Delhi (NCT) | `dlrc.delhi.gov.in` | HTTP 200 | In-App Portal |
| Ladakh (UT) | `landrecords.ladakh.gov.in/lalr/` | HTTP 200 | In-App Portal |
| Sikkim | `ilrms.sikkim.gov.in` | HTTP 200 | In-App Portal |
| Goa, Mizoram | `dslr.goa.gov.in`, `landrevenue.mizoram.gov.in` | HTTP 403 | In-App Portal |
| Remaining 24 States/UTs | AP, AR, BR, CHD, GJ, HR, HP, JK, JH, KA, KL, LD, MP, MH, MN, ML, NL, PY, RJ, TN, TS, TR, UK, WB | Timeout / DNS / SSL / Geo-block from non-India CI host | In-App Portal (verify from India IP before adding native clients) |

## Next Steps (When Probed from an India Network)
1. **Chhattisgarh (`revenue.cg.nic.in/bhuiyanuser/`)**: ASP.NET WebForms + CAPTCHA — live verified cascade (`ddlDist` → `ddlTehsil`).
2. **MP Bhulekh WebGIS 2.0**, **Karnataka Bhoomi**, **Maharashtra Mahabhulekh**, **Bihar Bhumi**, **Gujarat AnyROR**, **Andhra MeeBhoomi**, **Telangana Bhu Bharati**, **Rajasthan Apna Khata**, **Uttarakhand Devbhoomi**, **Jharkhand Jharbhoomi**, **Haryana Jamabandi**, **HP Himbhoomi**, **Tamil Nadu e-Services**, **West Bengal BanglarBhumi**.
   - Add each state only after capturing and verifying real live endpoints & response schemas (never commit speculative/placeholder APIs).
