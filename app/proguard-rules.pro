# Keep OkHttp optional platform warnings clean.
# Data classes are parsed manually via org.json (no reflection), so no blanket keep is needed.
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes *Annotation*
