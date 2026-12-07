package uk.gov.moj.cpp.hearing.domain.event.result;

import java.io.Serializable;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One application offence whose shared plea, verdict or conviction date was changed by the system.
 */
@SuppressWarnings({"squid:S2384", "PMD.BeanMembersShouldSerialize"})
public class AdjustedApplicationOffence implements Serializable {

    private static final long serialVersionUID = 1L;

    private final UUID offenceId;
    private final ApplicationOffenceValues previous;
    private final ApplicationOffenceValues adjusted;

    @JsonCreator
    public AdjustedApplicationOffence(@JsonProperty("offenceId") final UUID offenceId,
                                      @JsonProperty("previous") final ApplicationOffenceValues previous,
                                      @JsonProperty("adjusted") final ApplicationOffenceValues adjusted) {
        this.offenceId = offenceId;
        this.previous = previous;
        this.adjusted = adjusted;
    }

    public UUID getOffenceId() {
        return offenceId;
    }

    public ApplicationOffenceValues getPrevious() {
        return previous;
    }

    public ApplicationOffenceValues getAdjusted() {
        return adjusted;
    }
}
