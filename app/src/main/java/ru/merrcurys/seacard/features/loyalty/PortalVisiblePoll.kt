package ru.merrcurys.seacard.features.loyalty

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** A bounded wait for the real, rendered field. No additional HTTP calls.
 * A responsive page without a visible QR is NOT a transport timeout. */
internal suspend fun <T> awaitPortalVisible(
    timeoutMillis:Long,
    pollMillis:Long=400L,
    read:suspend ()->PortalRead<T>
):PortalRead<T> {
    val deadline=SystemClock.elapsedRealtime()+timeoutMillis
    var last:PortalRead<T> = PortalRead.Missing(PortalReadFailure.NOT_VISIBLE)
    var responsive=false
    while(SystemClock.elapsedRealtime()<deadline){
        val remaining=(deadline-SystemClock.elapsedRealtime()).coerceAtLeast(1L)
        val next=withTimeoutOrNull(remaining){read()}?:break
        when(next){
            is PortalRead.Observed<*>->return next
            is PortalRead.Missing->when(next.reason){
                PortalReadFailure.NOT_VISIBLE->responsive=true
                PortalReadFailure.TIMEOUT->Unit
                else->return next
            }
        }
        last=next
        val wait=(deadline-SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        if(wait>0)delay(minOf(pollMillis,wait))
    }
    return if(responsive)PortalRead.Missing(PortalReadFailure.NOT_VISIBLE)
    else if(last is PortalRead.Missing)PortalRead.Missing(PortalReadFailure.TIMEOUT) else last
}
