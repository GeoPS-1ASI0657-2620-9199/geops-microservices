package com.geopslabs.geops.reservation.domain.models.exceptions;

import com.geopslabs.geops.reservation.shared.domain.ConflictException;

/** A consumer who reported an offer cannot reserve it again: repeating reserve and report would drag down the business. */
public class OfferAlreadyReportedException extends ConflictException {
    private static final String CODE = "OFFER_ALREADY_REPORTED";
    private static final String MESSAGE = "Consumer %d already reported offer %d";

    public OfferAlreadyReportedException(Long consumerId, Long offerId) {
        super(CODE, MESSAGE.formatted(consumerId, offerId));
    }
}
