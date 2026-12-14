package com.junior0310.caramp.services.i18n

import com.junior0310.caramp.Core

class Translations(private val core: Core) : _Translations() {
    val defaultLocaleCode = "en"

    fun supports(locale: String) = localeCodes.contains(locale)

    fun parse(locale: String) = core.applicationContext.assets.open("i18n/${locale}.json").use {
        Translation.fromInputStream(it)
    }
}
