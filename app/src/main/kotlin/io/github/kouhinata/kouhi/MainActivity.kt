package io.github.kouhinata.kouhi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import io.github.kouhinata.kouhi.core.design.KouhiTab
import io.github.kouhinata.kouhi.core.design.KouhiTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            KouhiTheme {
                var selectedTab by rememberSaveable { mutableStateOf(KouhiTab.Library) }
                KouhiApp(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    versionName = BuildConfig.VERSION_NAME,
                )
            }
        }
    }
}
