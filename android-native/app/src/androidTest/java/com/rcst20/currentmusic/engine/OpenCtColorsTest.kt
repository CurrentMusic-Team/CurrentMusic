package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Render real Material text against the production surface wrappers, with a hostile parent color. */
@RunWith(AndroidJUnit4::class)
class OpenCtColorsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun darkGlassPageUsesLightText() = checkScaffold(dark = true)
    @Test fun lightGlassPageUsesDarkText() = checkScaffold(dark = false)

    private fun checkScaffold(dark: Boolean) {
        val colors = if (dark) Dark else Light
        compose.setContent {
            MaterialTheme(colorScheme = colors) {
                CompositionLocalProvider(LocalContentColor provides Color.Red) {
                    OpenCtScaffold { padding -> Column(Modifier.padding(padding)) {
                        GlassPanel { Text("HHHH", Modifier.testTag("glass"), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
                        Text("HHHH", Modifier.testTag("body"), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    } }
                }
            }
        }
        assertInk("glass", colors.onSurface)
        assertInk("body", colors.onSurface)
    }

    @Test fun playerRestoresLightTextAndButtonsAfterLeavingFullscreen() {
        val fullscreen = mutableStateOf(false)
        compose.setContent {
            MaterialTheme(colorScheme = Light) {
                CompositionLocalProvider(LocalContentColor provides Color.Red) {
                    OpenCtPlayerSurface(fullscreen.value) { Column {
                        Text("HHHH", Modifier.testTag("body"), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = {}) { Text("HHHH", Modifier.testTag("button"), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
                    } }
                }
            }
        }
        assertInk("body", Light.onBackground)
        assertInk("button", Light.primary)
        compose.runOnIdle { fullscreen.value = true }
        assertInk("body", Color.White)
        assertInk("button", Dark.primary)
        compose.runOnIdle { fullscreen.value = false }
        assertInk("body", Light.onBackground)
        assertInk("button", Light.primary)
    }

    @Test fun errorOverlayKeepsReadableControlsInLightTheme() {
        compose.setContent {
            MaterialTheme(colorScheme = Light) {
                OpenCtVideoOverlay { Column {
                    Text("HHHH", Modifier.testTag("error"), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {}) { Text("HHHH", Modifier.testTag("retry"), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
                } }
            }
        }
        assertInk("error", Color.White)
        assertInk("retry", Dark.primary)
        // A 0.8 black scrim over a white frame is the lightest possible video backdrop.
        val contrast = (Dark.primary.luminance() + .05f) / (Color(0xFF333333).luminance() + .05f)
        assertTrue("Video actions must remain readable over a bright frame", contrast >= 4.5f)
    }

    private fun assertInk(tag: String, expected: Color) {
        val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
        var found = false
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val actual = pixels[x, y]
            if (abs(actual.red - expected.red) < .02f && abs(actual.green - expected.green) < .02f && abs(actual.blue - expected.blue) < .02f) found = true
        }
        assertTrue("$tag must render the theme foreground $expected", found)
    }
}
