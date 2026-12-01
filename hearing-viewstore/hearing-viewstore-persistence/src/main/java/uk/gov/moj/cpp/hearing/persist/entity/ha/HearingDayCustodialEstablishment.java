package uk.gov.moj.cpp.hearing.persist.entity.ha;

import javax.persistence.Column;
import javax.persistence.EmbeddedId;
import javax.persistence.Entity;
import javax.persistence.Table;

/**
 * The custodial establishment that applies to one person on one day of a multi-day hearing, as
 * recorded from a shared result. Manage Hearing reads it for the selected day.
 */
@Entity
@Table(name = "ha_hearing_day_custodial_establishment")
public class HearingDayCustodialEstablishment {

    @EmbeddedId
    private HearingDayCustodialEstablishmentKey id;

    @Column(name = "establishment", nullable = false)
    private String establishment;

    public HearingDayCustodialEstablishment() {
    }

    public HearingDayCustodialEstablishment(final HearingDayCustodialEstablishmentKey id, final String establishment) {
        this.id = id;
        this.establishment = establishment;
    }

    public HearingDayCustodialEstablishmentKey getId() {
        return id;
    }

    public String getEstablishment() {
        return establishment;
    }

    public void setEstablishment(final String establishment) {
        this.establishment = establishment;
    }
}
