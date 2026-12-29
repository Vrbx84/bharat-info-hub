package com.bharatinfohub.app.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import com.bharatinfohub.app.R
import java.util.Locale

/** Creates a configuration-scoped Context for instant in-app EN/HI string resolution. */
fun localizedResContext(baseContext: Context, isHindi: Boolean): Context {
    val locale = if (isHindi) Locale.forLanguageTag("hi-IN") else Locale.ENGLISH
    val config = Configuration(baseContext.resources.configuration)
    config.setLocale(locale)
    return baseContext.createConfigurationContext(config)
}

fun isAllowedWebUrl(rawUrl: String): Boolean {
    val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
}

/**
 * Validates http/https scheme only and opens in Chrome Custom Tabs,
 * falling back to ACTION_VIEW if Custom Tabs is unavailable or fails.
 */
fun openInAppTab(context: Context, resContext: Context, url: String) {
    val cleanUrl = url.trim()
    if (!isAllowedWebUrl(cleanUrl)) {
        Toast.makeText(
            context,
            resContext.getString(R.string.toast_invalid_url),
            Toast.LENGTH_SHORT
        ).show()
        return
    }
    val uri = Uri.parse(cleanUrl)
    try {
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, uri)
    } catch (_: Exception) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                resContext.getString(R.string.toast_open_failed, cleanUrl),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}

/**
 * Copies text to clipboard and flags EXTRA_IS_SENSITIVE on Android 13+ when appropriate
 * (e.g., IFSC, Khatauni owner records, application numbers, court case details).
 */
fun copyText(
    context: Context,
    resContext: Context,
    label: String,
    text: String,
    isSensitive: Boolean = false
) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
    Toast.makeText(
        context,
        resContext.getString(R.string.toast_copied, label),
        Toast.LENGTH_SHORT
    ).show()
}

fun shareText(context: Context, resContext: Context, title: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(
            Intent.createChooser(intent, resContext.getString(R.string.share_chooser_title))
        )
    } catch (_: Exception) {
        Toast.makeText(
            context,
            resContext.getString(R.string.toast_open_failed, title),
            Toast.LENGTH_SHORT
        ).show()
    }
}

fun extractDecimalNumber(raw: String): String {
    val cleaned = raw.trim().replace(",", "")
    val match = Regex("""\d+(?:\.\d+)?""").find(cleaned)
    return match?.value.orEmpty()
}
