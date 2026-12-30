package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import io.github.mikamakescode.tudu.tr

/** A planned meal in PantryNanny. See backend/app/kitchen_routes.py. */
@Serializable
data class Meal(
    val id: String,
    val day: String,
    /** breakfast, lunch, snack or dinner */
    val slot: String = "dinner",
    val title: String,
    /** Its recipe, if it has one. */
    val url: String = "",
    val minutes: Int? = null,
    val note: String = "",
    val cooked: Boolean = false,
    /** Ingredients that aren't in the house. */
    val missing: List<String> = emptyList(),
)

/** A line on the shopping list. */
@Serializable
data class ShopItem(
    val id: String,
    val name: String,
    val amount: String = "",
    val note: String = "",
    val store: String = "",
    val checked: Boolean = false,
) {
    /** "2 l milk", as it is written to change it. */
    val text: String get() = if (amount.isEmpty()) name else "$amount $name"
}

@Serializable
data class KitchenState(
    val connected: Boolean = false,
    val url: String = "",
    /** Why the lists are empty although it's connected. */
    val problem: String = "",
    val meals: List<Meal> = emptyList(),
    val items: List<ShopItem> = emptyList(),
    /** After adding: what went on the list, and what was on it already. */
    val added: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
) {
    val open: List<ShopItem> get() = items.filter { !it.checked }

    /** The missing ingredients of a meal that aren't on the list yet. */
    fun toBuy(m: Meal): List<String> {
        if (m.cooked) return emptyList()
        val listed = open.map { sameName(it.name) }.toSet()
        return m.missing.filter { sameName(it) !in listed }
    }

    /** What happened after adding, in words. */
    fun told(): String = when {
        added.size == 1 -> tr("{added} is on the shopping list", "added" to added[0])
        added.isNotEmpty() -> tr("{n} things put on the shopping list", "n" to added.size)
        skipped.size == 1 -> tr("{skipped} is on the list already", "skipped" to skipped[0])
        skipped.isNotEmpty() -> tr("They are on the list already")
        else -> tr("Nothing is missing")
    }
}

private fun sameName(s: String) = s.trim().replace(Regex("\\s+"), " ").lowercase()

/** Something to buy: "2 l milk", or "milk" with the amount apart. */
@Serializable
data class ShopLine(val text: String, val amount: String = "")

/** Lines to put on the list, and what they are for. */
@Serializable
data class ShopAdd(val items: List<ShopLine>, val source: String = "")

@Serializable
data class KitchenUnsent(val ticks: Map<String, Boolean> = emptyMap(), val adds: List<ShopAdd> = emptyList()) {
    val isEmpty: Boolean get() = ticks.isEmpty() && adds.isEmpty()
}

/**
 * Dinners and the shopping list, kept on the phone: a shop often has no signal. Ticks and new
 * lines made there wait in kitchen-unsent.json until the server has them. Sending a new line
 * twice does no harm, as the server doesn't add what is on the list already.
 */
object Kitchen {
    private val _state = MutableStateFlow(KitchenState())
    val state: StateFlow<KitchenState> = _state
    private val _unsent = MutableStateFlow(KitchenUnsent())
    val unsent: StateFlow<KitchenUnsent> = _unsent
    private var file: File? = null
    private var unsentFile: File? = null
    private val sending = Mutex()

    fun init(context: Context) {
        val f = File(context.filesDir, "kitchen.json").also { file = it }
        val u = File(context.filesDir, "kitchen-unsent.json").also { unsentFile = it }
        _state.value = runCatching { json.decodeFromString(KitchenState.serializer(), f.readText()) }.getOrDefault(KitchenState())
        _unsent.value = runCatching { json.decodeFromString(KitchenUnsent.serializer(), u.readText()) }.getOrDefault(KitchenUnsent())
    }

    private fun save(s: KitchenState) {
        _state.value = s
        file?.let { runCatching { it.writeText(json.encodeToString(KitchenState.serializer(), s)) } }
    }

    private fun saveUnsent(u: KitchenUnsent) {
        _unsent.value = u
        unsentFile?.let { f -> runCatching { if (u.isEmpty) f.delete() else f.writeText(json.encodeToString(KitchenUnsent.serializer(), u)) } }
    }

    /** Take the server's answer, with the ticks it hasn't had yet on top. */
    @Synchronized
    fun set(fresh: KitchenState) {
        val old = _state.value
        // PantryNanny can't be reached just now: keep showing what it said last.
        val s = if (fresh.problem.isEmpty()) fresh else fresh.copy(meals = old.meals, items = old.items)
        val ticks = _unsent.value.ticks
        save(s.copy(items = s.items.map { i -> ticks[i.id]?.let { i.copy(checked = it) } ?: i }))
    }

    /** Tick a line, or untick it. Shown at once and sent with [flush]. */
    @Synchronized
    fun tick(id: String, on: Boolean) {
        saveUnsent(_unsent.value.copy(ticks = _unsent.value.ticks + (id to on)))
        save(_state.value.copy(items = _state.value.items.map { if (it.id == id) it.copy(checked = on) else it }))
    }

    /** Put lines on the list. They wait with the ticks until they are sent with [flush]. */
    @Synchronized
    fun add(items: List<ShopLine>, source: String = "") = saveUnsent(_unsent.value.copy(adds = _unsent.value.adds + ShopAdd(items, source)))

    /** The server has this tick, unless it was changed again in the meantime. */
    @Synchronized
    private fun sent(id: String, on: Boolean) {
        if (_unsent.value.ticks[id] == on) saveUnsent(_unsent.value.copy(ticks = _unsent.value.ticks - id))
    }

    @Synchronized
    private fun sent(add: ShopAdd) = saveUnsent(_unsent.value.copy(adds = _unsent.value.adds - add))

    /** Send what waits. Returns an error message, or null. */
    suspend fun flush(api: Api): String? = sending.withLock { sendAll(api) }

    private suspend fun sendAll(api: Api): String? {
        for ((id, on) in _unsent.value.ticks) send({ api.tickShopItem(id, on) }) { sent(id, on) }?.let { return it }
        for (add in _unsent.value.adds) send({ api.addShopItems(add) }) { sent(add) }?.let { return it }
        return null
    }

    private suspend fun send(call: suspend () -> KitchenState, done: () -> Unit): String? = try {
        val fresh = call()
        done()
        set(fresh)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: ServerException) {
        // It's gone from the list, or PantryNanny was disconnected: sending it again won't help.
        if (e.code in listOf(400, 404, 409, 422)) { done(); null } else e.message
    } catch (e: Exception) {
        e.message ?: tr("Couldn't reach the server")
    }

    /** Send what waits, then fetch everything. Returns an error message, or null. */
    suspend fun sync(api: Api): String? = change(api) { api.kitchen() }

    /** Make a change on the server; every answer brings everything back. One at a time, after what waits. */
    suspend fun change(api: Api, call: suspend () -> KitchenState): String? = sending.withLock {
        sendAll(api) ?: try {
            set(call())
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: tr("Couldn't reach the server")
        }
    }

    /** On logout: the next person may have another kitchen. */
    @Synchronized
    fun clear() {
        saveUnsent(KitchenUnsent())
        _state.value = KitchenState()
        file?.delete()
    }
}
