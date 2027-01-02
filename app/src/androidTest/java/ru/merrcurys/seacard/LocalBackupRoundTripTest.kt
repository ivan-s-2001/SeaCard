package ru.merrcurys.seacard

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ru.merrcurys.seacard.core.backup.BackupManager
import ru.merrcurys.seacard.core.db.CardEntity
import ru.merrcurys.seacard.core.db.DatabaseProvider
import ru.merrcurys.seacard.features.purchases.FiscalReceipt
import ru.merrcurys.seacard.features.purchases.ReceiptStore
import ru.merrcurys.seacard.features.quick.QuickFavorites
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalBackupRoundTripTest {
    @Test fun savedCardFavoriteAndRefundSurviveLocalBackup()=runBlocking(Dispatchers.IO){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val dao=DatabaseProvider.get(context).cardDao()
        val name="Тест резервной копии "+System.nanoTime()
        val key=FiscalReceipt("9876543210123456","86753","34567",LocalDateTime.of(2027,1,2,12,30),5500,2)
        val prefs=context.getSharedPreferences("quick_favorites",android.content.Context.MODE_PRIVATE)
        val old=prefs.getString("ids",null)
        val id=dao.insert(CardEntity(name=name,code="",type="none",addTime=System.currentTimeMillis(),usageCount=0,color=Color.RED,frontCoverPath="cards/lenta.webp",backCoverPath=null,note=null))
        var restored:Long?=null
        try {
            prefs.edit().putString("ids",id.toString()).commit()
            ReceiptStore(context).use{check(it.insert(key,"Тестовый возврат"))}
            val card=checkNotNull(dao.getById(id))
            val output=ByteArrayOutputStream()
            BackupManager.exportToZip(context,listOf(card),emptyList(),emptyList(),output)
            dao.deleteById(id);prefs.edit().remove("ids").commit()
            ReceiptStore(context).use{it.delete(key.key)}
            val result=BackupManager.importFromZip(context,output.toByteArray().inputStream())
            check(result.first==1&&result.second.isEmpty())
            val found=checkNotNull(dao.getByNameCodeType(name,"","none"));restored=found.id
            check(found.frontCoverPath=="cards/lenta.webp")
            check(found.id in QuickFavorites.ids(context))
            ReceiptStore(context).use{check(it.all().any{r->r.fiscal==key&&r.shop=="Тестовый возврат"})}
            // Re-import must not duplicate either the card or receipt.
            val again=BackupManager.importFromZip(context,output.toByteArray().inputStream())
            check(again.first==0&&again.second.isEmpty())
            ReceiptStore(context).use{check(it.all().count{r->r.fiscal.key==key.key}==1)}
        }finally{
            dao.deleteById(id);restored?.let{dao.deleteById(it)}
            ReceiptStore(context).use{it.delete(key.key)}
            if(old==null)prefs.edit().remove("ids").commit() else prefs.edit().putString("ids",old).commit()
        }
    }
}
