package uk.gov.moj.cpp.hearing.domain.aggregate.util;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.Optional.ofNullable;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingAggregateMomento;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;

import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Plea, indicated plea, verdict and conviction date cloned onto an application's offences from the concluded case. Answers
 * these questions:
 * <ul>
 *   <li>Is a plea, indicated plea or verdict still the cloned value? ({@link #hasSameValue}; one entered at the hearing
 *   with the cloned value is not a new value: the hearing UI can re-submit every offence's plea, unchanged, when one
 *   is changed. A conviction date has no value of its own to compare, so {@code ApplicationOffenceValueHistory}
 *   records which ones were entered at the hearing)</li>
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
     * The offences on the application's cases (not court-order offences).
     */
    public static Stream<Offence> applicationOffences(final CourtApplication courtApplication) {
        return ofNullable(courtApplication.getCourtApplicationCases()).map(Collection::stream).orElseGet(Stream::empty)
                .flatMap(courtApplicationCase -> ofNullable(courtApplicationCase.getOffences()).map(Collection::stream).orElseGet(Stream::empty));
    }

    /**
     * The values the offence was cloned with on one of the hearing's STAT DEC applications, if it is on one.
     */
    public static Optional<ApplicationOffenceValues> clonedValuesOnStatDecApplication(final HearingAggregateMomento momento, final UUID offenceId) {
        return statDecApplicationIdOf(momento.getHearing(), offenceId)
                .flatMap(statDecApplicationId -> momento.getApplicationOffenceValueHistory().cloned(statDecApplicationId, offenceId));
    }

    /**
     * The hearing's STAT DEC application holding the offence, if any.
     */
    private static Optional<UUID> statDecApplicationIdOf(final Hearing hearing, final UUID offenceId) {
        if (isNull(hearing) || isNull(offenceId)) {
            return Optional.empty();
        }
        return ofNullable(hearing.getCourtApplications()).map(Collection::stream).orElseGet(Stream::empty)
                .filter(ApplicationClonedValues::isStatDecApplication)
                .filter(courtApplication -> applicationOffences(courtApplication).anyMatch(offence -> offenceId.equals(offence.getId())))
                .map(CourtApplication::getId)
                .findFirst();
    }

    /**
     * Whether both pleas have the same value. A plea entered at this hearing with the value the offence was cloned with
     * is not a new plea: the hearing UI re-sends an offence's plea, dated the hearing date, whenever anything else on
     * it changes (e.g. its allocation decision).
     */
    public static boolean hasSameValue(final Plea plea, final Plea other) {
        return nonNull(plea) && nonNull(other) && Objects.equals(plea.getPleaValue(), other.getPleaValue());
    }

    /**
     * See {@link #hasSameValue(Plea, Plea)}: the same indicated plea value.
     */
    public static boolean hasSameValue(final IndicatedPlea indicatedPlea, final IndicatedPlea other) {
        return nonNull(indicatedPlea) && nonNull(other) && Objects.equals(indicatedPlea.getIndicatedPleaValue(), other.getIndicatedPleaValue());
    }

    /**
     * See {@link #hasSameValue(Plea, Plea)}: the same verdict type. A deleted verdict never has the same value. A
     * verdict entered at this hearing with the cloned value is not a new verdict either.
     */
    public static boolean hasSameValue(final Verdict verdict, final Verdict other) {
        return nonNull(verdict) && nonNull(other) && !isDeleted(verdict) && !isDeleted(other)
                && nonNull(verdictTypeId(verdict)) && Objects.equals(verdictTypeId(verdict), verdictTypeId(other));
    }

    private static boolean isDeleted(final Verdict verdict) {
        return Boolean.TRUE.equals(verdict.getIsDeleted());
    }

    private static UUID verdictTypeId(final Verdict verdict) {
        return ofNullable(verdict.getVerdictType()).map(VerdictType::getId).orElse(null);
    }
}
