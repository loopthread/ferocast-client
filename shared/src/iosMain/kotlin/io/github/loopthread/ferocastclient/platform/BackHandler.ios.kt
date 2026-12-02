@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
)

package io.github.loopthread.ferocastclient.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import platform.darwin.NSObject
import platform.darwin.sel_registerName
import platform.UIKit.UIGestureRecognizerStateEnded
import platform.UIKit.UIScreenEdgePanGestureRecognizer
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents

/** One dispatcher per Compose window so iPad scenes never invoke another window's back stack. */
class IosBackDispatcher {
    var enabled: Boolean = false
    var onBack: (() -> Unit)? = null
    var recognizer: UIScreenEdgePanGestureRecognizer? = null
}

val LocalIosBackDispatcher = compositionLocalOf { IosBackDispatcher() }

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val dispatcher = LocalIosBackDispatcher.current
    val current by rememberUpdatedState(onBack)
    DisposableEffect(dispatcher, enabled) {
        dispatcher.enabled = enabled
        dispatcher.onBack = { current() }
        dispatcher.recognizer?.setEnabled(enabled)
        onDispose {
            if (dispatcher.enabled == enabled) {
                dispatcher.enabled = false
                dispatcher.onBack = null
                dispatcher.recognizer?.setEnabled(false)
            }
        }
    }
}

private class EdgeBackTarget(private val dispatcher: IosBackDispatcher) : NSObject() {
    @ObjCAction
    fun handleEdgeBack(gesture: UIScreenEdgePanGestureRecognizer) {
        if (!dispatcher.enabled || gesture.state != UIGestureRecognizerStateEnded) return
        val view = gesture.view ?: return
        val translationX = gesture.translationInView(view).useContents { x }
        if (translationX > 60.0) dispatcher.onBack?.invoke()
    }
}

fun installIosBackGesture(controller: platform.UIKit.UIViewController, dispatcher: IosBackDispatcher) {
    val target = EdgeBackTarget(dispatcher)
    val recognizer = UIScreenEdgePanGestureRecognizer(
        target = target,
        action = sel_registerName("handleEdgeBack:"),
    ).apply {
        edges = platform.UIKit.UIRectEdgeLeft
        setEnabled(dispatcher.enabled)
    }
    dispatcher.recognizer = recognizer
    controller.view.addGestureRecognizer(recognizer)
}
