package ru.merrcurys.seacard.core.update

import org.json.JSONObject
import java.net.URI

/** Only the canonical release manifest and exact package/ABI are accepted. */
internal data class GithubRelease(val versionCode:Long,val versionName:String,val tag:String,val sha256:String,val bytes:Long,val url:String) {
    companion object {
        const val PACKAGE="ru.ivansmirnov.karman"
        const val BASE="https://github.com/ivan-s-2001/SeaCard/releases/download/"
        const val INDEX="https://github.com/ivan-s-2001/SeaCard/releases/latest/download/Karman-update.json"
        fun read(json:String,installed:Long,abi:String):GithubRelease? {
            require(json.length<32_768)
            val o=JSONObject(json);require(o.getString("packageName")==PACKAGE)
            val tag=o.getString("tag");require(tag.matches(Regex("v[0-9]+\\.[0-9]+\\.[0-9]+")))
            val version=o.getString("versionName");require(tag=="v$version")
            val code=o.getLong("versionCode");if(code<=installed)return null
            val file=if(abi=="arm64-v8a")"Karman-arm64.apk" else "Karman-universal.apk"
            val asset=o.getJSONObject("assets").getJSONObject(file)
            val hash=asset.getString("sha256");val bytes=asset.getLong("bytes")
            require(hash.matches(Regex("[0-9a-f]{64}"))&&bytes in 1..100_000_000)
            return GithubRelease(code,version,tag,hash,bytes,BASE+tag+"/"+file)
        }
        fun allows(url:URI):Boolean {
            val host=url.host?.lowercase()?:return false
            return url.scheme=="https"&&url.userInfo==null&&(url.port==-1||url.port==443)&&(host=="github.com"||host.endsWith(".githubusercontent.com"))
        }
    }
}
