package ru.merrcurys.seacard.domain.loyalty.api
internal fun syntheticGrant(vararg operations:ApiOperation):ApprovedApiGrant =
    ApprovedApiGrant.ofVerifiedContracts(ru.merrcurys.seacard.domain.loyalty.LoyaltyProvider.MAGNIT,operations.map{it.copy(evidence=ApiEvidence.VERIFIED_RESPONSE_CONTRACT)})
