package com.velo.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Text
import com.velo.wear.R
import com.velo.wear.theme.OledBlack
import com.velo.wear.theme.TimeWhite

private const val TONAL_BUTTON_CONTAINER_HEX = 0xFF27272BL
private const val EXPLANATION_TEXT_COLOR_HEX = 0xFFA3A3A3L
private val TonalButtonContainer = Color(TONAL_BUTTON_CONTAINER_HEX)
private val ExplanationTextColor = Color(EXPLANATION_TEXT_COLOR_HEX)

@Composable
@Suppress("FunctionNaming")
fun WearPermissionScreen(
    isPermanentlyDenied: Boolean,
    onGrantClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PermissionExplanationText(isPermanentlyDenied = isPermanentlyDenied)
            Spacer(modifier = Modifier.height(14.dp))
            PermissionActionButton(
                isPermanentlyDenied = isPermanentlyDenied,
                onGrantClick = onGrantClick,
                onOpenSettingsClick = onOpenSettingsClick
            )
        }
    }
}

@Composable
@Suppress("FunctionNaming")
private fun PermissionExplanationText(isPermanentlyDenied: Boolean) {
    val titleRes = if (isPermanentlyDenied) {
        R.string.permission_denied_title
    } else {
        R.string.permission_rationale_title
    }
    val messageRes = if (isPermanentlyDenied) {
        R.string.permission_denied_message
    } else {
        R.string.permission_rationale_message
    }

    Text(
        text = stringResource(titleRes),
        color = TimeWhite,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = stringResource(messageRes),
        color = ExplanationTextColor,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        lineHeight = 16.sp
    )
}

@Composable
@Suppress("FunctionNaming")
private fun PermissionActionButton(
    isPermanentlyDenied: Boolean,
    onGrantClick: () -> Unit,
    onOpenSettingsClick: () -> Unit
) {
    val buttonTextRes = if (isPermanentlyDenied) {
        R.string.permission_open_settings_button
    } else {
        R.string.permission_grant_button
    }

    Button(
        onClick = if (isPermanentlyDenied) onOpenSettingsClick else onGrantClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = TonalButtonContainer,
            contentColor = TimeWhite
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = stringResource(buttonTextRes),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
