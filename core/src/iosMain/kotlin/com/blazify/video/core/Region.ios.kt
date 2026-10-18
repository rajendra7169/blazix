package com.blazify.video.core

import platform.Foundation.NSLocale
import platform.Foundation.countryCode
import platform.Foundation.currentLocale

internal actual fun phoneCountry(): String? = NSLocale.currentLocale.countryCode
