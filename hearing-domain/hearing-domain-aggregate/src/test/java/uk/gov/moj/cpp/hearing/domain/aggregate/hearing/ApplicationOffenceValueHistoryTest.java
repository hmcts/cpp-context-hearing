package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.Plea;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ApplicationOffenceValueHistoryTest {

    private static final LocalDate CLONED_DATE = LocalDate.of(2025, 1, 10);

    private final ApplicationOffenceValueHistory history = new ApplicationOffenceValueHistory();
    private final UUID applicationId = randomUUID();
    private final UUID offenceId = randomUUID();
    private final ApplicationOffenceValues arrival = new ApplicationOffenceValues(plea("GUILTY"), indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY), null, CLONED_DATE);

    @Test
    void arrivalIsRecordedAsClonedAndAsEntered() {
        history.recordArrival(applicationId, offenceId, arrival);

        assertThat(history.holds(applicationId), is(true));
        assertThat(history.cloned(applicationId, offenceId), is(Optional.of(arrival)));
        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival)));
    }

    @Test
    void aLaterArrivalNeverOverwrites() {
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordEntered(offenceId, values -> values.withConvictionDate(null));

        history.recordArrival(applicationId, offenceId, ApplicationOffenceValues.NONE);

        assertThat(history.cloned(applicationId, offenceId), is(Optional.of(arrival)));
        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival.withConvictionDate(null))));
    }

    @Test
    void anEnteredValueChangesOnlyItsOwnFieldInEveryApplicationHoldingTheOffence() {
        final UUID otherApplicationId = randomUUID();
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordArrival(otherApplicationId, offenceId, arrival);
        final IndicatedPlea enteredIndicatedPlea = indicatedPlea(IndicatedPleaValue.INDICATED_NOT_GUILTY);

        history.recordEntered(offenceId, values -> values.withIndicatedPlea(enteredIndicatedPlea));

        final ApplicationOffenceValues expected = arrival.withIndicatedPlea(enteredIndicatedPlea);
        assertThat(history.entered(applicationId, offenceId), is(Optional.of(expected)));
        assertThat(history.entered(otherApplicationId, offenceId), is(Optional.of(expected)));
        assertThat(history.cloned(applicationId, offenceId), is(Optional.of(arrival)));
    }

    @Test
    void anOffenceNotRecordedIsIgnored() {
        history.recordEntered(offenceId, values -> values.withPlea(plea("NOT_GUILTY")));

        assertThat(history.entered(applicationId, offenceId), is(Optional.empty()));
        assertThat(history.holds(applicationId), is(false));
    }

    @Test
    void enteredResetsToCloned() {
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordEntered(offenceId, values -> values.withPlea(plea("NOT_GUILTY")));

        history.resetEnteredToCloned(applicationId, offenceId);

        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival)));
    }

    @Test
    void resetForgetsEverything() {
        history.recordArrival(applicationId, offenceId, arrival);

        history.reset();

        assertThat(history.holds(applicationId), is(false));
        assertThat(history.cloned(applicationId, offenceId), is(Optional.empty()));
        assertThat(history.entered(applicationId, offenceId), is(Optional.empty()));
    }

    private Plea plea(final String pleaValue) {
        return Plea.plea().withOffenceId(offenceId).withOriginatingHearingId(randomUUID()).withPleaDate(CLONED_DATE).withPleaValue(pleaValue).build();
    }

    private IndicatedPlea indicatedPlea(final IndicatedPleaValue indicatedPleaValue) {
        return IndicatedPlea.indicatedPlea().withOffenceId(offenceId).withOriginatingHearingId(randomUUID())
                .withIndicatedPleaDate(CLONED_DATE).withIndicatedPleaValue(indicatedPleaValue).build();
    }
}
