package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.LocalPlatformContext
import coil3.network.ktor3.KtorNetworkFetcherFactory
import io.github.loopthread.ferocastclient.data.api.AppContainer

private val LocalAppImageLoader = compositionLocalOf<ImageLoader?> { null }

/** One authenticated Coil loader/cache per app container, shared by every common screen. */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun ProvideAppImageLoader(container: AppContainer, content: @Composable () -> Unit) {
    val context = LocalPlatformContext.current
    val loader = remember(container, context) {
        ImageLoader.Builder(context)
            .components { add(KtorNetworkFetcherFactory(container.api.client)) }
            .build()
    }
    CompositionLocalProvider(LocalAppImageLoader provides loader, content = content)
}

@Composable
fun rememberAppImageLoader(): ImageLoader =
    LocalAppImageLoader.current ?: error("AppImageLoader is not provided")
