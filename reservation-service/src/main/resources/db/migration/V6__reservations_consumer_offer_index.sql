-- A consumer redeems each offer once: the reservation checks for a REDEEMED row of the same consumer and offer.
CREATE INDEX ix_reservations_consumer_offer ON reservations (consumer_id, offer_id);
