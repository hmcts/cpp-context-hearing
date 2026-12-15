package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.time.ZoneOffset.UTC;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;

import uk.gov.justice.core.courts.HearingDay;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

class HearingDayCustodialEstablishmentDatesTest {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_2 = DAY_1.plusDays(1);
    private static final LocalDate DAY_3 = DAY_1.plusDays(2);
    private static final LocalDate DAY_4 = DAY_1.plusDays(3);
    // Before every hearing day unless a test says otherwise, so the future-date rule does not interfere.
    private static final LocalDate TODAY = DAY_1.minusDays(1);

    private static final Predicate<LocalDate> NOT_SHARED_FOR_THE_PERSON = day -> false;

    private static HearingDay day(final LocalDate date) {
        return HearingDay.hearingDay().withSittingDay(date.atTime(10, 0).atZone(UTC)).build();
    }

    private static Predicate<LocalDate> sharedForThePersonOn(final LocalDate... days) {
        return Set.of(days)::contains;
    }

    // Deliberately out of order, to show the result is in date order.
    private final List<HearingDay> fourDays = List.of(day(DAY_3), day(DAY_1), day(DAY_4), day(DAY_2));

    @Test
    void everyLaterDayThePersonWasNotResultedOnIsRecorded() {
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_1, sharedForThePersonOn(DAY_1), TODAY),
                contains(DAY_2, DAY_3, DAY_4));
    }

    @Test
    void laterDaysThePersonWasResultedOnAreSkippedAndLaterDaysStillRecorded() {
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_1, sharedForThePersonOn(DAY_1, DAY_2), TODAY),
                contains(DAY_3, DAY_4));
    }

    @Test
    void pastDaysBeforeTheSharedDayAreNotRecorded() {
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_3, NOT_SHARED_FOR_THE_PERSON, DAY_2),
                contains(DAY_4));
    }

    /**
     * AC2: no day before the shared day takes the value, even an unresulted future one. That case
     * arises when a future day is shared ahead of an earlier one, which the UI allows with a
     * warning.
     */
    @Test
    void futureDaysBeforeTheSharedDayAreNotRecorded() {
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_3, NOT_SHARED_FOR_THE_PERSON, TODAY),
                contains(DAY_4));
    }

    /**
     * The shared day itself is never recorded, whether or not the person is marked shared on it:
     * only the days after it are. Sharing the last day therefore records nothing.
     */
    @Test
    void sharedDayItselfIsNotRecorded() {
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_4, sharedForThePersonOn(DAY_4), TODAY),
                empty());
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_4, NOT_SHARED_FOR_THE_PERSON, TODAY),
                empty());
    }

    @Test
    void nothingIsRecordedWhenTheSharedDayIsAfterTheLastHearingDay() {
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_4.plusDays(1), NOT_SHARED_FOR_THE_PERSON, TODAY),
                empty());
    }

    /**
     * A summer sitting at 23:30 UTC is already the next day in the UK (BST). The UK date is the
     * one the clerk shares and Manage Hearing shows, so the shared day is matched, and the later
     * day recorded, by UK date.
     */
    @Test
    void sittingDaysAreTakenAsUkLocalDates() {
        final LocalDate summerDay = LocalDate.of(2026, 7, 1);
        final List<HearingDay> days = List.of(
                HearingDay.hearingDay().withSittingDay(summerDay.atTime(23, 30).atZone(UTC)).build(),
                HearingDay.hearingDay().withSittingDay(summerDay.plusDays(1).atTime(23, 30).atZone(UTC)).build());

        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(days, summerDay.plusDays(1), NOT_SHARED_FOR_THE_PERSON, summerDay),
                contains(summerDay.plusDays(2)));
    }

    /**
     * When a past day is shared (for example a late share), later days are recorded only when they
     * are after today: today and earlier days are left as they are.
     */
    @Test
    void laterDaysAreRecordedOnlyWhenInTheFuture() {
        assertThat(HearingDayCustodialEstablishmentDates.datesToRecord(fourDays, DAY_1, NOT_SHARED_FOR_THE_PERSON, DAY_3),
                contains(DAY_4));
    }
}
