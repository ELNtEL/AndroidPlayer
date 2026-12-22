package com.wondle.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import coil3.compose.AsyncImage
import com.wondle.player.data.Cover

/** The fallback tile is always underneath, so a missing cover never leaves a hole. */
@Composable
fun CoverImage(
    cover: Cover,
    name: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(4.dp),
    letterStyle: TextStyle = MaterialTheme.typography.titleLarge,
) {
    // The same album always gets the same muted colour. Multiplying spreads out similar names.
    val tile = remember(name) { Color.hsl((name.hashCode() * -1640531527 ushr 16) % 360f, 0.28f, 0.24f) }
    Box(
        modifier.clip(shape).background(tile).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪",
            style = letterStyle,
            color = Color.White.copy(alpha = 0.6f),
        )
        AsyncImage(
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
