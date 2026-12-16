package com.containarr

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.containarr.ui.theme.ContainarrTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun screensWithoutScaffoldsFollowThemeChanges() {
        val dark = mutableStateOf(true)
        var background = Color.Unspecified
        var foreground = Color.Unspecified
        var content = Color.Unspecified
        compose.setContent {
            ContainarrTheme(darkTheme = dark.value, dynamicColor = false) {
                background = MaterialTheme.colorScheme.background
                foreground = MaterialTheme.colorScheme.onBackground
                content = LocalContentColor.current
                Text("Connect to Containarr")
            }
        }

        for (night in listOf(true, false)) {
            compose.runOnIdle { dark.value = night }
            val screen = compose.onRoot().captureToImage().toPixelMap()
            assertEquals(background.toArgb(), screen[screen.width / 2, screen.height / 2].toArgb())
            assertEquals(foreground, content)
        }
    }
}
