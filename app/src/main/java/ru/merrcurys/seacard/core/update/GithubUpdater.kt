package ru.merrcurys.seacard.core.update

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import android.widget.Toast
import ru.merrcurys.seacard.BuildConfig

internal class GithubUpdater(private val activity:ComponentActivity) {
    private var running=false
    private val prefs=activity.getSharedPreferences("github_updates",0)
    fun check(manual:Boolean=false){
        if(activity.packageName!=GithubRelease.PACKAGE||BuildConfig.DEBUG||running)return
        if(!manual&&System.currentTimeMillis()-prefs.getLong("checked",0)<86_400_000)return
        running=true
        activity.lifecycleScope.launch {
            val release=runCatching{withContext(Dispatchers.IO){
                val current=activity.packageManager.getPackageInfo(activity.packageName,0).longVersionCode
                val json=readBytes(GithubRelease.INDEX,32_768).toString(Charsets.UTF_8)
                GithubRelease.read(json,current,Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
            }}
            running=false
            if(release.isFailure){if(manual)toast("Не удалось проверить обновления");return@launch}
            // Don't prompt repeatedly on every launch.
            prefs.edit().putLong("checked",System.currentTimeMillis()).apply()
            val next=release.getOrNull()
            if(next==null){if(manual)toast("Установлена последняя версия");return@launch}
            if(activity.isFinishing||activity.isDestroyed)return@launch
            AlertDialog.Builder(activity).setTitle("Карман ${next.versionName}")
                .setMessage("Доступно обновление из GitHub (${next.bytes/1_000_000} МБ). Карты и покупки останутся на телефоне.")
                .setNegativeButton("Позже",null).setPositiveButton("Скачать и установить"){_,_->download(next)}.show()
        }
    }
    private fun download(release:GithubRelease){
        if(running)return
        if(!activity.packageManager.canRequestPackageInstalls()){
            AlertDialog.Builder(activity).setTitle("Разрешение Android")
                .setMessage("Разрешите установку обновлений для Кармана, затем снова выберите «Обновления».")
                .setNeutralButton("Отмена",null).setPositiveButton("Открыть настройки"){_,_->activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${activity.packageName}")))}.show();return
        }
        running=true;toast("Скачиваем обновление…")
        activity.lifecycleScope.launch {
            val result=runCatching{withContext(Dispatchers.IO){
                val folder=File(activity.cacheDir,"updates").apply{mkdirs()};val part=File(folder,"Karman-partial.apk");val apk=File(folder,"Karman.apk")
                try{
                    val digest=MessageDigest.getInstance("SHA-256");var bytes=0L
                    connection(release.url).useConnection{c->c.inputStream.use{input->part.outputStream().use{out->val b=ByteArray(32768);while(true){val n=input.read(b);if(n<0)break;bytes+=n;require(bytes<=release.bytes);digest.update(b,0,n);out.write(b,0,n)}}}}
                    require(bytes==release.bytes&&hex(digest.digest())==release.sha256)
                    @Suppress("DEPRECATION") val downloaded=activity.packageManager.getPackageArchiveInfo(part.absolutePath,PackageManager.GET_SIGNING_CERTIFICATES)?:error("APK")
                    @Suppress("DEPRECATION") val installed=activity.packageManager.getPackageInfo(activity.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
                    require(downloaded.packageName==activity.packageName&&downloaded.longVersionCode==release.versionCode&&downloaded.longVersionCode>installed.longVersionCode)
                    fun certs(info:android.content.pm.PackageInfo)=info.signingInfo?.apkContentsSigners?.map{hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()))}?.toSet().orEmpty()
                    val fingerprints=certs(installed);require(fingerprints.size==1&&fingerprints==certs(downloaded))
                    if(apk.exists())apk.delete();check(part.renameTo(apk));apk
                }catch(e:Exception){part.delete();throw e}
            }}
            running=false
            if(result.isSuccess&& !activity.isFinishing){val f=result.getOrThrow();val uri=FileProvider.getUriForFile(activity,"${activity.packageName}.fileprovider",f);runCatching{activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}.onFailure{toast("Не удалось открыть установщик")}}
            else toast("Обновление не прошло проверку или не скачалось")
        }
    }
    private fun toast(text:String)=Toast.makeText(activity,text,Toast.LENGTH_LONG).show()
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun connection(url:String):HttpURLConnection {
        var uri=URI(url)
        repeat(5){
            require(GithubRelease.allows(uri)); val c=uri.toURL().openConnection() as HttpURLConnection
            c.instanceFollowRedirects=false;c.connectTimeout=10_000;c.readTimeout=20_000
            val status=c.responseCode
            if(status in 300..399){val next=c.getHeaderField("Location");c.disconnect();uri=uri.resolve(next?:error("redirect"))}
            else if(status==200)return c else {c.disconnect();error("HTTP $status")}
        };error("redirect limit")
    }
    private inline fun <T> HttpURLConnection.useConnection(block:(HttpURLConnection)->T):T=try{block(this)}finally{disconnect()}
    private fun readBytes(url:String,limit:Int):ByteArray=connection(url).useConnection{c->c.inputStream.use{input->val out=java.io.ByteArrayOutputStream(); val b=ByteArray(4096);while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=limit);out.write(b,0,n)};out.toByteArray()}}
}
