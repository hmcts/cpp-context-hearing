package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import uk.gov.justice.core.courts.HearingDay;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Works out the days a custodial establishment resulted for one person on a hearing day applies
 * to: every day of the hearing after the shared day that is in the future (after today) and on
 * which that person has not been resulted yet. The shared day itself is not taken, so a row an
 * earlier share wrote for it is kept. Days before the shared day are never taken (AC2), nor are
 * days that are today or in the past, or on which the person was already resulted. Stateless, so
 * it adds nothing to the aggregate's serialised form.
 */
public final class HearingDayCustodialEstablishmentDates {

    /**
     * Sitting days are stored in UTC. The day a clerk shares, and the day Manage Hearing shows,
     * is the UK local date of the sitting day, so dates (and "today") are taken in this zone.
     */
    private static final ZoneId UK_ZONE = ZoneId.of("Europe/London");

    private HearingDayCustodialEstablishmentDates() {
    }

    /**
     * @param hearingDays          the hearing's days
     * @param sharedDay            the day being shared
     * @param sharedForThePerson   whether the person was already resulted (shared) on a given day
     * @return the dates to record for the person, in date order
     */
    public static List<LocalDate> datesToRecord(final List<HearingDay> hearingDays,
                                                final LocalDate sharedDay,
                                                final Predicate<LocalDate> sharedForThePerson) {
        return datesToRecord(hearingDays, sharedDay, sharedForThePerson, LocalDate.now(UK_ZONE));
    }

    /**
     * As {@link #datesToRecord(List, LocalDate, Predicate)}, with "today" supplied so the rule can
     * be tested against fixed dates.
     */
    static List<LocalDate> datesToRecord(final List<HearingDay> hearingDays,
                                         final LocalDate sharedDay,
                                         final Predicate<LocalDate> sharedForThePerson,
                                         final LocalDate today) {

        final List<LocalDate> sittingDates = hearingDays.stream()
                .map(HearingDay::getSittingDay)
                .filter(Objects::nonNull)
                .map(sittingDay -> sittingDay.withZoneSameInstant(UK_ZONE).toLocalDate())
                .distinct()
                .sorted()
                .toList();

        return sittingDates.stream()
                .filter(date -> date.isAfter(sharedDay) && date.isAfter(today) && !sharedForThePerson.test(date))
                .toList();
    }
}
