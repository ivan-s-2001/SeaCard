package ru.merrcurys.seacard.features.loyalty

import java.net.URI

/** WebView reports SSL errors for documents AND optional assets. Every failure must be cancelled.
 * Only a main-document failure should replace a successfully loaded page with an error screen. */
internal object PortalTlsPolicy {
    private data class Document(val host:String,val port:Int,val path:String)
    private fun document(url:String?):Document?=runCatching{
        val u=URI(url?:return null)
        if(u.scheme!="https"||u.host==null||u.userInfo!=null)return null
        Document(u.host.lowercase(),if(u.port==-1)443 else u.port,u.path.ifBlank{"/"})
    }.getOrNull()
    fun isMainDocument(failed:String?,vararg knownMainUrls:String?):Boolean{
        val target=document(failed)?:return false
        return knownMainUrls.filterNotNull().mapNotNull{document(it)}.any{it==target}
    }
    fun host(url:String?):String?=document(url)?.host
}
