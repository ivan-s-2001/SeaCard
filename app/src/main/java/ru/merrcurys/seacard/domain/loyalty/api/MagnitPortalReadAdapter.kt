package ru.merrcurys.seacard.domain.loyalty.api

import java.net.URI
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.merrcurys.seacard.domain.loyalty.*

/** A first-party site session may execute only these already observed read routes.
 * No token, secret, credential or mutable request is exposed to this adapter. */
object MagnitPortalReadPolicy {
    private val fixed=listOf(MagnitApi.balance,MagnitApi.cards,MagnitApi.checkout)
    fun pageAllowed(url:String?):Boolean {
        val u=runCatching{URI(url?:return false)}.getOrNull()?:return false
        return u.scheme=="https"&&u.host=="my.magnit.ru"&&u.userInfo==null&&u.port in listOf(-1,443)&&
            (u.path=="/"||u.path=="/qr"||u.path=="/today"||u.path=="/profile"||u.path.startsWith("/profile/"))
    }
    fun operationAllowed(op:ApiOperation):Boolean{
        if(op.method!=HttpVerb.GET||op.url.scheme!="https"||op.url.host!="my.magnit.ru"||
            op.url.userInfo!=null||op.url.port !in listOf(-1,443)||op.url.fragment!=null)return false
        return fixed.any{it.name==op.name&&it.url==op.url}
    }
}
fun interface MagnitPortalReader { suspend fun read(op:ApiOperation):ApiResult }

/** Read-only, user-invoked mirror of an authenticated official page. A failed
 * session check never creates a connected account. Only the server issues QR data.
 */
class MagnitPortalReadAdapter(
    private val reader:MagnitPortalReader,
    private val clock:()->Long=System::currentTimeMillis
):LoyaltyAdapter {
    override val provider=LoyaltyProvider.MAGNIT
    private val lock=Mutex()
    private var active=false
    private var cardAvailable=false
    private fun blocked(result:ApiResult):Boolean=result is ApiResult.Failure&&result.kind in
        setOf(ApiFailure.AUTH_REQUIRED,ApiFailure.FORBIDDEN,ApiFailure.RATE_LIMITED)
    private fun authState(result:ApiResult)=if(result is ApiResult.Failure&&result.kind==ApiFailure.AUTH_REQUIRED)LoyaltyConnection.SIGNED_OUT else LoyaltyConnection.UNAVAILABLE

    override suspend fun account():LoyaltyAccount=lock.withLock{
        active=false;cardAvailable=false
        val now=clock()
        val first=reader.read(MagnitApi.balance)
        val balance=(first as? ApiResult.Success)?.let{MagnitBalanceCodec.decode(it.body)}
            ?:return@withLock LoyaltyAccount(provider,authState(first))
        val capabilities=linkedSetOf(LoyaltyCapability.BALANCE)
        val cardsResponse=reader.read(MagnitApi.cards)
        if((cardsResponse as? ApiResult.Failure)?.kind==ApiFailure.AUTH_REQUIRED)
            return@withLock LoyaltyAccount(provider,LoyaltyConnection.SIGNED_OUT)
        val cards=(cardsResponse as? ApiResult.Success)?.let{MagnitCardListCodec.decode(it.body)}
        active=!blocked(cardsResponse)
        cardAvailable=active&&cards?.isNotEmpty()==true
        if(cardAvailable)capabilities+=LoyaltyCapability.CARD
        LoyaltyAccount(provider,LoyaltyConnection.CONNECTED,capabilities,MagnitBalanceCodec.label(balance),fetchedAtMillis=now)
    }

    override suspend fun checkoutCode():CheckoutCode?=lock.withLock{
        if(!active||!cardAvailable)return@withLock null
        val issued=clock()
        val result=reader.read(MagnitApi.checkout)
        if(blocked(result)){active=false;cardAvailable=false}
        (result as? ApiResult.Success)?.let{MagnitCheckoutCodec.decode(it.body,issued)}
    }
}
