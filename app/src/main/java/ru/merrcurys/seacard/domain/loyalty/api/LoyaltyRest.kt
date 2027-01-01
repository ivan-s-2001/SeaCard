package ru.merrcurys.seacard.domain.loyalty.api

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.domain.loyalty.LoyaltyProvider

enum class HttpVerb { GET, POST }
enum class ApiFailure { NOT_CONFIGURED, AUTH_REQUIRED, FORBIDDEN, RATE_LIMITED, REJECTED, NETWORK, INVALID_RESPONSE, CONSENT_REQUIRED }
enum class ApiEvidence { PUBLIC_CLIENT_ROUTE, VERIFIED_PUBLIC_REQUEST, VERIFIED_RESPONSE_CONTRACT }
data class ApiOperation(val name:String,val method:HttpVerb,val url:URI,val evidence:ApiEvidence) {
    override fun toString()="ApiOperation($name,$method,$evidence)"
}

/**
 * Explicit grant for an independently registered client and verified operation
 * contract. Public routes observed by REA or a bundle are evidence, not grants.
 * None is configured in the shipped app until a provider confirms such access.
 */
class ApprovedApiGrant private constructor(
    val provider:LoyaltyProvider?,
    private val permitted:Set<OperationKey>
) {
    private data class OperationKey(val name:String,val method:HttpVerb,val uri:URI)
    fun allows(operation:ApiOperation):Boolean=OperationKey(operation.name,operation.method,operation.url) in permitted
    fun isConfigured():Boolean=permitted.isNotEmpty()
    companion object{
        val NONE=ApprovedApiGrant(null,emptySet())
        /** An approved provider module must supply verified exact contracts, never inferred routes. */
        internal fun ofVerifiedContracts(provider:LoyaltyProvider,contracts:Collection<ApiOperation>):ApprovedApiGrant {
            require(contracts.isNotEmpty()&&contracts.all { it.evidence==ApiEvidence.VERIFIED_RESPONSE_CONTRACT &&
                it.url.scheme=="https"&&it.url.host!=null&&it.url.userInfo==null&&it.url.port in listOf(-1,443)&&it.url.fragment==null })
            return ApprovedApiGrant(provider,contracts.map{OperationKey(it.name,it.method,it.url)}.toSet())
        }
    }
}

sealed interface ApiResult {
    /** Raw payload stays in the adapter; default toString never exposes personal data. */
    class Success(val status:Int,val body:String):ApiResult {
        override fun toString()="Success(status=$status)"
    }
    data class Failure(val kind:ApiFailure,val status:Int?=null,val retryAfterSeconds:Long?=null):ApiResult
}
class AccessToken(val value:String){
    init { require(value.isNotBlank() && value.length<=16384 && value.none{it.isISOControl()}) }
    override fun toString()="AccessToken([redacted])"
}
interface AuthorizedTokenSource {
    /** Only tokens for this independently approved client, never copied browser sessions. */
    suspend fun current():AccessToken?
    suspend fun refresh():AccessToken?
}
class WireRequest(val operation:ApiOperation,val token:AccessToken,val body:String?) {
    override fun toString()="WireRequest(${operation.name},${operation.method})"
}
class WireResponse(val status:Int,val body:String,val contentType:String?,val retryAfter:String?=null) {
    override fun toString()="WireResponse(status=$status)"
}
fun interface WireTransport { suspend fun exchange(request:WireRequest):WireResponse }

