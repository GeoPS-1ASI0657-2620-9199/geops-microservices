package com.geopslabs.geops.catalog.domain.models;

import com.geopslabs.geops.catalog.domain.models.exceptions.CampaignAlreadyEndedException;
import com.geopslabs.geops.catalog.domain.models.exceptions.CampaignEndedException;

import java.time.LocalDate;

public class Campaign {
    private final Long id;
    private final Long businessId;
    private final String name;
    private final String description;
    private final DateRange period;
    private final CampaignZone zone;
    private final CampaignStatus status;
    private final Money estimatedBudget;

    @SuppressWarnings("java:S107")
    public Campaign(Long id, Long businessId, String name, String description, DateRange period, CampaignZone zone,
                    CampaignStatus status, Money estimatedBudget) {
        this.id = id;
        this.businessId = businessId;
        this.name = name;
        this.description = description;
        this.period = period;
        this.zone = zone;
        this.status = status;
        this.estimatedBudget = estimatedBudget;
    }

    @SuppressWarnings("java:S107")
    public static Campaign publish(Long businessId, String name, String description, DateRange period,
                                   CampaignZone zone, Money estimatedBudget, LocalDate today) {
        if (period.hasEndedBefore(today)) {
            throw new CampaignAlreadyEndedException(period.end());
        }
        return new Campaign(null, businessId, name, description, period, zone, CampaignStatus.ACTIVE,
                estimatedBudget);
    }

    public Campaign pause(LocalDate today) {
        return changeTo(CampaignStatus.PAUSED, today);
    }

    public Campaign reactivate(LocalDate today) {
        return changeTo(CampaignStatus.ACTIVE, today);
    }

    public boolean isActive() {
        return status == CampaignStatus.ACTIVE;
    }

    /** A campaign shows and reserves its offers only while it is active and today is inside its period. */
    public boolean isRunningOn(LocalDate today) {
        return isActive() && period.contains(today);
    }

    public boolean isOfBusiness(Long candidateBusinessId) {
        return businessId.equals(candidateBusinessId);
    }

    public boolean covers(GeoPoint point) {
        return zone.covers(point);
    }

    private Campaign changeTo(CampaignStatus target, LocalDate today) {
        if (status == CampaignStatus.FINISHED || period.hasEndedBefore(today)) {
            throw new CampaignEndedException(period.end());
        }
        if (status == target) {
            return this;
        }
        return new Campaign(id, businessId, name, description, period, zone, target, estimatedBudget);
    }

    public Long getId() {
        return id;
    }

    public Long getBusinessId() {
        return businessId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public DateRange getPeriod() {
        return period;
    }

    public CampaignZone getZone() {
        return zone;
    }

    public CampaignStatus getStatus() {
        return status;
    }

    public Money getEstimatedBudget() {
        return estimatedBudget;
    }
}
