package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object LibraryRoute

@Serializable
data class ReaderRoute(
    val fileName: String,
    val remoteHref: String,
    val isSaved: Boolean,
    val isRelato: Boolean = false,
)

@Serializable
data object TtsSettingsRoute

@Serializable
data class AudiobookPlayerRoute(
    val audiobookKey: String,
)

@Serializable
data class TimelineRoute(
    val bookFileName: String,
    val initialTab: Int = 1,
)

@Serializable
data object ReadingDiaryRoute
