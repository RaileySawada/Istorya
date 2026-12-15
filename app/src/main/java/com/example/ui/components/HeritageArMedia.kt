package com.example.ui.components

import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.HeritageVideos
import com.example.model.ArContentMode
import com.example.model.HeritageLandmark
import com.example.model.MarkerGeometry
import com.example.model.VideoPlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HeritageArMedia(landmark: HeritageLandmark, mode: ArContentMode, onModeSelect: (ArContentMode) -> Unit,
    marker: MarkerGeometry?, scene: HeritageArSceneState, trackingVisible: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val video by androidx.compose.runtime.key(landmark.id) {
        produceState<Result<Uri?>?>(null) {
            value = withContext(Dispatchers.IO) { runCatching { HeritageVideos.resolve(context, landmark.id) } }
        }
    }
    val playbackStates = remember { mutableMapOf<String, VideoPlaybackState>() }
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val mediaArea = Modifier.systemBarsPadding().padding(top = 80.dp,
        end = if (landscape) 336.dp else 16.dp, start = 16.dp, bottom = if (landscape) 16.dp else minOf(280f, configuration.screenHeightDp * 0.4f).dp + 40.dp)
    Crossfade(mode, modifier.testTag("ar_content_${mode.name}"), tween(220), label = "heritage_content") { displayedMode ->
        when (displayedMode) {
            ArContentMode.TWO_POINT_FIVE_D -> HeritageArScene(landmark, marker, true, scene, Modifier.fillMaxSize(), isVisible = trackingVisible && mode == ArContentMode.TWO_POINT_FIVE_D)
            ArContentMode.IMAGE -> Box(Modifier.fillMaxSize().then(mediaArea), contentAlignment = Alignment.Center) {
                AnimatedHeritageImage(landmark.heroDrawableResId, landmark.title, Modifier.widthIn(max = 560.dp).fillMaxWidth())
            }
            ArContentMode.VIDEO -> BoxWithConstraints(Modifier.fillMaxSize().then(mediaArea), contentAlignment = Alignment.Center) {
                val viewport = Modifier
                    .width(minOf(maxWidth, maxHeight * 1.6f)).aspectRatio(1.6f)
                    .clip(MaterialTheme.shapes.large)
                Box(viewport) {
                    val result = video
                    val uri = result?.getOrNull()
                    when {
                        result == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        uri != null -> androidx.compose.runtime.key(uri) {
                            HeritageVideoPlayer(uri, playbackStates[landmark.id] ?: VideoPlaybackState(),
                                { playbackStates[landmark.id] = it }, Modifier.fillMaxSize(), active = mode == ArContentMode.VIDEO) {
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                                    Color.Black.copy(alpha = 0.15f), Color.Transparent, Color.Black.copy(alpha = 0.8f))))) {
                                    Text(landmark.title, Modifier.align(Alignment.BottomStart).padding(16.dp),
                                        color = Color.White, style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        else -> Surface(Modifier.align(Alignment.Center).testTag("video_unavailable"), shape = MaterialTheme.shapes.large) {
                            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Video unavailable", style = MaterialTheme.typography.titleMedium)
                                Text(if (result.isFailure) "The local video library could not be opened."
                                    else "The video for this heritage site is not yet available.")
                                TextButton(onClick = { onModeSelect(ArContentMode.TWO_POINT_FIVE_D) }) { Text("Return to 2.5D") }
                            }
                        }
                    }
                }
            }
        }
    }
}
