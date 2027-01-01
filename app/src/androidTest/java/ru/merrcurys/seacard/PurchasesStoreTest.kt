package ru.merrcurys.seacard

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.features.purchases.*

@RunWith(AndroidJUnit4::class)
class PurchasesStoreTest {
    @Test fun exactIdentityImportAndReopen(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val fiscal=FiscalReceipt.parse("t=20270101T1234&s=42.50&fn=1111222233334444&i=87&fp=13131313&n=1")!!
        try{
            ReceiptStore(context).use{db->
                db.delete(fiscal.key)
                check(db.insert(fiscal,"Магазин"))
                check(!db.insert(fiscal,"Дубль"))
                val details=DetailedReceipt(fiscal.copy(time=fiscal.time.plusSeconds(12)),"Другое имя",listOf(ReceiptLine("Хлеб","1",4250)))
                check(db.importDetailed(listOf(details))==1)
                check(db.importDetailed(listOf(details.copy(fiscal=fiscal.copy(kopecks=4000))))==0)
            }
            ReceiptStore(context).use{db->
                val saved=db.all().single{it.fiscal.key==fiscal.key}
                check(saved.shop=="Магазин" && saved.fiscal.kopecks==4250L && saved.lines.single().name=="Хлеб")
            }
        }finally{ReceiptStore(context).use{it.delete(fiscal.key)}}
    }
}