/** Narrow transport: verified HTTPS endpoint, no redirects, no request/response logging. */
class HttpsWireTransport(private val allowedHosts:Set<String>,private val grant:ApprovedApiGrant):WireTransport {
    override suspend fun exchange(request:WireRequest):WireResponse=withContext(Dispatchers.IO){
        require(grant.allows(request.operation))
        val uri=request.operation.url
        require(uri.scheme=="https"&&uri.host in allowedHosts&&uri.userInfo==null&&(uri.port==-1||uri.port==443)&&uri.fragment==null)
        val c=uri.toURL().openConnection() as HttpsURLConnection
        try{
            c.instanceFollowRedirects=false;c.connectTimeout=8000;c.readTimeout=12000
            c.useCaches=false;c.requestMethod=request.operation.method.name
            c.setRequestProperty("Accept","application/json")
            c.setRequestProperty("Authorization","Bearer "+request.token.value)
            request.body?.let {
                val bytes=it.toByteArray(StandardCharsets.UTF_8);require(bytes.size<=64*1024)
                c.doOutput=true;c.setRequestProperty("Content-Type","application/json")
                c.setFixedLengthStreamingMode(bytes.size);c.outputStream.use{out->out.write(bytes)}
            }
            val status=c.responseCode
            // Do not retain private error payloads or follow redirect responses.
            val result=if(status in 200..299) {
                val out=java.io.ByteArrayOutputStream()
                c.inputStream.use{input->
                    val buf=ByteArray(8192)
                    while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=2*1024*1024);out.write(buf,0,n)}
                }
                out.toString(StandardCharsets.UTF_8.name())
            } else ""
            WireResponse(status,result,c.contentType,c.getHeaderField("Retry-After"))
        }finally{c.disconnect()}
    }
}

/** One-time grant for the exact verified operation and payload, created by a native confirm action. */
class MutationConsent private constructor(private val operation:String,private val hash:String) {
    private var used=false
    @Synchronized fun consume(op:ApiOperation,body:String):Boolean {
        if(used||operation!=key(op)||hash!=digest(body))return false
        used=true;return true
    }
    companion object{
        fun fromExplicitConfirmation(op:ApiOperation,body:String)=MutationConsent(key(op),digest(body))
        private fun key(op:ApiOperation)=op.method.name+" "+op.name+" "+op.url.toString()
        private fun digest(body:String)=MessageDigest.getInstance("SHA-256").digest(body.toByteArray(StandardCharsets.UTF_8)).joinToString(""){"%02x".format(it)}
    }
}

class LoyaltyRestEngine(private val source:AuthorizedTokenSource,private val grant:ApprovedApiGrant=ApprovedApiGrant.NONE,private val wire:WireTransport) {
    suspend fun execute(operation:ApiOperation,body:String?=null,consent:MutationConsent?=null):ApiResult {
        // Refuse BEFORE token lookup or wire. A public client route alone never grants access.
        if(!grant.allows(operation))return ApiResult.Failure(ApiFailure.NOT_CONFIGURED)
        // GET must not carry a body. POST further requires a verified schema and exact consent.
        if(operation.method==HttpVerb.GET&&body!=null)return ApiResult.Failure(ApiFailure.REJECTED)
        if(operation.method==HttpVerb.POST) {
            if(operation.evidence==ApiEvidence.PUBLIC_CLIENT_ROUTE)return ApiResult.Failure(ApiFailure.NOT_CONFIGURED)
            if(body==null||body.length>65536)return ApiResult.Failure(ApiFailure.REJECTED)
            if(consent==null||!consent.consume(operation,body))return ApiResult.Failure(ApiFailure.CONSENT_REQUIRED)
        }
        val token=try{source.current()}catch(c:kotlinx.coroutines.CancellationException){throw c}catch(_:Exception){return ApiResult.Failure(ApiFailure.NETWORK)}
            ?:return ApiResult.Failure(ApiFailure.AUTH_REQUIRED)
        val first=send(operation,body,token)
        // No automatic replays of POST, no retries on forbidden or rate limit.
        if(first is ApiResult.Failure&&first.kind==ApiFailure.AUTH_REQUIRED&&operation.method==HttpVerb.GET){
            val replacement=try{source.refresh()}catch(c:kotlinx.coroutines.CancellationException){throw c}catch(_:Exception){return ApiResult.Failure(ApiFailure.NETWORK)}
                ?:return first
            return send(operation,null,replacement)
        }
        return first
    }
    private suspend fun send(op:ApiOperation,body:String?,token:AccessToken):ApiResult=try{
        val value=wire.exchange(WireRequest(op,token,body))
        when(value.status){
            401->ApiResult.Failure(ApiFailure.AUTH_REQUIRED,401)
            403->ApiResult.Failure(ApiFailure.FORBIDDEN,403)
            429->ApiResult.Failure(ApiFailure.RATE_LIMITED,429,value.retryAfter?.trim()?.toLongOrNull()?.takeIf{it>=0}?.coerceAtMost(86_400L))
            in 200..299->{
                val media=value.contentType?.substringBefore(';')?.trim()?.lowercase(java.util.Locale.ROOT)
                when{
                    value.status==204&&op.method==HttpVerb.POST->ApiResult.Success(value.status,"")
                    value.status==204||media!="application/json"||value.body.isBlank()->ApiResult.Failure(ApiFailure.INVALID_RESPONSE,value.status)
                    else->ApiResult.Success(value.status,value.body)
                }
            }
            else->ApiResult.Failure(ApiFailure.REJECTED,value.status)
        }
    }catch(c:kotlinx.coroutines.CancellationException){throw c}
    catch(_:IllegalArgumentException){ApiResult.Failure(ApiFailure.INVALID_RESPONSE)}
    catch(_:Exception){ApiResult.Failure(ApiFailure.NETWORK)}
}

