package uk.gov.moj.cpp.hearing.domain.aggregate.util;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Plea, verdict and conviction date cloned onto an application's offences from the concluded case. Answers
 * two questions:
 * <ul>
 *   <li>Was a value on an application offence cloned from the case, or entered at this hearing?
 *   ({@link #isCloned}, {@link #isInheritedConvictionDate})</li>
 *   <li>Does the application's type fall under these rules? ({@link #isStatDecApplication} for a
 *   STAT DEC, {@link #isReopenApplication} for a REOPEN).</li>
 * </ul>
 */
public final class ApplicationClonedValues {

    private static final String REOPEN = "MC80524";
    private static final String STAT_DEC = "MC80527";
    private static final String STAT_DEC_SJP = "MC80528";

    private static final Set<String> STAT_DEC_APPLICATION_TYPES = Set.of(STAT_DEC, STAT_DEC_SJP);

    private ApplicationClonedValues() {
    }

    public static boolean isStatDecApplication(final CourtApplication courtApplication) {
        final String applicationTypeCode = applicationTypeCode(courtApplication);
        return nonNull(applicationTypeCode) && STAT_DEC_APPLICATION_TYPES.contains(applicationTypeCode);
    }

    /**
     * The conviction-date rule for a verdict entered on cloned values applies to REOPEN only, not STAT DEC.
     */
    public static boolean isReopenApplication(final CourtApplication courtApplication) {
        return REOPEN.equals(applicationTypeCode(courtApplication));
    }

    public static String applicationTypeCode(final CourtApplication courtApplication) {
        return nonNull(courtApplication) && nonNull(courtApplication.getType()) ? courtApplication.getType().getCode() : null;
    }

    public static boolean isCloned(final Plea plea, final UUID currentHearingId, final CourtApplication courtApplication) {
        return nonNull(plea) && isCloned(plea.getOriginatingHearingId(), plea.getPleaDate(), currentHearingId, courtApplication);
    }

    public static boolean isCloned(final Verdict verdict, final UUID currentHearingId, final CourtApplication courtApplication) {
        return nonNull(verdict) && isCloned(verdict.getOriginatingHearingId(), verdict.getVerdictDate(), currentHearingId, courtApplication);
    }

    /**
     * A conviction date on or before the day the application was received is treated as inherited from the case.
     */
    public static boolean isInheritedConvictionDate(final LocalDate convictionDate, final CourtApplication courtApplication) {
        return nonNull(convictionDate) && isOnOrBeforeApplicationReceived(convictionDate, courtApplication);
    }

    /**
     * As {@link #isInheritedConvictionDate(LocalDate, CourtApplication)}, and also the conviction date the offence
     * arrived with. A conviction date has no originating hearing, so this tells one entered at a hearing on the
     * received date apart from the cloned one.
     *
     * @param clonedConvictionDate the conviction date the offence arrived with on the application
     */
    public static boolean isInheritedConvictionDate(final LocalDate convictionDate, final LocalDate clonedConvictionDate,
                                                    final CourtApplication courtApplication) {
        return isInheritedConvictionDate(convictionDate, courtApplication) && convictionDate.equals(clonedConvictionDate);
    }

    private static boolean isCloned(final UUID originatingHearingId, final LocalDate date, final UUID currentHearingId, final CourtApplication courtApplication) {
        // a value from another hearing dated on or before the day the application was received counts as cloned;
        // a dateless value from another hearing counts as cloned
        return !currentHearingId.equals(originatingHearingId)
                && (isNull(date) || isOnOrBeforeApplicationReceived(date, courtApplication));
    }

    private static boolean isOnOrBeforeApplicationReceived(final LocalDate date, final CourtApplication courtApplication) {
        return nonNull(courtApplication.getApplicationReceivedDate()) && !date.isAfter(courtApplication.getApplicationReceivedDate());
    }
}
