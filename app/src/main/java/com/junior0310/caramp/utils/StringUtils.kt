package com.junior0310.caramp.utils

fun String.withCase(sensitive: Boolean) = if (!sensitive) lowercase() else this
