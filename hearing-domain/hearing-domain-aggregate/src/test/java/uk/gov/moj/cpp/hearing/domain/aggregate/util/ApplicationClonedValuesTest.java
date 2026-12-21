package uk.gov.moj.cpp.hearing.domain.aggregate.util;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.isUnchangedClonedValue;

import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.Plea;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ApplicationClonedValuesTest {

    private static final UUID HEARING_ID = randomUUID();
    private static final UUID CLONED_FROM = randomUUID();
    private static final LocalDate CLONED_DATE = LocalDate.of(2025, 6, 1);
    private static final LocalDate HEARING_DATE = LocalDate.of(2026, 12, 18);

    @Test
    void pleaWithTheClonedValueDatedTheHearingDateIsUnchanged() {
        assertThat(isUnchangedClonedValue(plea("GUILTY", CLONED_FROM, CLONED_DATE), plea("GUILTY", CLONED_FROM, HEARING_DATE), HEARING_ID), is(true));
        assertThat(isUnchangedClonedValue(plea("GUILTY", null, CLONED_DATE), plea("GUILTY", null, HEARING_DATE), HEARING_ID), is(true));
    }

    @Test
    void pleaWithAnotherValueIsChanged() {
        assertThat(isUnchangedClonedValue(plea("GUILTY", CLONED_FROM, CLONED_DATE), plea("NOT_GUILTY", CLONED_FROM, HEARING_DATE), HEARING_ID), is(false));
    }

    @Test
    void pleaEnteredAtThisHearingIsNotCloned() {
        assertThat(isUnchangedClonedValue(plea("GUILTY", HEARING_ID, HEARING_DATE), plea("GUILTY", null, HEARING_DATE), HEARING_ID), is(false));
    }

    @Test
    void withoutACurrentOrSubmittedPleaNothingIsUnchanged() {
        assertThat(isUnchangedClonedValue(null, plea("GUILTY", null, HEARING_DATE), HEARING_ID), is(false));
        assertThat(isUnchangedClonedValue(plea("GUILTY", CLONED_FROM, CLONED_DATE), (Plea) null, HEARING_ID), is(false));
    }

    @Test
    void indicatedPleaIsUnchangedOnTheSameValueOnly() {
        final IndicatedPlea cloned = indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY, CLONED_FROM, CLONED_DATE);

        assertThat(isUnchangedClonedValue(cloned, indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY, null, HEARING_DATE), HEARING_ID), is(true));
        assertThat(isUnchangedClonedValue(cloned, indicatedPlea(IndicatedPleaValue.INDICATED_NOT_GUILTY, null, HEARING_DATE), HEARING_ID), is(false));
        assertThat(isUnchangedClonedValue(indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY, HEARING_ID, HEARING_DATE),
                indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY, null, HEARING_DATE), HEARING_ID), is(false));
    }

    private static Plea plea(final String pleaValue, final UUID originatingHearingId, final LocalDate pleaDate) {
        return Plea.plea().withOffenceId(randomUUID()).withPleaValue(pleaValue).withOriginatingHearingId(originatingHearingId).withPleaDate(pleaDate).build();
    }

    private static IndicatedPlea indicatedPlea(final IndicatedPleaValue value, final UUID originatingHearingId, final LocalDate date) {
        return IndicatedPlea.indicatedPlea().withOffenceId(randomUUID()).withIndicatedPleaValue(value)
                .withOriginatingHearingId(originatingHearingId).withIndicatedPleaDate(date).build();
    }
}
