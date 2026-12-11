package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.emptyMap;
import static java.util.Optional.ofNullable;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.applicationOffences;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.isReopenApplication;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.isStatDecApplication;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * For each STAT DEC or REOPEN application offence: the plea, indicated plea, verdict and conviction date it was cloned with,
 * and the values the adviser has entered since. The value a share clears to or restores to is computed
 * from these, never from the current values, which the system's own adjustments change.
 * <ul>
 *   <li>cloned: recorded once, when the application first arrives; never overwritten.</li>
 *   <li>entered: starts as the cloned values, then changes only with adviser-driven events, each changing only
 *   its own field; a restore resets it to the cloned values (a refusal discards values entered at the hearing).</li>
 *   <li>conviction date entered: whether a conviction date was added or removed at this hearing since the offence
 *   arrived. A conviction date has no originating hearing, so this, not its value, says it was not cloned: a guilty
 *   plea on the day the case was concluded sets the same date as the cloned one.</li>
 * </ul>
 * State only: deciding what to do with it is {@link ApplicationClonedValuesAdjuster}'s job.
 */
@SuppressWarnings({"squid:S2384", "PMD.BeanMembersShouldSerialize"})
public class ApplicationOffenceValueHistory implements Serializable {

    private static final long serialVersionUID = 4L;

    // application id -> offence id -> record
    private final Map<UUID, Map<UUID, OffenceRecord>> records = new HashMap<>();

    /**
     * Records the values a STAT DEC or REOPEN application's offences arrive with: for STAT DEC so a share can clear
     * or restore them, for REOPEN so a guilty verdict can tell a cloned conviction date. An offence already recorded
     * keeps its values; other application types are ignored.
     */
    public void recordArrival(final CourtApplication courtApplication) {
        if (isStatDecApplication(courtApplication) || isReopenApplication(courtApplication)) {
            applicationOffences(courtApplication)
                    .forEach(offence -> recordArrival(courtApplication.getId(), offence.getId(), ApplicationOffenceValues.of(offence)));
        }
    }

    public void recordArrival(final UUID applicationId, final UUID offenceId, final ApplicationOffenceValues values) {
        records.computeIfAbsent(applicationId, id -> new HashMap<>()).putIfAbsent(offenceId, new OffenceRecord(values));
    }

    /**
     * The adviser's plea, in every application holding the offence.
     */
    public void recordEnteredPlea(final UUID offenceId, final Plea plea) {
        forEachRecordOf(offenceId, offenceRecord -> offenceRecord.entered = offenceRecord.entered.withPlea(plea));
    }

    /**
     * The adviser's indicated plea ({@code null} when a plea is entered without one), in every application holding the offence.
     */
    public void recordEnteredIndicatedPlea(final UUID offenceId, final IndicatedPlea indicatedPlea) {
        forEachRecordOf(offenceId, offenceRecord -> offenceRecord.entered = offenceRecord.entered.withIndicatedPlea(indicatedPlea));
    }

    /**
     * The adviser's verdict ({@code null} when deleted), in every application holding the offence.
     */
    public void recordEnteredVerdict(final UUID offenceId, final Verdict verdict) {
        forEachRecordOf(offenceId, offenceRecord -> offenceRecord.entered = offenceRecord.entered.withVerdict(verdict));
    }

    /**
     * A conviction date added or removed at this hearing, in every application holding the offence.
     */
    public void recordEnteredConvictionDate(final UUID offenceId, final LocalDate convictionDate) {
        forEachRecordOf(offenceId, offenceRecord -> {
            offenceRecord.entered = offenceRecord.entered.withConvictionDate(convictionDate);
            offenceRecord.convictionDateEntered = true;
        });
    }

    public boolean isConvictionDateEntered(final UUID applicationId, final UUID offenceId) {
        return findRecord(applicationId, offenceId).map(offenceRecord -> offenceRecord.convictionDateEntered).orElse(false);
    }

    /**
     * The offence arrived on the application and its conviction date is still the one it arrived with: none has been
     * added or removed at this hearing since.
     */
    public boolean isConvictionDateAsCloned(final UUID applicationId, final UUID offenceId) {
        return findRecord(applicationId, offenceId).map(offenceRecord -> !offenceRecord.convictionDateEntered).orElse(false);
    }

    public void resetEnteredToCloned(final UUID applicationId, final UUID offenceId) {
        findRecord(applicationId, offenceId).ifPresent(OffenceRecord::resetToCloned);
    }

    public Optional<ApplicationOffenceValues> cloned(final UUID applicationId, final UUID offenceId) {
        return findRecord(applicationId, offenceId).map(offenceRecord -> offenceRecord.cloned);
    }

    public Optional<ApplicationOffenceValues> entered(final UUID applicationId, final UUID offenceId) {
        return findRecord(applicationId, offenceId).map(offenceRecord -> offenceRecord.entered);
    }

    public void reset() {
        records.clear();
    }

    private Optional<OffenceRecord> findRecord(final UUID applicationId, final UUID offenceId) {
        return ofNullable(records.getOrDefault(applicationId, emptyMap()).get(offenceId));
    }

    private void forEachRecordOf(final UUID offenceId, final Consumer<OffenceRecord> change) {
        records.values().forEach(offences -> ofNullable(offences.get(offenceId)).ifPresent(change));
    }

    private static final class OffenceRecord implements Serializable {

        private static final long serialVersionUID = 1L;

        private final ApplicationOffenceValues cloned;
        private ApplicationOffenceValues entered;
        private boolean convictionDateEntered;

        private OffenceRecord(final ApplicationOffenceValues cloned) {
            this.cloned = cloned;
            this.entered = cloned;
        }

        private void resetToCloned() {
            entered = cloned;
            convictionDateEntered = false;
        }
    }
}
