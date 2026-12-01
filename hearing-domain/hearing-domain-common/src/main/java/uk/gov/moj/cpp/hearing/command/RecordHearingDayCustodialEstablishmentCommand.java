package uk.gov.moj.cpp.hearing.command;

import static java.util.Collections.unmodifiableList;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Payload of {@code hearing.command.record-hearing-day-custodial-establishment}: the custodial
 * establishments resulted on {@code hearingDay} (the shared day) of a multi-day hearing.
 */
public class RecordHearingDayCustodialEstablishmentCommand {

    private final UUID hearingId;
    private final LocalDate hearingDay;
    private final List<HearingDayEstablishment> establishments;

    @JsonCreator
    public RecordHearingDayCustodialEstablishmentCommand(@JsonProperty("hearingId") final UUID hearingId,
                                                         @JsonProperty("hearingDay") final LocalDate hearingDay,
                                                         @JsonProperty("establishments") final List<HearingDayEstablishment> establishments) {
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

    public List<HearingDayEstablishment> getEstablishments() {
        return establishments;
    }
}
