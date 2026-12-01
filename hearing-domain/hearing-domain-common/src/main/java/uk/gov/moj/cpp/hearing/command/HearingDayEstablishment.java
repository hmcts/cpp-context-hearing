package uk.gov.moj.cpp.hearing.command;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The custodial establishment resulted for one person on a multi-day hearing. {@code personId} is
 * the case defendant id, or the court application subject's party id. {@code applicationId} is set
 * only for an application subject, and names the application the result was entered on.
 * {@code establishment} is the establishment name as resulted (the prison prompt value).
 */
public class HearingDayEstablishment implements Serializable {

    private static final long serialVersionUID = 1L;

    private final UUID personId;
    private final String establishment;
    private final UUID applicationId;

    @JsonCreator
    public HearingDayEstablishment(@JsonProperty("personId") final UUID personId,
                                   @JsonProperty("establishment") final String establishment,
                                   @JsonProperty("applicationId") final UUID applicationId) {
        this.personId = personId;
        this.establishment = establishment;
        this.applicationId = applicationId;
    }

    public UUID getPersonId() {
        return personId;
    }

    public String getEstablishment() {
        return establishment;
    }

    public UUID getApplicationId() {
        return applicationId;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        final HearingDayEstablishment that = (HearingDayEstablishment) o;
        return Objects.equals(personId, that.personId)
                && Objects.equals(establishment, that.establishment)
                && Objects.equals(applicationId, that.applicationId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(personId, establishment, applicationId);
    }
}
