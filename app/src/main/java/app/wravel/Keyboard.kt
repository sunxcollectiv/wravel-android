//
//  Keyboard.kt
//  wravel
//

package app.wravel

import android.view.View
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

/**
 * About how long the keyboard takes to come up or go away, for scrolling that would
 * otherwise be worked out from room that's still changing.
 */
private val keyboardSettlingTime = 350.milliseconds

/** The room kept between a field being typed in and whatever is under it. */
private val fieldGap = 12.dp

/**
 * Whether the on-screen keyboard is up, or on its way: it changes once, as the keyboard
 * starts to move. A hardware keyboard's thin bar doesn't count.
 */
@Composable
fun isKeyboardUp(): Boolean {
    val density = LocalDensity.current
    val keyboard = WindowInsets.imeAnimationTarget
    val navigationBars = WindowInsets.navigationBars
    val isUp by remember(density, keyboard, navigationBars) {
        derivedStateOf {
            keyboard.getBottom(density) - navigationBars.getBottom(density) > with(density) { 100.dp.toPx() }
        }
    }
    return isUp
}

/** The least height over the keyboard that has room for more than what's typed in. */
private val roomyHeight = 300.dp

/**
 * Whether the keyboard leaves so little of the screen, as on a phone on its side, that
 * a form or popup needs all of it for the field being typed in. What's dropped for that
 * is back once the keyboard is put away.
 */
@Composable
fun isKeyboardCramping(): Boolean {
    val density = LocalDensity.current
    val keyboard = WindowInsets.imeAnimationTarget
    val isKeyboardUp = isKeyboardUp()

    // The app's one view fills the window, changing height as the device is turned.
    val view = LocalView.current
    var windowHeight by remember(view) { mutableIntStateOf(view.height) }
    DisposableEffect(view) {
        val listener = View.OnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ -> windowHeight = bottom - top }
        view.addOnLayoutChangeListener(listener)
        onDispose { view.removeOnLayoutChangeListener(listener) }
    }

    val leavesLittle by remember(density, view, keyboard) {
        derivedStateOf {
            windowHeight > 0 && windowHeight - keyboard.getBottom(density) < with(density) { roomyHeight.toPx() }
        }
    }
    return isKeyboardUp && leavesLittle
}

/**
 * For a form's content, inside what scrolls it: tapping blank space around its fields
 * and buttons, which take their own taps, puts the keyboard away.
 */
fun Modifier.tapOutsideDismissesKeyboard(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    pointerInput(focusManager) { detectTapGestures { focusManager.clearFocus() } }
}

/**
 * For the box around a text field, before its padding: tapping the edges starts typing
 * in the field `focusRequester` is on.
 */
fun Modifier.edgesStartTyping(focusRequester: FocusRequester): Modifier = composed {
    val keyboard = LocalSoftwareKeyboardController.current
    pointerInput(focusRequester) {
        detectTapGestures {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
}

/**
 * For the box around a text field, before its padding: keeps all of it in view, with a
 * gap under it, while it's typed in. A field only keeps its cursor in view by itself.
 * It scrolls as the keyboard comes up and as the field grows with its text, and leaves
 * the form be otherwise, so it can be scrolled to see something else while typing.
 */
fun Modifier.keepsInView(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val isKeyboardUp = isKeyboardUp()
    val gap = with(LocalDensity.current) { fieldGap.toPx() }

    LaunchedEffect(hasFocus, isKeyboardUp, size) {
        if (!hasFocus) return@LaunchedEffect
        delay(keyboardSettlingTime)
        requester.bringIntoView(Rect(Offset.Zero, size.toSize()).let { it.copy(bottom = it.bottom + gap) })
    }
    bringIntoViewRequester(requester)
        .onFocusChanged { hasFocus = it.hasFocus }
        .onSizeChanged { size = it }
}

// MARK: - Lists under a field

/**
 * Scrolls a form so a list of suggestions shows under its field, above the keyboard.
 * Put `formContent` on the form's content, and provide this as `LocalFormListRoom`.
 */
@Stable
class FormListRoom(private val scroll: ScrollState) {
    /** The form's whole content, scrolled or not. */
    internal var content by mutableStateOf<LayoutCoordinates?>(null)

    /** Which field's list is showing, so one going doesn't undo another's coming. */
    private var owner: Any? = null

    /** The bottom edge of the list, in the form's content; zero without one. */
    var listBottom by mutableIntStateOf(0)
        private set

    fun listMoved(owner: Any, list: LayoutCoordinates) {
        val content = content?.takeIf { it.isAttached && list.isAttached } ?: return
        this.owner = owner
        listBottom = (content.localPositionOf(list, Offset.Zero).y + list.size.height).roundToInt()
    }

    fun listGone(owner: Any) {
        if (this.owner !== owner) return
        this.owner = null
        listBottom = 0
    }

    /**
     * Scrolls up just far enough to show the end of the list, with `gap` under it, but
     * never past the field itself; a list too long for that is there to scroll.
     */
    suspend fun reveal(field: LayoutCoordinates, gap: Float) {
        val content = content?.takeIf { it.isAttached && field.isAttached } ?: return
        if (listBottom == 0) return
        val fieldTop = content.localPositionOf(field, Offset.Zero).y - gap
        val target = minOf(fieldTop, listBottom + gap - scroll.viewportSize)
        if (target > scroll.value) scroll.animateScrollTo(target.roundToInt())
    }
}

/** The form a field is in, to make room in for its list; null outside one that scrolls. */
val LocalFormListRoom = compositionLocalOf<FormListRoom?> { null }

/**
 * For a form's content, between the modifier that scrolls it and its padding: makes it
 * tall enough to scroll to the end of a list floating past the end of it.
 */
fun Modifier.formContent(room: FormListRoom): Modifier = composed {
    val gap = with(LocalDensity.current) { fieldGap.roundToPx() }
    val wanted = if (room.listBottom > 0) room.listBottom + gap else 0
    // At once for a list that's shown, so it can be scrolled to, and eased away after.
    val minHeight by animateIntAsState(wanted, if (wanted > 0) snap() else AppAnimation.snappy(0.3), label = "list room")
    this
        .onPlaced { room.content = it }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, maxOf(placeable.height, minHeight)) { placeable.place(0, 0) }
        }
}

/** What a field tells the form it's in about its list; see `rememberFieldList`. */
@Stable
class FieldList(private val room: FormListRoom?) {
    internal var field: LayoutCoordinates? = null

    /** For the field the list hangs under. */
    val fieldModifier: Modifier = Modifier.onGloballyPositioned { field = it }

    /** For the list itself. */
    val listModifier: Modifier =
        if (room == null) Modifier else Modifier.onGloballyPositioned { room.listMoved(this, it) }
}

/**
 * Has the form around a field make room for the list under it, and scroll to show it,
 * while `isShowing`: as it first shows, as the keyboard comes up, and as it grows.
 */
@Composable
fun rememberFieldList(isShowing: Boolean): FieldList {
    val room = LocalFormListRoom.current
    val list = remember(room) { FieldList(room) }
    val gap = with(LocalDensity.current) { fieldGap.toPx() }
    val isKeyboardUp = isKeyboardUp()
    if (room != null) {
        LaunchedEffect(room, isShowing, isKeyboardUp, room.listBottom) {
            if (!isShowing || room.listBottom == 0) return@LaunchedEffect
            delay(keyboardSettlingTime)
            list.field?.let { room.reveal(it, gap) }
        }
        DisposableEffect(room, isShowing) {
            onDispose { if (isShowing) room.listGone(list) }
        }
    }
    return list
}
