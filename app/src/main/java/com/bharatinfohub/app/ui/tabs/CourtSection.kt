package com.bharatinfohub.app.ui.tabs

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.R
import com.bharatinfohub.app.ui.MainUiState
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.components.ErrorBanner
import com.bharatinfohub.app.ui.openInAppTab
import com.bharatinfohub.app.ui.theme.LocalResContext

@Composable
fun CourtSection(
    state: MainUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val res = LocalResContext.current

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = { viewModel.loadEcourtsCaptcha() },
            enabled = !state.ecourtsCaptchaBusy,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = when {
                    state.ecourtsCaptchaBusy -> res.getString(R.string.label_loading)
                    state.ecourtsCaptchaBitmap == null -> res.getString(R.string.btn_load_captcha)
                    else -> res.getString(R.string.btn_refresh_captcha)
                },
                fontSize = 12.sp
            )
        }
        OutlinedButton(onClick = { openInAppTab(context, res, "https://vaad.up.gov.in/") }) {
            Text(res.getString(R.string.btn_up_rccms), fontSize = 12.sp)
        }
    }

    if (state.ecourtsCaptchaDecodeError) {
        ErrorBanner(
            message = res.getString(R.string.error_captcha_decode),
            onRetry = { viewModel.loadEcourtsCaptcha() }
        )
    }

    state.ecourtsCaptchaBitmap?.let { bmp ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = res.getString(R.string.cd_captcha_image),
                modifier = Modifier.height(46.dp)
            )
            OutlinedTextField(
                value = state.ecourtsCaptchaInput,
                onValueChange = { viewModel.updateEcourtsCaptchaInput(it) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                label = { Text(res.getString(R.string.label_captcha)) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            )
        }
    }
}
