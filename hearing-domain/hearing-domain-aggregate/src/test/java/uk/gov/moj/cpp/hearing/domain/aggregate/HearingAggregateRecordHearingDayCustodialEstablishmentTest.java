package uk.gov.moj.cpp.hearing.domain.aggregate;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.Target2;
import uk.gov.moj.cpp.hearing.command.HearingDayEstablishment;
import uk.gov.moj.cpp.hearing.command.RecordedHearingDayEstablishment;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingAggregateMomento;
import uk.gov.moj.cpp.hearing.domain.event.HearingChangeIgnored;
import uk.gov.moj.cpp.hearing.domain.event.HearingDayCustodialEstablishmentRecorded;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HearingAggregateRecordHearingDayCustodialEstablishmentTest {

    // Relative to the UK date the aggregate uses as "today", so every day stays in the future.
    private static final LocalDate DAY_1 = LocalDate.now(ZoneId.of("Europe/London")).plusDays(1);
    private static final LocalDate DAY_2 = DAY_1.plusDays(1);
    private static final LocalDate DAY_3 = DAY_1.plusDays(2);

    private final UUID hearingId = randomUUID();
    private final UUID defendantA = randomUUID();
    private final UUID defendantB = randomUUID();

    private HearingAggregate aggregate;
    private HearingAggregateMomento momento;
    private final Map<LocalDate, Map<UUID, Target2>> sharedTargetsByDay = new HashMap<>();

    @BeforeEach
    void setUp() {
        aggregate = new HearingAggregate();
        momento = mock(HearingAggregateMomento.class);
        setField(aggregate, "momento", momento);
        when(momento.getMultiDaySavedTargets()).thenReturn(sharedTargetsByDay);
    }

    private static HearingDay day(final LocalDate date) {
        return HearingDay.hearingDay().withSittingDay(date.atTime(10, 0).atZone(UTC)).build();
    }

    private void givenHearingWithDays(final LocalDate... dates) {
        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(Arrays.stream(dates).map(HearingAggregateRecordHearingDayCustodialEstablishmentTest::day).toList())
                .build();
        when(momento.getHearing()).thenReturn(hearing);
    }

    private void givenShared(final LocalDate day, final Target2 target) {
        sharedTargetsByDay.computeIfAbsent(day, d -> new HashMap<>()).put(target.getTargetId(), target);
    }

    private static Target2 caseTarget(final UUID defendantId) {
        return Target2.target2().withTargetId(randomUUID()).withDefendantId(defendantId).withOffenceId(randomUUID()).build();
    }

    private static Target2 applicationTarget(final UUID applicationId) {
        return Target2.target2().withTargetId(applicationId).withApplicationId(applicationId).build();
    }

    private HearingDayCustodialEstablishmentRecorded record(final LocalDate hearingDay, final HearingDayEstablishment... establishments) {
        final List<Object> events = aggregate.recordHearingDayCustodialEstablishment(hearingId, hearingDay, List.of(establishments)).toList();
        assertThat(events.size(), is(1));
        return (HearingDayCustodialEstablishmentRecorded) events.get(0);
    }

    @Test
    void raisesEventWithTheSharedDayAndEveryLaterDayForEachPerson() {
        givenHearingWithDays(DAY_1, DAY_2, DAY_3);
        givenShared(DAY_1, caseTarget(defendantA));

        final HearingDayCustodialEstablishmentRecorded recorded =
                record(DAY_1, new HearingDayEstablishment(defendantA, "HMP Example", null));

        assertThat(recorded.getHearingId(), is(hearingId));
        assertThat(recorded.getHearingDay(), is(DAY_1));
        assertThat(recorded.getEstablishments(), contains(
                new RecordedHearingDayEstablishment(defendantA, "HMP Example", null, List.of(DAY_1, DAY_2, DAY_3))));
    }

    /**
     * Day 2 was shared for A only. B's late day-1 result must still reach day 2, because B was not
     * resulted on day 2. A's day-1 value must not, because A was.
     */
    @Test
    void laterDaysAreSkippedOnlyForThePersonResultedOnThem() {
        givenHearingWithDays(DAY_1, DAY_2, DAY_3);
        givenShared(DAY_2, caseTarget(defendantA));

        final HearingDayCustodialEstablishmentRecorded recorded = record(DAY_1,
                new HearingDayEstablishment(defendantA, "HMP Example", null),
                new HearingDayEstablishment(defendantB, "HMP Sample", null));

        assertThat(recorded.getEstablishments(), contains(
                new RecordedHearingDayEstablishment(defendantA, "HMP Example", null, List.of(DAY_1, DAY_3)),
                new RecordedHearingDayEstablishment(defendantB, "HMP Sample", null, List.of(DAY_1, DAY_2, DAY_3))));
    }

    /**
     * An application subject is matched by the application its result was entered on, because an
     * application-level target carries no defendant id.
     */
    @Test
    void anApplicationSubjectIsMatchedByItsApplication() {
        final UUID subjectId = randomUUID();
        final UUID applicationId = randomUUID();
        final UUID otherApplicationId = randomUUID();
        givenHearingWithDays(DAY_1, DAY_2, DAY_3);
        givenShared(DAY_2, applicationTarget(applicationId));
        givenShared(DAY_3, applicationTarget(otherApplicationId));

        final HearingDayCustodialEstablishmentRecorded recorded =
                record(DAY_1, new HearingDayEstablishment(subjectId, "HMP Example", applicationId));

        assertThat(recorded.getEstablishments(), contains(
                new RecordedHearingDayEstablishment(subjectId, "HMP Example", applicationId, List.of(DAY_1, DAY_3))));
    }

    /**
     * An application-level target that happens to carry the defendant's id does not count as the
     * case defendant being resulted on that day: only case targets (no application id) do.
     */
    @Test
    void aCaseDefendantIsNotMatchedByAnApplicationTargetCarryingTheirDefendantId() {
        givenHearingWithDays(DAY_1, DAY_2, DAY_3);
        givenShared(DAY_2, Target2.target2().withTargetId(randomUUID()).withApplicationId(randomUUID()).withDefendantId(defendantA).build());

        final HearingDayCustodialEstablishmentRecorded recorded =
                record(DAY_1, new HearingDayEstablishment(defendantA, "HMP Example", null));

        assertThat(recorded.getEstablishments(), contains(
                new RecordedHearingDayEstablishment(defendantA, "HMP Example", null, List.of(DAY_1, DAY_2, DAY_3))));
    }

    @Test
    void ignoresWhenHearingNotFound() {
        when(momento.getHearing()).thenReturn(null);

        final List<Object> events = aggregate.recordHearingDayCustodialEstablishment(hearingId, DAY_1,
                List.of(new HearingDayEstablishment(defendantA, "HMP Example", null))).toList();

        assertThat(events.get(0), instanceOf(HearingChangeIgnored.class));
    }

    @Test
    void ignoresWhenHearingDeletedOrDuplicate() {
        givenHearingWithDays(DAY_1, DAY_2);
        when(momento.isDeletedOrDuplicated()).thenReturn(true);

        final List<Object> events = aggregate.recordHearingDayCustodialEstablishment(hearingId, DAY_1,
                List.of(new HearingDayEstablishment(defendantA, "HMP Example", null))).toList();

        assertThat(events.get(0), instanceOf(HearingChangeIgnored.class));
    }

    @Test
    void raisesEventWithNoDatesWhenNoDayFromTheSharedDayOnward() {
        givenHearingWithDays(DAY_1, DAY_2);

        final HearingDayCustodialEstablishmentRecorded recorded =
                record(DAY_3, new HearingDayEstablishment(defendantA, "HMP Example", null));

        assertThat(recorded.getEstablishments().get(0).getHearingDates().isEmpty(), is(true));
    }
}
