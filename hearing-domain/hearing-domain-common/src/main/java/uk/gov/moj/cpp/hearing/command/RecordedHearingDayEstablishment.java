package uk.gov.moj.cpp.hearing.command;

import static java.util.Collections.unmodifiableList;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One person's recorded custodial establishment and the hearing days it applies to. The days are
 * worked out per person, because one person may have been resulted on a later day and another
 * not.
 */
public class RecordedHearingDayEstablishment implements Serializable {

    private static final long serialVersionUID = 1L;

    private final UUID personId;
    private final String establishment;
    private final UUID applicationId;
    private final List<LocalDate> hearingDates;

    @JsonCreator
    public RecordedHearingDayEstablishment(@JsonProperty("personId") final UUID personId,
                                           @JsonProperty("establishment") final String establishment,
                                           @JsonProperty("applicationId") final UUID applicationId,
                                           @JsonProperty("hearingDates") final List<LocalDate> hearingDates) {
        this.personId = personId;
        this.establishment = establishment;
        this.applicationId = applicationId;
        this.hearingDates = unmodifiableList(new ArrayList<>(hearingDates));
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

    public List<LocalDate> getHearingDates() {
        return hearingDates;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        final RecordedHearingDayEstablishment that = (RecordedHearingDayEstablishment) o;
        return Objects.equals(personId, that.personId)
                && Objects.equals(establishment, that.establishment)
                && Objects.equals(applicationId, that.applicationId)
                && Objects.equals(hearingDates, that.hearingDates);
    }

    @Override
    public int hashCode() {
        return Objects.hash(personId, establishment, applicationId, hearingDates);
    }
}
