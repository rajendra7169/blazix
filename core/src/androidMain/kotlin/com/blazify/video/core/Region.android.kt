package com.blazify.video.core

internal actual fun phoneCountry(): String? = java.util.Locale.getDefault().country
