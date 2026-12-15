package com.example.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.model.ArContentMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArModeSelector(selected: ArContentMode, onSelect: (ArContentMode) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        ArContentMode.entries.forEachIndexed { index, mode ->
            val label = when (mode) {
                ArContentMode.IMAGE -> "Image"
                ArContentMode.TWO_POINT_FIVE_D -> "2.5D"
                ArContentMode.VIDEO -> "Video"
            }
            SegmentedButton(selected = selected == mode, onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, ArContentMode.entries.size),
                modifier = Modifier.testTag("ar_mode_${mode.name}"),
                icon = { Icon(when (mode) {
                    ArContentMode.IMAGE -> Icons.Filled.Image
                    ArContentMode.TWO_POINT_FIVE_D -> Icons.Filled.Layers
                    ArContentMode.VIDEO -> Icons.Filled.PlayCircle
                }, contentDescription = null, modifier = Modifier.size(18.dp)) }) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
