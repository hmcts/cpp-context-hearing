package uk.gov.moj.cpp.hearing.persist.entity.ha;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import javax.persistence.Column;
import javax.persistence.Embeddable;

@Embeddable
public class HearingDayCustodialEstablishmentKey implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "hearing_id", nullable = false)
    private UUID hearingId;

    @Column(name = "person_id", nullable = false)
    private UUID personId;

    @Column(name = "hearing_date", nullable = false)
    private LocalDate hearingDate;

    public HearingDayCustodialEstablishmentKey() {
    }

    public HearingDayCustodialEstablishmentKey(final UUID hearingId, final UUID personId, final LocalDate hearingDate) {
        this.hearingId = hearingId;
        this.personId = personId;
        this.hearingDate = hearingDate;
    }

    public UUID getHearingId() {
        return hearingId;
    }

    public UUID getPersonId() {
        return personId;
    }

    public LocalDate getHearingDate() {
        return hearingDate;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        final HearingDayCustodialEstablishmentKey that = (HearingDayCustodialEstablishmentKey) o;
        return Objects.equals(hearingId, that.hearingId)
                && Objects.equals(personId, that.personId)
                && Objects.equals(hearingDate, that.hearingDate);
    }

    @Override
    public int hashCode() {
        return Objects.hash(hearingId, personId, hearingDate);
    }
}
