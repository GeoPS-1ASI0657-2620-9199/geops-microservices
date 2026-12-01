package com.geopslabs.geops.catalog.application.services;

import com.geopslabs.geops.catalog.application.usecases.GetOfferAvailabilityUseCase;
import com.geopslabs.geops.catalog.application.usecases.GetOfferDetailUseCase;
import com.geopslabs.geops.catalog.application.usecases.OfferAvailability;
import com.geopslabs.geops.catalog.application.usecases.OfferDetail;
import com.geopslabs.geops.catalog.application.usecases.RecordOfferInteractionsUseCase;
import com.geopslabs.geops.catalog.domain.models.Campaign;
import com.geopslabs.geops.catalog.domain.models.MerchantStanding;
import com.geopslabs.geops.catalog.domain.models.Offer;
import com.geopslabs.geops.catalog.domain.models.OfferSource;
import com.geopslabs.geops.catalog.domain.models.OfferStatus;
import com.geopslabs.geops.catalog.domain.models.exceptions.OfferNotFoundException;
import com.geopslabs.geops.catalog.domain.models.queries.GetOfferByIdQuery;
import com.geopslabs.geops.catalog.domain.models.queries.GetOfferDetailQuery;
import com.geopslabs.geops.catalog.domain.ports.CampaignRepositoryPort;
import com.geopslabs.geops.catalog.domain.ports.MerchantStandingRepositoryPort;
import com.geopslabs.geops.catalog.domain.ports.OfferRepositoryPort;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

public class OfferQueryService implements GetOfferDetailUseCase, GetOfferAvailabilityUseCase {
    public static final ZoneId OFFER_ZONE = ZoneId.of("America/Lima");

    private final OfferRepositoryPort offerRepository;
    private final CampaignRepositoryPort campaignRepository;
    private final MerchantStandingRepositoryPort merchantStandingRepository;
    private final Clock clock;
    private final RecordOfferInteractionsUseCase interactions;

    public OfferQueryService(OfferRepositoryPort offerRepository, CampaignRepositoryPort campaignRepository,
                             MerchantStandingRepositoryPort merchantStandingRepository, Clock clock) {
        this(offerRepository, campaignRepository, merchantStandingRepository, clock,
                RecordOfferInteractionsUseCase.NONE);
    }

    /**
     * Opening the public detail of an offer of a campaign counts as one click of that campaign (US11), only when the
     * request says so: other screens read the same detail and must not inflate the clicks.
     */
    public OfferQueryService(OfferRepositoryPort offerRepository, CampaignRepositoryPort campaignRepository,
                             MerchantStandingRepositoryPort merchantStandingRepository, Clock clock,
                             RecordOfferInteractionsUseCase interactions) {
        this.offerRepository = offerRepository;
        this.campaignRepository = campaignRepository;
        this.merchantStandingRepository = merchantStandingRepository;
        this.clock = clock;
        this.interactions = interactions;
    }

    @Override
    public OfferDetail getDetail(GetOfferDetailQuery query) {
        var offer = findOffer(query.offerId());
        if (offer.getStatus() == OfferStatus.REMOVED) {
            throw new OfferNotFoundException(offer.getId());
        }
        var today = today();
        var available = offer.isValidOn(today) && isInRunningCampaign(offer, today);
        if (offer.getSource() == OfferSource.PUBLIC_SOURCE) {
            return new OfferDetail(offer, offer.getSourceName(), false, available);
        }
        if (query.countsAsClick()) {
            interactions.recordClick(offer.getId());
        }
        var standing = merchantStandingRepository.findByBusinessId(offer.getBusinessId());
        return new OfferDetail(offer, standing.map(MerchantStanding::getBusinessName).orElse(null),
                standing.map(MerchantStanding::hasVerifiedSeal).orElse(false), available);
    }

    @Override
    public OfferAvailability getAvailability(GetOfferByIdQuery query) {
        var offer = findOffer(query.offerId());
        var today = today();
        return new OfferAvailability(offer.getId(), offer.getBusinessId(), offer.getTitle(), offer.getValidTo(),
                offer.isReservableOn(today) && isInRunningCampaign(offer, today));
    }

    private boolean isInRunningCampaign(Offer offer, LocalDate today) {
        if (offer.getCampaignId() == null) {
            return true;
        }
        return campaignRepository.findById(offer.getCampaignId()).map(campaign -> campaign.isRunningOn(today))
                .orElse(false);
    }

    private Offer findOffer(Long offerId) {
        return offerRepository.findById(offerId).orElseThrow(() -> new OfferNotFoundException(offerId));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(OFFER_ZONE));
    }
}
