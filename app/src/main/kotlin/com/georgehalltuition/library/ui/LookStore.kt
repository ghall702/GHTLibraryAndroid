package com.georgehalltuition.library.ui

import android.content.Context
import androidx.core.content.edit
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Remembers the chosen look on this device, and for whom, so a different person is asked afresh. */
class LookStore(context: Context) {
    data class Choice(val look: Look?, private val person: String?) {
        /** What to show; before anyone has chosen, the liveliest. */
        val shown get() = look ?: Look.PLAYGROUND

        fun isBy(personId: String) = look != null && person == mark(personId)
    }

    private val prefs = context.getSharedPreferences("look", Context.MODE_PRIVATE)
    private val _choice = MutableStateFlow(
        Choice(Look.entries.firstOrNull { it.name == prefs.getString("look", null) }, prefs.getString("person", null)),
    )
    val choice: StateFlow<Choice> = _choice.asStateFlow()

    fun pick(look: Look, personId: String) {
        prefs.edit { putString("look", look.name).putString("person", mark(personId)) }
        _choice.value = Choice(look, mark(personId))
    }

    private companion object {
        fun mark(personId: String) =
            MessageDigest.getInstance("SHA-256").digest(personId.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    }
}
