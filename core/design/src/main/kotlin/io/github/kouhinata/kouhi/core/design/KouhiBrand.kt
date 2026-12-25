package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** Owner logo 29dp above the KOUHI wordmark in 10.5dp display caps. */
@Composable
fun KouhiBrandLockup(modifier: Modifier = Modifier) {
    val colors = KouhiTheme.colors
    val density = LocalDensity.current
    Column(
        modifier = modifier.height(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.kouhi_logo_mark),
            contentDescription = null,
            modifier = Modifier.size(29.dp),
        )
        Spacer(Modifier.height(1.dp))
        // The lockup is fixed artwork; keep it intact when the system font is scaled up.
        CompositionLocalProvider(LocalDensity provides Density(density.density)) {
            KouhiText(
                text = stringResource(R.string.brand_wordmark),
                style = KouhiType.wordmark,
                color = colors.text,
                maxLines = 1,
            )
        }
    }
}

/**
 * The 48dp masthead: the brand lockup and an optional trailing action on the end edge
 * (Library hosts its Sort button here). No other text, per TOKENS.md section 8.
 */
@Composable
fun KouhiMasthead(
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KouhiBrandLockup()
        Spacer(Modifier.weight(1f))
        actions()
    }
}
