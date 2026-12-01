package com.geopslabs.geops.reservation.domain.models.exceptions;

import com.geopslabs.geops.reservation.shared.domain.ConflictException;

/** A consumer redeems each offer once: a second reservation would let the same person use the promotion again. */
public class OfferAlreadyRedeemedException extends ConflictException {
    private static final String CODE = "OFFER_ALREADY_REDEEMED";
    private static final String MESSAGE = "Consumer %d already redeemed offer %d";

    public OfferAlreadyRedeemedException(Long consumerId, Long offerId) {
        super(CODE, MESSAGE.formatted(consumerId, offerId));
    }
}
