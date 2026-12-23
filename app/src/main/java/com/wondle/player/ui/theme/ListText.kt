package com.wondle.player.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.wondle.player.R

/**
 * Letters for names of songs, which can be long. Their pixels are much finer than those of labels
 * and keys. Android uses its own letters for scripts this font doesn't have, such as Arabic.
 */
val FinePixels = FontFamily(Font(R.font.jersey15))

object ListText {
    val title = TextStyle(fontFamily = FinePixels, fontSize = 18.sp, lineHeight = 19.sp)
    val detail = TextStyle(fontFamily = FinePixels, fontSize = 15.sp, lineHeight = 17.sp)
    val small = TextStyle(fontFamily = FinePixels, fontSize = 15.sp, lineHeight = 16.sp)
    val large = TextStyle(fontFamily = FinePixels, fontSize = 23.sp, lineHeight = 23.sp)
}
