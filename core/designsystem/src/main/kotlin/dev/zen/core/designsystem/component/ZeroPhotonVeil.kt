package dev.zen.core.designsystem.component

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.zen.core.designsystem.R
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.isReducedMotionEnabled

/**
 * For what lies under a [ZeroPhotonVeil]: while [veiled], it leaves the accessibility tree, so
 * TalkBack cannot find (or press) controls the user cannot see and reaches only the veil's own
 * wake surface. The controls return with the light.
 */
fun Modifier.hiddenUnderVeil(veiled: Boolean): Modifier = if (veiled) clearAndSetSemantics {} else this

@Composable
fun ZeroPhotonVeil(
    visible: Boolean,
    modifier: Modifier = Modifier,
    pitchBlack: Boolean = false,
    onTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onTapLabel: String? = null,
    onLongPressLabel: String? = null,
    blindController: BlindInputController? = null,
    surfaceSemantics: Modifier = Modifier,
    content: @Composable BoxScope.(contentColor: Color) -> Unit = {},
) {
    val veilBackground = Color.Black
    val contentColor = ZenTheme.colors.veilContent
    val interactionSource = remember { MutableInteractionSource() }
    val veilDescription = stringResource(R.string.veil_description)
    val reducedMotion = isReducedMotionEnabled()

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(animationSpec = tween(durationMillis = if (reducedMotion) 0 else 240)),
        exit = fadeOut(animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180)),
    ) {
        val inputModifier =
            when {
                blindController != null -> Modifier.blindInputSurface(blindController)

                onTap != null || onLongPress != null ->
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClickLabel = onTapLabel,
                        onLongClick = onLongPress,
                        onLongClickLabel = onLongPressLabel,
                        onClick = onTap ?: {},
                    )

                else -> Modifier
            }
        Box(
            modifier =
            Modifier
                .fillMaxSize()
                .background(veilBackground)
                .testTag("zero_photon_veil")
                .semantics { contentDescription = veilDescription }
                .then(surfaceSemantics)
                .then(inputModifier),
            contentAlignment = Alignment.Center,
        ) {
            if (!pitchBlack) {
                content(contentColor)
            }
        }
    }
}

@Composable
fun ScreenBrightnessEffect(
    dimmed: Boolean,
    dimmedBrightness: Float = 0.01f,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val token = remember { Any() }

    DisposableEffect(activity, view, dimmed, dimmedBrightness) {
        val window = activity?.window
        val requests = WindowRequests.of(view)
        fun show(brightness: Float) {
            if (window == null) return
            val params = window.attributes
            params.screenBrightness = brightness
            window.attributes = params
        }
        val wanted = if (dimmed) dimmedBrightness.coerceIn(0.01f, 1f) else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val current = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        show(requests.requestBrightness(token, wanted, current))
        // Another screen's request (one arriving in a transition) outlives this one's clean-up.
        onDispose { show(requests.releaseBrightness(token)) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
