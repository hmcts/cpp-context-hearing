package uk.gov.moj.cpp.hearing.domain.aggregate.util;

import static java.util.Objects.nonNull;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;

import java.util.Set;
import java.util.UUID;

/**
 * Plea, verdict and conviction date cloned onto an application's offences from the concluded case. Answers
 * two questions:
 * <ul>
 *   <li>Was a value on an application offence cloned from the case, or entered at this hearing?
 *   ({@link #isEnteredAtThisHearing}; a conviction date has no originating hearing, so
 *   {@code ApplicationOffenceValueHistory} records which ones were entered at the hearing)</li>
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

    /**
     * Whether the plea was entered at this hearing: it carries this hearing's id. A plea or verdict is entered only at
     * the hearing that gives the application its final result, so one from any other hearing was cloned from the case.
     */
    public static boolean isEnteredAtThisHearing(final Plea plea, final UUID currentHearingId) {
        return nonNull(plea) && currentHearingId.equals(plea.getOriginatingHearingId());
    }

    /**
     * See {@link #isEnteredAtThisHearing(Plea, UUID)}.
     */
    public static boolean isEnteredAtThisHearing(final Verdict verdict, final UUID currentHearingId) {
        return nonNull(verdict) && currentHearingId.equals(verdict.getOriginatingHearingId());
    }
}
