package io.github.loopthread.ferocastclient.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf

/** True while D-pad focus sits in the navigation rail. */
val LocalRailFocused = compositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }
