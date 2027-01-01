package ru.merrcurys.seacard.features.loyalty

import android.webkit.WebView
import ru.merrcurys.seacard.domain.loyalty.api.*

/** A route found in client code does not establish a grant to invoke it manually.
 * Visible official-page readers are the only shipped WebView integration.
 * The dormant raw transport is intentionally disabled, including for GET.
 */
internal class PortalReadTransport(@Suppress("UNUSED_PARAMETER") web:WebView):MagnitPortalReader {
    override suspend fun read(op:ApiOperation):ApiResult=ApiResult.Failure(ApiFailure.NOT_CONFIGURED)
}
