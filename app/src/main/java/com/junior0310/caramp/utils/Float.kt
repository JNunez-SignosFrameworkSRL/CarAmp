package com.junior0310.caramp.utils

fun Float.toSafeFinite() = if (!isFinite()) 0f else this
