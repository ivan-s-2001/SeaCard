package ru.merrcurys.seacard.features.quick
import android.content.Context
import androidx.core.content.edit
import ru.merrcurys.seacard.domain.entity.Card

object QuickFavorites {
    const val MAX_SLOTS = 4
    private const val PREFS = "quick_favorites"
    private const val IDS = "ids"
    fun parse(value: String?): List<Long> = value.orEmpty().split(',')
        .mapNotNull { it.toLongOrNull()?.takeIf { id -> id > 0 } }.distinct().take(MAX_SLOTS)
    fun next(ids: List<Long>, id: Long): List<Long> = if (id in ids) ids.filterNot { it == id }
        else (listOf(id) + ids).distinct().take(MAX_SLOTS)
    fun ids(context: Context): List<Long> =
        parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(IDS, null))
    fun toggle(context: Context, id: Long): Boolean {
        require(id > 0)
        val changed = next(ids(context), id)
        save(context, changed)
        return id in changed
    }

    private fun save(context: Context, ids: List<Long>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(IDS, ids.joinToString(",")) }
        QuickWidgetProvider.refresh(context)
    }

    /** Called with an actual unfiltered Room emission, never the initial empty UI value. */
    fun retainExisting(context: Context, cards: List<Card>) {
        val current = ids(context)
        val valid = current.filter { id -> cards.any { it.id == id } }
        if (valid != current) save(context, valid)
    }

    fun observe(context: Context, onChange: (List<Long>) -> Unit): () -> Unit {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == IDS || key == null) onChange(ids(context))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onChange(ids(context))
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun ordered(cards: List<Card>, ids: List<Long>): List<Card> {
        val byId = cards.associateBy { it.id }; return ids.mapNotNull(byId::get)
    }
}
