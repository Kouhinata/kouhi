package io.github.kouhinata.kouhi.core.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Screen title block: 34dp display title over an italic subtitle. */
@Composable
fun KouhiScreenTitle(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val colors = KouhiTheme.colors
    Column(
        modifier = modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 10.dp),
    ) {
        KouhiText(
            text = title,
            style = KouhiType.displayXl,
            color = colors.text,
            modifier = Modifier.semantics { heading() },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(5.dp))
        KouhiText(
            text = subtitle,
            style = KouhiType.screenSubtitle,
            color = colors.muted,
        )
    }
}
