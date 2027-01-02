package ru.merrcurys.seacard.features.purchases

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDateTime

class ReceiptStore(context:Context):SQLiteOpenHelper(context.applicationContext,"purchases.db",null,1){
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE receipts (id TEXT PRIMARY KEY, fn TEXT NOT NULL, fd TEXT NOT NULL, fp TEXT NOT NULL, time TEXT NOT NULL, amount INTEGER NOT NULL, operation INTEGER NOT NULL, shop TEXT NOT NULL, lines TEXT NOT NULL DEFAULT '[]')")
        db.execSQL("CREATE INDEX receipts_time ON receipts(time DESC)")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int)=Unit
    fun all():List<SavedReceipt> = readableDatabase.query("receipts",arrayOf("fn","fd","fp","time","amount","operation","shop","lines"),null,null,null,null,"time DESC").use { c->
        buildList { while(c.moveToNext()) add(SavedReceipt(FiscalReceipt(c.getString(0),c.getString(1),c.getString(2),LocalDateTime.parse(c.getString(3)),c.getLong(4),c.getInt(5)),c.getString(6),runCatching{ReceiptImport.decodeLines(org.json.JSONArray(c.getString(7)))}.getOrDefault(emptyList()))) }
    }
    fun insert(receipt:FiscalReceipt,shop:String):Boolean {
        val values=ContentValues().apply{put("id",receipt.key);put("fn",receipt.fn);put("fd",receipt.fd);put("fp",receipt.fp);put("time",receipt.time.toString());put("amount",receipt.kopecks);put("operation",receipt.operation);put("shop",shop.trim().take(100))}
        return writableDatabase.insertWithOnConflict("receipts",null,values,SQLiteDatabase.CONFLICT_IGNORE)!=-1L
    }
    fun importDetailed(receipts:List<DetailedReceipt>):Int{
        val db=writableDatabase;var added=0
        db.beginTransaction()
        try{
            for(r in receipts){
                val existing=db.query("receipts",arrayOf("time","amount","operation","shop"),"id = ?",arrayOf(r.fiscal.key),null,null,null).use{c->
                    if(c.moveToFirst()) arrayOf(c.getString(0),c.getLong(1).toString(),c.getInt(2).toString(),c.getString(3)) else null
                }
                if(existing!=null){
                    if(existing[0]!=r.fiscal.time.toString()&&LocalDateTime.parse(existing[0]).withSecond(0).withNano(0)!=r.fiscal.time.withSecond(0).withNano(0))continue
                    if(existing[1]!=r.fiscal.kopecks.toString()||existing[2]!=r.fiscal.operation.toString())continue
                }else if(!insert(r.fiscal,r.shop))continue
                val values=ContentValues().apply{put("lines",ReceiptImport.encodeLines(r.lines));if(existing?.get(3).isNullOrBlank())put("shop",r.shop)}
                added+=db.update("receipts",values,"id = ?",arrayOf(r.fiscal.key))
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        return added
    }
    /** Restore missing receipts atomically; an existing receipt and its edits always win. */
    fun restoreMissing(rows:List<SavedReceipt>):Int{
        val db=writableDatabase;var added=0
        db.beginTransaction()
        try {
            for(r in rows)if(insert(r.fiscal,r.shop)){
                if(r.lines.isNotEmpty()){
                    val v=ContentValues().apply{put("lines",ReceiptImport.encodeLines(r.lines))}
                    db.update("receipts",v,"id = ?",arrayOf(r.fiscal.key))
                }
                added++
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        return added
    }
    fun delete(key:String) { writableDatabase.delete("receipts","id = ?",arrayOf(key)) }
}
