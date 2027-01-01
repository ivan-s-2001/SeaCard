package ru.merrcurys.seacard.domain.loyalty.api

import ru.merrcurys.seacard.domain.loyalty.LoyaltyAdapter

/** Direct native OTP is enabled only with a provider-approved contract and client. */
interface NativeAuthGateway {
    suspend fun requestCode(phone:String):CodeReply
    suspend fun verifyCode(challenge:String,code:String):AuthReply
}
sealed interface CodeReply{
    class Sent(val challenge:String,val lifetimeSeconds:Int,val resendSeconds:Int):CodeReply{
        override fun toString()="Sent([redacted])"
    }
    data class Failure(val message:AuthError):CodeReply
}
sealed interface AuthReply{
    class Connected(val adapter:LoyaltyAdapter):AuthReply
    data class Failure(val message:AuthError):AuthReply
}
enum class AuthError{ INVALID_PHONE,INVALID_CODE,EXPIRED,NETWORK,RATE_LIMITED,NOT_CONFIGURED }
class OtpChallenge private constructor(
    private val id:String,val maskedPhone:String,val expiresAtMillis:Long,val resendAtMillis:Long
){
    fun available(now:Long)=now<expiresAtMillis
    suspend fun submit(gateway:NativeAuthGateway,code:String,now:Long):AuthReply {
        if(!available(now))return AuthReply.Failure(AuthError.EXPIRED)
        if(!Regex("[0-9]{4,8}").matches(code))return AuthReply.Failure(AuthError.INVALID_CODE)
        return gateway.verifyCode(id,code)
    }
    override fun toString()="OtpChallenge([redacted])"
    companion object{
        fun from(reply:CodeReply.Sent,phone:String,now:Long):OtpChallenge?{
            if(reply.challenge.isBlank()||reply.challenge.length>4096||reply.lifetimeSeconds !in 1..900||reply.resendSeconds !in 0..900)return null
            return OtpChallenge(reply.challenge,"+7 ••• ••• "+phone.takeLast(4),now+reply.lifetimeSeconds*1000L,now+reply.resendSeconds*1000L)
        }
    }
}
object NativePhoneAuth {
    fun normalize(input:String):String? {
        if(input.any{!it.isDigit()&&it !in "+ -()"})return null
        val digits=input.filter(Char::isDigit)
        if(digits.any{it !in '0'..'9'})return null
        val national=when{
            digits.length==10->digits
            digits.length==11&&digits[0] in "78"->digits.drop(1)
            else->return null
        }
        return "+7"+national
    }
    suspend fun begin(gateway:NativeAuthGateway?,input:String,now:Long):Pair<OtpChallenge?,AuthError?>{
        if(gateway==null)return null to AuthError.NOT_CONFIGURED
        val phone=normalize(input)?:return null to AuthError.INVALID_PHONE
        return when(val reply=gateway.requestCode(phone)){
            is CodeReply.Sent->OtpChallenge.from(reply,phone,now)?.let{it to null}?: (null to AuthError.NETWORK)
            is CodeReply.Failure->null to reply.message
        }
    }
}
