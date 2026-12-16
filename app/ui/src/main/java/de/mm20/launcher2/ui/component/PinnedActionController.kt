package de.mm20.launcher2.ui.component

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import org.json.JSONArray
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

internal data class PinnedActionState(val ids: Set<String>, val order: List<String>)

internal class PinnedActionController(private val prefs: SharedPreferences, private val key: String?) {
    var state by mutableStateOf(read())
        private set

    private fun read(): PinnedActionState {
        if (key == null) return PinnedActionState(emptySet(), emptyList())
        val ids = prefs.getStringSet(key, emptySet())?.toSet().orEmpty()
        val order = runCatching {
            val json = JSONArray(prefs.getString("$key.order", "[]"))
            List(json.length()) { json.getString(it) }
        }.getOrDefault(emptyList())
        return PinnedActionState(ids, order)
    }

    fun reload() { state = read() }
    fun ordered(available: List<String>): List<String> = PinnedActionOrder.resolve(state.ids, state.order, available)

    private fun save(ids: Set<String>, order: List<String>) {
        if (key == null) return
        prefs.edit().putStringSet(key, ids).putString("$key.order", JSONArray(order).toString()).apply()
        state = PinnedActionState(ids, order)
    }

    fun toggle(id: String, available: List<String>) {
        val order = ordered(available)
        if (id in state.ids) save(state.ids - id, order - id)
        else save(state.ids + id, order + id)
    }

    fun move(id: String, delta: Int, available: List<String>) {
        save(state.ids, PinnedActionOrder.move(ordered(available), available, id, delta))
    }

    fun reset() {
        if (key == null) return
        prefs.edit().remove(key).remove("$key.order").apply()
        state = PinnedActionState(emptySet(), emptyList())
    }
}

@Composable
internal fun rememberPinnedActionController(key: String?): PinnedActionController {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("telos_hud_pins", Context.MODE_PRIVATE) }
    val controller = remember(prefs, key) { PinnedActionController(prefs, key) }
    DisposableEffect(prefs, key, controller) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key || changed == "$key.order") controller.reload()
        }
        if (key != null) prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return controller
}

@Composable
internal fun PinnedActionMoveButtons(controller: PinnedActionController, action: TelosHudAction, available: List<String>) {
    val visible = controller.ordered(available).filter { it in available }
    val index = visible.indexOf(action.id)
    val up = stringResource(I18nR.string.pdft_move_up)
    val down = stringResource(I18nR.string.pdft_move_down)
    Row {
        IconButton(enabled = index > 0, onClick = { controller.move(action.id, -1, available) }) {
            Icon(painterResource(BaseR.drawable.keyboard_arrow_up_24px), "$up: ${action.label}")
        }
        IconButton(enabled = index >= 0 && index < visible.lastIndex, onClick = { controller.move(action.id, 1, available) }) {
            Icon(painterResource(BaseR.drawable.keyboard_arrow_down_24px), "$down: ${action.label}")
        }
    }
}
