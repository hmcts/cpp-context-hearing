package uk.gov.moj.cpp.hearing.domain.event;

import static java.util.Collections.unmodifiableList;

import uk.gov.justice.domain.annotation.Event;
import uk.gov.moj.cpp.hearing.command.RecordedHearingDayEstablishment;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDayCustodialEstablishmentDetails;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The custodial establishments resulted on {@code hearingDay} of a multi-day hearing.
 * <ul>
 * <li>{@code establishments}: what this share recorded. Each item carries its own
 * {@code hearingDates}: the days after the shared day that are in the future and on which that
 * person has not been resulted yet. The shared day itself is not included.</li>
 * <li>{@code hearingDayCustodialEstablishments}: the hearing's full state after this share, one
 * item per person per hearing date.</li>
 * </ul>
 */
@Event("hearing.events.hearing-day-custodial-establishment-recorded")
public class HearingDayCustodialEstablishmentRecorded implements Serializable {

    private static final long serialVersionUID = 1L;

    private final UUID hearingId;
    private final LocalDate hearingDay;
    private final List<RecordedHearingDayEstablishment> establishments;
    private final List<HearingDayCustodialEstablishmentDetails> hearingDayCustodialEstablishments;

    @JsonCreator
    public HearingDayCustodialEstablishmentRecorded(@JsonProperty("hearingId") final UUID hearingId,
                                                    @JsonProperty("hearingDay") final LocalDate hearingDay,
                                                    @JsonProperty("establishments") final List<RecordedHearingDayEstablishment> establishments,
                                                    @JsonProperty("hearingDayCustodialEstablishments") final List<HearingDayCustodialEstablishmentDetails> hearingDayCustodialEstablishments) {
        this.hearingId = hearingId;
        this.hearingDay = hearingDay;
        this.establishments = unmodifiableList(new ArrayList<>(establishments));
        this.hearingDayCustodialEstablishments = unmodifiableList(new ArrayList<>(hearingDayCustodialEstablishments));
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

    /**
     * @return the hearing's full state after this share
     */
    public List<HearingDayCustodialEstablishmentDetails> getHearingDayCustodialEstablishments() {
        return hearingDayCustodialEstablishments;
    }
}
