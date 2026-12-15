package ftl.android.app.game

import android.view.KeyEvent

/**
 * The Thor's A and B swapped (Claude, 2026-12-01): every window hands its key events through [swap] first, so the
 * button the game used for accept/left click is now the other one, and everything below (ThorPad, ShipPadPointer,
 * the editor, plain key input) keeps its own keycodes. Each event keeps its device, source, times and scancode.
 */
object FaceButtons {
    fun swap(e: KeyEvent): KeyEvent {
        val code = when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            else -> return e
        }
        return KeyEvent(e.downTime, e.eventTime, e.action, code, e.repeatCount, e.metaState, e.deviceId, e.scanCode,
            e.flags, e.source)
    }
}