/**
 * Magnit first-party client route evidence: public Ccj7Mhkw.js (2026-12-24 release).
 * URLs are not a grant. Response and POST bodies stay unverified without a registered
 * client and approved scopes. No TOTP seed endpoints, payments or card mutations.
 */
object MagnitApi {
    const val origin="https://my.magnit.ru"
    private const val gateway="$origin/webgate"
    private fun get(name:String,path:String)=ApiOperation(name,HttpVerb.GET,URI(gateway+path),ApiEvidence.PUBLIC_CLIENT_ROUTE)
    private fun post(name:String,path:String)=ApiOperation(name,HttpVerb.POST,URI(gateway+path),ApiEvidence.PUBLIC_CLIENT_ROUTE)
    val balance=get("balance","/v3/user/balance")
    val benefits=get("benefits","/v2/user/benefits")
    val cards=get("cards","/v2/user/cards")
    // Server-issued one-time value (not a local secret or seed); only CARD grant may use it.
    val checkout=get("checkout","/v1/user/totp")
    val categories=get("categories","/v2/favorite-categories")
    val transactions=get("transactions","/v5/user/transactions")
    fun transactionsPage(page:Int,deviceDate:String):ApiOperation {
        require(page in 1..1000)
        java.time.OffsetDateTime.parse(deviceDate)
        val encoded=URLEncoder.encode(deviceDate,StandardCharsets.UTF_8.name())
        return transactions.copy(url=URI(transactions.url.toString()+"?page="+page+"&deviceDate="+encoded))
    }
    val coupons=get("coupons","/v3/user/coupons/list")
    val couponCategories=get("couponCategories","/v2/coupons/categories")
    val offers=get("offers","/promoter-v2/v1/offers")
    val chooseCategories=post("chooseCategories","/v2/fc-opt-in").copy(evidence=ApiEvidence.VERIFIED_PUBLIC_REQUEST)
    val favoriteCoupon=post("favoriteCoupon","/v2/user/coupons/favorite").copy(evidence=ApiEvidence.VERIFIED_PUBLIC_REQUEST)
    val redeemCoupon=post("redeemCoupon","/v3/user/coupons")
    val optInOffer=post("optInOffer","/v3/offers/opt-in")
    fun offer(id:String)=get("offer","/promoter-v2/v1/offers/"+idSegment(id))
    fun activateOffer(id:String)=post("activateOffer","/promoter-v2/v1/offers/"+idSegment(id)+"/activate")
    private fun idSegment(id:String):String {
        require(Regex("[A-Za-z0-9_-]{1,128}").matches(id))
        return URLEncoder.encode(id,StandardCharsets.UTF_8.name())
    }
    fun transport(grant:ApprovedApiGrant)=HttpsWireTransport(setOf("my.magnit.ru"),grant)
}
