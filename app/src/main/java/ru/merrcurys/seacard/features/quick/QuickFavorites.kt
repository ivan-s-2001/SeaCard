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
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(IDS, changed.joinToString(",")) }
        QuickWidgetProvider.refresh(context)
        return id in changed
    }
    fun restoreMissing(context:Context,fromBackup:List<Long>) {
        val merged=(ids(context)+fromBackup).filter{it>0}.distinct().take(MAX_SLOTS)
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit{putString(IDS,merged.joinToString(","))}
        QuickWidgetProvider.refresh(context)
    }
    fun ordered(cards: List<Card>, ids: List<Long>): List<Card> {
        val byId = cards.associateBy { it.id }; return ids.mapNotNull(byId::get)
    }
}
