package uk.gov.moj.cpp.hearing.domain.event;

import static java.util.Collections.unmodifiableList;

import uk.gov.justice.domain.annotation.Event;
import uk.gov.moj.cpp.hearing.command.RecordedHearingDayEstablishment;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The custodial establishments resulted on {@code hearingDay} of a multi-day hearing. Each item
 * carries its own {@code hearingDates}: the shared day plus the later future days on which that
 * person has not been resulted yet.
 */
@Event("hearing.events.hearing-day-custodial-establishment-recorded")
public class HearingDayCustodialEstablishmentRecorded implements Serializable {

    private static final long serialVersionUID = 1L;

    private final UUID hearingId;
    private final LocalDate hearingDay;
    private final List<RecordedHearingDayEstablishment> establishments;

    @JsonCreator
    public HearingDayCustodialEstablishmentRecorded(@JsonProperty("hearingId") final UUID hearingId,
                                                    @JsonProperty("hearingDay") final LocalDate hearingDay,
                                                    @JsonProperty("establishments") final List<RecordedHearingDayEstablishment> establishments) {
        this.hearingId = hearingId;
        this.hearingDay = hearingDay;
        this.establishments = unmodifiableList(new ArrayList<>(establishments));
    }

    public UUID getHearingId() {
        return hearingId;
    }

    public LocalDate getHearingDay() {
        return hearingDay;
    }

    public List<RecordedHearingDayEstablishment> getEstablishments() {
        return establishments;
    }
}
