package com.wepo.oa.data

import kotlinx.serialization.Serializable

@Serializable
data class TranslationResponse(
    val translatedText: String = "",
    val target: String = "",
    val cached: Boolean = false
)
