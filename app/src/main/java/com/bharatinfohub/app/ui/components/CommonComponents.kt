package com.bharatinfohub.app.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.data.MandiErrorKind
import com.bharatinfohub.app.ui.UiError
import com.bharatinfohub.app.ui.theme.GlassTile
import com.bharatinfohub.app.ui.theme.LocalGlass
import com.bharatinfohub.app.ui.theme.LocalResContext

fun UiError.resolve(resContext: Context): String = when (this) {
    is UiError.Text -> message
    is UiError.Res -> when {
        argInt != null -> resContext.getString(resId, argInt)
        argStr != null -> resContext.getString(resId, argStr)
        else -> resContext.getString(resId)
    }
    is UiError.Mandi -> when (kind) {
        MandiErrorKind.RATE_LIMITED -> resContext.getString(R.string.mandi_error_rate_limit)
        MandiErrorKind.FORBIDDEN -> resContext.getString(R.string.mandi_error_forbidden, httpCode)
        MandiErrorKind.SERVER_ERROR -> resContext.getString(R.string.mandi_error_server, httpCode)
        MandiErrorKind.HTTP_ERROR -> resContext.getString(R.string.mandi_error_generic)
    }
}

@Composable
fun PickerBox(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    GlassTile(
        modifier = modifier,
        radius = 14.dp,
        enabled = enabled,
        onClick = if (enabled) onClick else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    color = if (enabled) p.textSecondary else p.textSecondary.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // maxLines = 2 so long State/UT names like
                // "Dadra and Nagar Haveli and Daman and Diu (UT)" stay readable.
                Text(
                    text = value.ifBlank { "-" },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) p.textPrimary else p.textSecondary.copy(alpha = 0.7f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = res.getString(R.string.cd_picker_arrow),
                tint = if (enabled) p.textSecondary else p.textSecondary.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = p.warning.copy(alpha = 0.16f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, p.warning.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = p.warning,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = res.getString(R.string.label_offline_banner),
                color = p.warning,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun NoticeBanner(
    text: String,
    modifier: Modifier = Modifier
) {
    val p = LocalGlass.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = p.warning.copy(alpha = 0.12f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, p.warning.copy(alpha = 0.42f))
    ) {
        Text(
            text = text,
            color = p.warning,
            fontSize = 11.5.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = p.error.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, p.error.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                color = p.error,
                fontSize = 12.sp,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp)
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text(
                        text = res.getString(R.string.btn_retry),
                        color = p.error,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun ResultActionRow(
    onCopy: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: Boolean? = null,
    onToggleFavorite: (() -> Unit)? = null
) {
    val p = LocalGlass.current
    val res = LocalResContext.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End
    ) {
        if (isFavorite != null && onToggleFavorite != null) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = res.getString(
                        if (isFavorite) R.string.cd_favorite_remove else R.string.cd_favorite_add
                    ),
                    tint = if (isFavorite) p.warning else p.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = res.getString(R.string.cd_copy),
                tint = p.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = res.getString(R.string.cd_share),
                tint = p.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
