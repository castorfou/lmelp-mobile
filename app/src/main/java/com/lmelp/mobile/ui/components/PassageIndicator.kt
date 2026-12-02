package com.lmelp.mobile.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lmelp.mobile.data.model.PassageUi
import kotlin.math.roundToLong

/** « Passage 11 min » : durée arrondie à la minute, « < 1 min » en dessous de 30 s (issue #197). */
fun formatPassageLabel(dureeMs: Long): String {
    val minutes = (dureeMs / 60_000.0).roundToLong()
    return if (minutes < 1) "Passage < 1 min" else "Passage $minutes min"
}

/** Indique qu'un livre a un Passage écoutable dans l'émission ; lecture par le rond ▶ (#199). */
@Composable
fun PassageIndicator(passage: PassageUi, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Outlined.Headphones,
            contentDescription = null,
            modifier = Modifier.size(14.dp).padding(end = 2.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = formatPassageLabel(passage.dureeMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
