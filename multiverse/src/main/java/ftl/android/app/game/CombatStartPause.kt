package ftl.android.app.game

import android.content.Context

/** Tracks one pending pause per hostile contact, including ships that become hostile after dialogue. */
class CombatStartPause {
    private var hostileContact: Any? = null
    var isPending = false
        private set

    fun observe(contact: Any?) {
        if (hostileContact === contact) return
        hostileContact = contact
        isPending = contact != null
    }

    fun restorePending(pending: Boolean) {
        isPending = pending && hostileContact != null
    }

    fun consumeWhenReady(ready: Boolean): Boolean {
        if (!isPending || !ready) return false
        isPending = false
        return true
    }

    companion object {
        const val EXTRA_ENABLED = "combatAutoPause"
        private const val PREFS = "thor-gameplay"

        @JvmStatic fun enabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(EXTRA_ENABLED, true)

        @JvmStatic fun setEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(EXTRA_ENABLED, enabled).apply()
        }
    }
}
