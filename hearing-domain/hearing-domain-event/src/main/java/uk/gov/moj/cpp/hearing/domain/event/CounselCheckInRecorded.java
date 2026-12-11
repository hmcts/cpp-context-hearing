package uk.gov.moj.cpp.hearing.domain.event;

import uk.gov.justice.domain.annotation.Event;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Closes every successful add-defence-counsel / add-prosecution-counsel command. One check-in can record
 * several counsels (applicant and respondent counsel on a hearing with several applications), so the check-in
 * page waits for this single event rather than for the individual counsel events (CAD-2010).
 */
@Event("hearing.counsel-check-in-recorded")
public class CounselCheckInRecorded implements Serializable {

    private static final long serialVersionUID = 1L;

    public enum RequestedAs {
        DEFENCE,
        PROSECUTION
    }

    public enum RecordedAs {
        DEFENCE,
        PROSECUTION,
        APPLICANT,
        RESPONDENT
    }

    public enum Result {
        /** A new counsel was recorded. */
        ADDED,
        /** An existing counsel of the same name and day was linked to further parties. */
        MERGED,
        /** An existing counsel of the same name and day already covered the parties. */
        ALREADY_RECORDED
    }

    private final UUID hearingId;

    private final UUID counselId;

    private final RequestedAs requestedAs;

    private final List<Outcome> outcomes;

    @JsonCreator
    public CounselCheckInRecorded(@JsonProperty("hearingId") final UUID hearingId,
                                  @JsonProperty("counselId") final UUID counselId,
                                  @JsonProperty("requestedAs") final RequestedAs requestedAs,
                                  @JsonProperty("outcomes") final List<Outcome> outcomes) {
        this.hearingId = hearingId;
        this.counselId = counselId;
        this.requestedAs = requestedAs;
        this.outcomes = new ArrayList<>(outcomes);
    }

    public UUID getHearingId() {
        return hearingId;
    }

    public UUID getCounselId() {
        return counselId;
    }

    public RequestedAs getRequestedAs() {
        return requestedAs;
    }

    public List<Outcome> getOutcomes() {
        return new ArrayList<>(outcomes);
    }

    public static class Outcome implements Serializable {

        private static final long serialVersionUID = 1L;

        private final RecordedAs recordedAs;

        private final UUID counselId;

        private final Result result;

        @JsonCreator
        public Outcome(@JsonProperty("recordedAs") final RecordedAs recordedAs,
                       @JsonProperty("counselId") final UUID counselId,
                       @JsonProperty("result") final Result result) {
            this.recordedAs = recordedAs;
            this.counselId = counselId;
            this.result = result;
        }

        public RecordedAs getRecordedAs() {
            return recordedAs;
        }

        public UUID getCounselId() {
            return counselId;
        }

        public Result getResult() {
            return result;
        }
    }
}
