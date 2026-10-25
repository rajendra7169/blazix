package com.blazify.video.ui.play

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily

// Android has its own casual letters, the ones its caption settings call Casual; a phone without them gets its usual letters.
internal actual val CasualLetters: FontFamily = FontFamily(Typeface.create("casual", Typeface.NORMAL))
