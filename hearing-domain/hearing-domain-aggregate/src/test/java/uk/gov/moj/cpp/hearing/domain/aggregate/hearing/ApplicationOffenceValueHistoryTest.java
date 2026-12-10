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
    private final ApplicationOffenceValues arrival = new ApplicationOffenceValues(plea("GUILTY"),
            indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY), null, CLONED_DATE);

    @Test
    void arrivalIsRecordedAsClonedAndAsEntered() {
        history.recordArrival(applicationId, offenceId, arrival);

        assertThat(history.cloned(applicationId, offenceId), is(Optional.of(arrival)));
        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival)));
    }

    @Test
    void aLaterArrivalNeverOverwrites() {
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordEnteredConvictionDate(offenceId, null);

        history.recordArrival(applicationId, offenceId, ApplicationOffenceValues.NONE);

        assertThat(history.cloned(applicationId, offenceId), is(Optional.of(arrival)));
        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival.withConvictionDate(null))));
    }

    @Test
    void anEnteredValueChangesOnlyItsOwnFieldInEveryApplicationHoldingTheOffence() {
        final UUID otherApplicationId = randomUUID();
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordArrival(otherApplicationId, offenceId, arrival);
        final Plea enteredPlea = plea("NOT_GUILTY");

        history.recordEnteredPlea(offenceId, enteredPlea);

        final ApplicationOffenceValues expected = arrival.withPlea(enteredPlea);
        assertThat(history.entered(applicationId, offenceId), is(Optional.of(expected)));
        assertThat(history.entered(otherApplicationId, offenceId), is(Optional.of(expected)));
        assertThat(history.cloned(applicationId, offenceId), is(Optional.of(arrival)));
    }

    @Test
    void anEnteredIndicatedPleaChangesOnlyItsOwnFieldInEveryApplicationHoldingTheOffence() {
        final UUID otherApplicationId = randomUUID();
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordArrival(otherApplicationId, offenceId, arrival);
        final IndicatedPlea enteredIndicatedPlea = indicatedPlea(IndicatedPleaValue.INDICATED_NOT_GUILTY);

        history.recordEnteredIndicatedPlea(offenceId, enteredIndicatedPlea);

        final ApplicationOffenceValues expected = arrival.withIndicatedPlea(enteredIndicatedPlea);
        assertThat(history.entered(applicationId, offenceId), is(Optional.of(expected)));
        assertThat(history.entered(otherApplicationId, offenceId), is(Optional.of(expected)));
        assertThat(history.cloned(applicationId, offenceId), is(Optional.of(arrival)));
    }

    @Test
    void aPleaEnteredWithoutAnIndicatedPleaRecordsNone() {
        history.recordArrival(applicationId, offenceId, arrival);

        history.recordEnteredIndicatedPlea(offenceId, null);

        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival.withIndicatedPlea(null))));
    }

    @Test
    void anOffenceNotRecordedIsIgnored() {
        history.recordEnteredPlea(offenceId, plea("NOT_GUILTY"));

        assertThat(history.entered(applicationId, offenceId), is(Optional.empty()));
        assertThat(history.cloned(applicationId, offenceId), is(Optional.empty()));
    }

    @Test
    void enteredResetsToCloned() {
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordEnteredPlea(offenceId, plea("NOT_GUILTY"));
        history.recordEnteredIndicatedPlea(offenceId, indicatedPlea(IndicatedPleaValue.INDICATED_NOT_GUILTY));

        history.resetEnteredToCloned(applicationId, offenceId);

        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival)));
    }

    @Test
    void aConvictionDateEnteredIsMarkedEvenWhenItEqualsTheClonedOne() {
        history.recordArrival(applicationId, offenceId, arrival);

        history.recordEnteredConvictionDate(offenceId, CLONED_DATE);

        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival)));
        assertThat(history.isConvictionDateEntered(applicationId, offenceId), is(true));
    }

    @Test
    void aConvictionDateIsNotMarkedEnteredOnArrival() {
        history.recordArrival(applicationId, offenceId, arrival);

        assertThat(history.isConvictionDateEntered(applicationId, offenceId), is(false));
    }

    @Test
    void theConvictionDateIsAsClonedUntilOneIsAddedOrRemovedAtTheHearing() {
        assertThat(history.isConvictionDateAsCloned(applicationId, offenceId), is(false));

        history.recordArrival(applicationId, offenceId, arrival);
        assertThat(history.isConvictionDateAsCloned(applicationId, offenceId), is(true));

        history.recordEnteredConvictionDate(offenceId, null);
        assertThat(history.isConvictionDateAsCloned(applicationId, offenceId), is(false));
    }

    @Test
    void resetToClonedForgetsTheEnteredConvictionDate() {
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordEnteredConvictionDate(offenceId, CLONED_DATE.plusDays(1));

        history.resetEnteredToCloned(applicationId, offenceId);

        assertThat(history.entered(applicationId, offenceId), is(Optional.of(arrival)));
        assertThat(history.isConvictionDateEntered(applicationId, offenceId), is(false));
    }

    @Test
    void resetForgetsEverything() {
        history.recordArrival(applicationId, offenceId, arrival);
        history.recordEnteredIndicatedPlea(offenceId, indicatedPlea(IndicatedPleaValue.INDICATED_NOT_GUILTY));
        history.recordEnteredConvictionDate(offenceId, CLONED_DATE);

        history.reset();

        assertThat(history.cloned(applicationId, offenceId), is(Optional.empty()));
        assertThat(history.entered(applicationId, offenceId), is(Optional.empty()));
        assertThat(history.isConvictionDateEntered(applicationId, offenceId), is(false));
    }

    private IndicatedPlea indicatedPlea(final IndicatedPleaValue indicatedPleaValue) {
        return IndicatedPlea.indicatedPlea().withOffenceId(offenceId).withOriginatingHearingId(randomUUID())
                .withIndicatedPleaDate(CLONED_DATE).withIndicatedPleaValue(indicatedPleaValue).build();
    }

    private Plea plea(final String pleaValue) {
        return Plea.plea().withOffenceId(offenceId).withOriginatingHearingId(randomUUID()).withPleaDate(CLONED_DATE).withPleaValue(pleaValue).build();
    }
}
