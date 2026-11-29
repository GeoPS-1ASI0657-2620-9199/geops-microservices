package com.geopslabs.geops.reservation.domain.models.exceptions;

import com.geopslabs.geops.reservation.shared.domain.ConflictException;

/** The offer was withdrawn by moderation or its campaign is paused: its reservations can no longer be redeemed. */
public class OfferWithdrawnException extends ConflictException {
    private static final String CODE = "OFFER_WITHDRAWN";
    private static final String MESSAGE = "Offer %d was withdrawn or its campaign is paused";

    public OfferWithdrawnException(Long offerId) {
        super(CODE, MESSAGE.formatted(offerId));
    }
}
