package yard.drone.app.ui

import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp

/** Shows what a gamepad would press now. Fingers never see it. Goes before the clickable it belongs to. */
@Composable
internal fun Modifier.focusRing(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    val byButtons = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    return onFocusChanged { focused = it.hasFocus }
        .border(3.dp, if (focused && byButtons) StarGold else Color.Transparent, shape)
}

/** With a gamepad, the selection starts here. Without this it starts in the first box, and the keyboard opens. */
@Composable
internal fun Modifier.firstForPad(model: YardViewModel): Modifier {
    val asks = remember { FocusRequester() }
    val pad = model.controller.pad != null
    // Android selects nothing until the first press of a button, and then this has to be quick.
    val byButtons = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    LaunchedEffect(pad, byButtons) { if (pad) runCatching { asks.requestFocus() } }
    return focusRequester(asks)
}
