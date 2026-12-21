package uk.gov.moj.cpp.hearing.domain.aggregate.util;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.hasSameValue;

import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ApplicationClonedValuesTest {

    private static final UUID HEARING_ID = randomUUID();
    private static final UUID CLONED_FROM = randomUUID();
    private static final LocalDate CLONED_DATE = LocalDate.of(2025, 6, 1);
    private static final LocalDate HEARING_DATE = LocalDate.of(2026, 12, 18);

    @Test
    void pleasHaveTheSameValueOnTheSamePleaValueOnlyWhateverTheirDateAndOrigin() {
        final Plea cloned = plea("GUILTY", CLONED_FROM, CLONED_DATE);

        assertThat(hasSameValue(cloned, plea("GUILTY", HEARING_ID, HEARING_DATE)), is(true));
        assertThat(hasSameValue(cloned, plea("NOT_GUILTY", HEARING_ID, HEARING_DATE)), is(false));
        assertThat(hasSameValue((Plea) null, cloned), is(false));
    }

    @Test
    void indicatedPleasHaveTheSameValueOnTheSameIndicatedPleaValueOnly() {
        final IndicatedPlea cloned = indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY, CLONED_FROM, CLONED_DATE);

        assertThat(hasSameValue(cloned, indicatedPlea(IndicatedPleaValue.INDICATED_GUILTY, HEARING_ID, HEARING_DATE)), is(true));
        assertThat(hasSameValue(cloned, indicatedPlea(IndicatedPleaValue.INDICATED_NOT_GUILTY, HEARING_ID, HEARING_DATE)), is(false));
        assertThat(hasSameValue((IndicatedPlea) null, cloned), is(false));
    }

    @Test
    void verdictsHaveTheSameValueOnTheSameVerdictTypeOnly() {
        final UUID guilty = randomUUID();
        final Verdict cloned = verdict(guilty, CLONED_FROM, CLONED_DATE);

        assertThat(hasSameValue(cloned, verdict(guilty, HEARING_ID, HEARING_DATE)), is(true));
        assertThat(hasSameValue(cloned, verdict(randomUUID(), HEARING_ID, HEARING_DATE)), is(false));
        assertThat(hasSameValue((Verdict) null, cloned), is(false));
    }

    @Test
    void aDeletedVerdictNeverHasTheSameValue() {
        final UUID guilty = randomUUID();
        final Verdict deleted = verdict(guilty, HEARING_ID, HEARING_DATE).setIsDeleted(true);

        assertThat(hasSameValue(verdict(guilty, CLONED_FROM, CLONED_DATE), deleted), is(false));
    }

    private static Verdict verdict(final UUID verdictTypeId, final UUID originatingHearingId, final LocalDate verdictDate) {
        return Verdict.verdict().withOffenceId(randomUUID()).withOriginatingHearingId(originatingHearingId).withVerdictDate(verdictDate)
                .withVerdictType(VerdictType.verdictType().withId(verdictTypeId).withCategoryType("GUILTY").build()).build();
    }

    private static Plea plea(final String pleaValue, final UUID originatingHearingId, final LocalDate pleaDate) {
        return Plea.plea().withOffenceId(randomUUID()).withPleaValue(pleaValue).withOriginatingHearingId(originatingHearingId).withPleaDate(pleaDate).build();
    }

    private static IndicatedPlea indicatedPlea(final IndicatedPleaValue value, final UUID originatingHearingId, final LocalDate date) {
        return IndicatedPlea.indicatedPlea().withOffenceId(randomUUID()).withIndicatedPleaValue(value)
                .withOriginatingHearingId(originatingHearingId).withIndicatedPleaDate(date).build();
    }
}
