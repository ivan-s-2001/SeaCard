package ru.merrcurys.seacard.features.quick

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.R
import ru.merrcurys.seacard.core.db.DatabaseProvider
import ru.merrcurys.seacard.features.loyalty.OfficialLoyalty
import ru.merrcurys.seacard.features.loyalty.OfficialLoyaltyActivity
import ru.merrcurys.seacard.features.main.MainActivity

class QuickWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Render official entry points even if the device has no ordinary cards.
                val favorites = runCatching {
                    val wanted = QuickFavorites.ids(context)
                    val dao = DatabaseProvider.get(context).cardDao()
                    wanted.mapNotNull { dao.getById(it)?.toCard() }
                }.getOrDefault(emptyList())
                ids.forEach { widgetId ->
                    val views = RemoteViews(context.packageName, R.layout.widget_quick_cards)
                    fun bind(view: Int, label: String, description: String, intent: Intent, key: String) {
                        views.setTextViewText(view,label)
                        views.setContentDescription(view,description)
                        intent.data = Uri.parse("seacard-quick://widget/"+widgetId+"/"+key)
                        views.setOnClickPendingIntent(view, PendingIntent.getActivity(
                            context,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                    }
                    val x5 = Intent(context, OfficialLoyaltyActivity::class.java)
                        .putExtra(OfficialLoyaltyActivity.EXTRA_PROVIDER, OfficialLoyalty.X5.name)
                    val magnit = Intent(context, OfficialLoyaltyActivity::class.java)
                        .putExtra(OfficialLoyaltyActivity.EXTRA_PROVIDER, OfficialLoyalty.MAGNIT.name)
                    bind(R.id.quick_x5,"Пятёрочка","Открыть официальную карту X5",x5,"x5")
                    bind(R.id.quick_magnit,"Магнит","Открыть официальную карту Магнита",magnit,"magnit")
                    val slots = intArrayOf(R.id.quick_slot1,R.id.quick_slot2,R.id.quick_slot3,R.id.quick_slot4)
                    slots.forEachIndexed { index, view ->
                        val card = favorites.getOrNull(index)
                        if (card != null) bind(view,card.name,"Открыть карту "+card.name,QuickCardActivity.intent(context,card.id),"card-"+card.id)
                        else if(index==favorites.size) bind(view,"Добавить","Выбрать карту в кошельке",Intent(context, MainActivity::class.java),"empty-"+index)
                        views.setViewVisibility(view,if(card!=null||index==favorites.size)View.VISIBLE else View.GONE)
                    }
                    views.setViewVisibility(R.id.quick_row2,if(favorites.size>=2)View.VISIBLE else View.GONE)
                    manager.updateAppWidget(widgetId,views)
                }
            } finally { pending.finish() }
        }
    }
    companion object {
        fun refresh(context: Context) {
            val component=ComponentName(context,QuickWidgetProvider::class.java)
            val manager=AppWidgetManager.getInstance(context)
            val ids=manager.getAppWidgetIds(component)
            if(ids.isNotEmpty()) context.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .setComponent(component).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS,ids))
        }
        fun pin(context: Context): Boolean {
            val manager=AppWidgetManager.getInstance(context)
            return runCatching {
                manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(ComponentName(context,QuickWidgetProvider::class.java),null,null)
            }.getOrDefault(false)
        }
    }
}
