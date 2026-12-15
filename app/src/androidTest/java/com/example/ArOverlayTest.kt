package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.HeritageCatalog
import com.example.ui.screens.ArFloatingOverlayScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun liveOverlay_showsEveryLandmarkAndResetsWithoutCycling() {
        val selectedId = mutableStateOf(HeritageCatalog.landmarks.first().id)
        var resetCount = 0
        var cycleCount = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                ArFloatingOverlayScreen(
                    landmarkId = selectedId.value,
                    landmarks = HeritageCatalog.landmarks,
                    visitedPassportIds = emptySet(),
                    hasBottomBar = false,
                    onCycleLandmark = { cycleCount++ },
                    onTogglePassport = {},
                    onOpenDossier = {},
                    onNavigateHere = {},
                    onReturnToViewfinder = { resetCount++ },
                    onCloseAr = { resetCount++ },
                    isLiveCamera = true
                )
            }
        }
        HeritageCatalog.landmarks.forEach { landmark ->
            compose.runOnIdle { selectedId.value = landmark.id }
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithContentDescription(landmark.title).assertIsDisplayed()
            compose.onNodeWithTag("overlay_reticle_card_cycle").assertIsNotEnabled()
        }
        compose.onNodeWithTag("overlay_return_viewfinder_button").performClick()
        compose.onNodeWithTag("overlay_close_button").performClick()
        compose.runOnIdle {
            assertEquals(2, resetCount)
            assertEquals(0, cycleCount)
        }
    }

    @Test
    fun manualOverlay_isLabeledAsPreviewAndAllowsCycling() {
        var cycleCount = 0
        compose.setContent {
            MaterialTheme {
                ArFloatingOverlayScreen(
                    landmarkId = HeritageCatalog.landmarks.first().id,
                    landmarks = HeritageCatalog.landmarks,
                    visitedPassportIds = emptySet(),
                    hasBottomBar = false,
                    onCycleLandmark = { cycleCount++ },
                    onTogglePassport = {},
                    onOpenDossier = {},
                    onNavigateHere = {},
                    onReturnToViewfinder = {},
                    onCloseAr = {}
                )
            }
        }
        compose.onNodeWithText("Landmark Preview").assertIsDisplayed()
        compose.onNodeWithTag("overlay_reticle_card_cycle").performClick()
        compose.runOnIdle { assertEquals(1, cycleCount) }
    }
}
