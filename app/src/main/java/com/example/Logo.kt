package com.example

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The app icon (same artwork as the launcher icon), cropped to the visible area. */
@Composable
fun AppLogo(size: Dp = 72.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.22f))) {
        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize().scale(1.5f))
        Image(painterResource(R.drawable.ic_launcher_foreground), stringResource(R.string.app_logo_desc), Modifier.fillMaxSize().scale(1.5f))
    }
}
