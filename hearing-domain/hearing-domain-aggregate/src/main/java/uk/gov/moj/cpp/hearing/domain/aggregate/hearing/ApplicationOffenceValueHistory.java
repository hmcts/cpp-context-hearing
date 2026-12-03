package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.emptyMap;
import static java.util.Collections.emptySet;
import static java.util.Optional.ofNullable;

import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * For each STAT DEC or REOPEN application offence: the plea, verdict and conviction date it was cloned with,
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

    private static final long serialVersionUID = 2L;

    // application id -> offence id -> values
    private final Map<UUID, Map<UUID, ApplicationOffenceValues>> cloned = new HashMap<>();
    private final Map<UUID, Map<UUID, ApplicationOffenceValues>> entered = new HashMap<>();
    // application id -> offences whose conviction date was added or removed at this hearing
    private final Map<UUID, Set<UUID>> convictionDateEntered = new HashMap<>();

    public void recordArrival(final UUID applicationId, final UUID offenceId, final ApplicationOffenceValues values) {
        cloned.computeIfAbsent(applicationId, id -> new HashMap<>()).putIfAbsent(offenceId, values);
        entered.computeIfAbsent(applicationId, id -> new HashMap<>()).putIfAbsent(offenceId, values);
    }

    /**
     * Applies an adviser's change to the entered values of the offence, in every application holding it.
     */
    public void recordEntered(final UUID offenceId, final UnaryOperator<ApplicationOffenceValues> change) {
        entered.values().forEach(offences -> offences.computeIfPresent(offenceId, (id, values) -> change.apply(values)));
    }

    /**
     * A conviction date added or removed at this hearing, in every application holding the offence.
     */
    public void recordEnteredConvictionDate(final UUID offenceId, final LocalDate convictionDate) {
        entered.forEach((applicationId, offences) -> {
            if (offences.containsKey(offenceId)) {
                offences.put(offenceId, offences.get(offenceId).withConvictionDate(convictionDate));
                convictionDateEntered.computeIfAbsent(applicationId, id -> new HashSet<>()).add(offenceId);
            }
        });
    }

    public boolean isConvictionDateEntered(final UUID applicationId, final UUID offenceId) {
        return convictionDateEntered.getOrDefault(applicationId, emptySet()).contains(offenceId);
    }

    public void resetEnteredToCloned(final UUID applicationId, final UUID offenceId) {
        cloned(applicationId, offenceId).ifPresent(values -> entered.computeIfAbsent(applicationId, id -> new HashMap<>()).put(offenceId, values));
        convictionDateEntered.getOrDefault(applicationId, emptySet()).remove(offenceId);
    }

    public Optional<ApplicationOffenceValues> cloned(final UUID applicationId, final UUID offenceId) {
        return ofNullable(cloned.getOrDefault(applicationId, emptyMap()).get(offenceId));
    }

    public Optional<ApplicationOffenceValues> entered(final UUID applicationId, final UUID offenceId) {
        return ofNullable(entered.getOrDefault(applicationId, emptyMap()).get(offenceId));
    }

    public void reset() {
        cloned.clear();
        entered.clear();
        convictionDateEntered.clear();
    }
}
