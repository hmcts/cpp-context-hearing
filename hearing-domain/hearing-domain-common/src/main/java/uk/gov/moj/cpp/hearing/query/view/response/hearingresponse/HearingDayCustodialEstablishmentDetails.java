package uk.gov.moj.cpp.hearing.query.view.response.hearingresponse;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The custodial establishment of a person (case defendant id, or application subject id) on one
 * day of a multi-day hearing, as shown by Manage Hearing for that day.
 */
public class HearingDayCustodialEstablishmentDetails implements Serializable {

    private static final long serialVersionUID = 1L;

    private final UUID personId;
    private final LocalDate hearingDate;
    private final String establishment;

    @JsonCreator
    public HearingDayCustodialEstablishmentDetails(@JsonProperty("personId") final UUID personId,
                                                   @JsonProperty("hearingDate") final LocalDate hearingDate,
                                                   @JsonProperty("establishment") final String establishment) {
        this.personId = personId;
        this.hearingDate = hearingDate;
        this.establishment = establishment;
    }

    public UUID getPersonId() {
        return personId;
    }

    public LocalDate getHearingDate() {
        return hearingDate;
    }

    public String getEstablishment() {
        return establishment;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        final HearingDayCustodialEstablishmentDetails that = (HearingDayCustodialEstablishmentDetails) o;
        return Objects.equals(personId, that.personId)
                && Objects.equals(hearingDate, that.hearingDate)
                && Objects.equals(establishment, that.establishment);
    }

    @Override
    public int hashCode() {
        return Objects.hash(personId, hearingDate, establishment);
    }
}
