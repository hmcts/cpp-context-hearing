package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.emptyList;
import static java.util.Objects.nonNull;
import static java.util.Optional.ofNullable;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.clonedValuesOnStatDecApplication;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.hasSameValue;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.PleaVerdictUtil.isGuiltyVerdict;
import static uk.gov.moj.cpp.hearing.domain.event.ConvictionDateAdded.convictionDateAdded;
import static uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved.convictionDateRemoved;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues;
import uk.gov.moj.cpp.hearing.domain.event.InheritedVerdictAdded;
import uk.gov.moj.cpp.hearing.domain.event.VerdictUpsert;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@SuppressWarnings("squid:S00112")
public class VerdictDelegate implements Serializable {

    private static final long serialVersionUID = 2L;

    private final HearingAggregateMomento momento;

    public VerdictDelegate(final HearingAggregateMomento momento) {
        this.momento = momento;
    }

    public void handleVerdictUpsert(final VerdictUpsert verdictUpsert) {
        final Verdict verdict = verdictUpsert.getVerdict();
        recordEnteredVerdict(verdict);
        if (nonNull(verdict)) {
            ofNullable(verdict.getOffenceId()).ifPresent(offId -> {
                if (nonNull(verdict.getIsDeleted()) && verdict.getIsDeleted()) {
                    this.momento.getVerdicts().put(offId, null);
                } else {
                    this.momento.getVerdicts().put(offId, verdict);
                }
                ofNullable(this.momento.getHearing().getCourtApplications()).map(Collection::stream).orElseGet(Stream::empty)
                        .flatMap(ca -> ofNullable(ca.getCourtApplicationCases()).map(Collection::stream).orElseGet(Stream::empty))
                        .flatMap(c -> ofNullable(c.getOffences()).map(Collection::stream).orElseGet(Stream::empty))
                        .filter(o -> o.getId().equals(offId))
                        .forEach(this::setVerdictOnTheOffence);

                ofNullable(this.momento.getHearing().getCourtApplications()).map(Collection::stream).orElseGet(Stream::empty)
                        .map(CourtApplication::getCourtOrder)
                        .filter(Objects::nonNull)
                        .flatMap(o -> o.getCourtOrderOffences().stream())
                        .map(CourtOrderOffence::getOffence)
                        .filter(o -> o.getId().equals(offId))
                        .forEach(this::setVerdictOnTheOffence);
            });
            ofNullable(verdict.getApplicationId()).ifPresent(appId -> {
                if (nonNull(verdict.getIsDeleted()) && verdict.getIsDeleted()) {
                    this.momento.getVerdicts().put(appId, null);
                } else {
                    this.momento.getVerdicts().put(appId, verdict);
                }
                ofNullable(this.momento.getHearing().getCourtApplications()).map(Collection::stream).orElseGet(Stream::empty)
                        .filter(app -> app.getId().equals(verdict.getApplicationId()))
                        .forEach(this::setVerdictOnTheApplication);
            });
        }
    }

    private void recordEnteredVerdict(final Verdict verdict) {
        if (nonNull(verdict) && nonNull(verdict.getOffenceId())) {
            final Verdict entered = Boolean.TRUE.equals(verdict.getIsDeleted()) ? null : verdict;
            this.momento.getApplicationOffenceValueHistory().recordEnteredVerdict(verdict.getOffenceId(), entered);
        }
    }

    private void setVerdictOnTheOffence(final Offence offence) {
        Verdict verdict = this.momento.getVerdicts().get(offence.getId());
        if (nonNull(verdict) && nonNull(verdict.getIsDeleted()) && verdict.getIsDeleted()) {
            offence.setVerdict(null);
        } else {
            offence.setVerdict(this.momento.getVerdicts().get(offence.getId()));
        }
    }

    private void setVerdictOnTheApplication(final CourtApplication courtApplication) {
        Verdict verdict = this.momento.getVerdicts().get(courtApplication.getId());
        if (nonNull(verdict) && nonNull(verdict.getIsDeleted()) && verdict.getIsDeleted()) {
            courtApplication.setVerdict(null);
        } else {
            courtApplication.setVerdict(this.momento.getVerdicts().get(courtApplication.getId()));
        }
    }

    public Stream<Object> updateVerdict(final UUID hearingId, final Verdict verdict, final Set<String> guiltyPleaTypes) {
        final List<Object> events = new ArrayList<>();

        verdict.setOriginatingHearingId(hearingId);

        final VerdictUpsert verdictUpsert = VerdictUpsert.verdictUpsert()
                .setHearingId(hearingId)
                .setVerdict(verdict);

        events.add(verdictUpsert);

        if (!hasSameValueAsStatDecClone(verdict)) {
            addOrRemoveConvictionDate(hearingId, verdict, guiltyPleaTypes, events, true);
        }

        return events.stream();
    }

    /**
     * Whether the verdict has the value the offence was cloned with on a STAT DEC application. Such a verdict is still
     * entered at this hearing, but changes no conviction date: the grant clears it with the cloned values (see
     * ApplicationClonedValuesAdjuster).
     */
    private boolean hasSameValueAsStatDecClone(final Verdict verdict) {
        return clonedValuesOnStatDecApplication(this.momento, verdict.getOffenceId())
                .map(cloned -> hasSameValue(cloned.getVerdict(), verdict)).orElse(false);
    }


    public void handleInheritedVerdict(final InheritedVerdictAdded inheritedVerdict) {
        recordEnteredVerdict(inheritedVerdict.getVerdict());
        if (nonNull(inheritedVerdict.getVerdict().getIsDeleted()) && inheritedVerdict.getVerdict().getIsDeleted()) {
            this.momento.getVerdicts().put(inheritedVerdict.getVerdict().getOffenceId(),
                    null);
        } else {
            this.momento.getVerdicts().put(inheritedVerdict.getVerdict().getOffenceId(),
                    inheritedVerdict.getVerdict());
        }
    }

    public Stream<Object> inheritVerdict(final UUID hearingId, final Verdict verdict, final Set<String> guiltyPleaTypes) {
        final List<Object> events = new ArrayList<>();
        events.add(new InheritedVerdictAdded(hearingId, verdict));

        addOrRemoveConvictionDate(hearingId, verdict, guiltyPleaTypes, events, false);

        return events.stream();
    }

    private void addOrRemoveConvictionDate(final UUID hearingId, final Verdict verdict, final Set<String> guiltyPleaTypes, final List<Object> events,
                                           final boolean enteredAtThisHearing) {

        final UUID prosecutionCaseId;
        final UUID courtApplicationId;
        final UUID offenceId = verdict.getOffenceId();

        if (offenceId != null) {
            prosecutionCaseId = ofNullable(this.momento.getHearing().getProsecutionCases()).orElse(emptyList()).stream()
                    .filter(pc -> pc.getDefendants().stream()
                            .flatMap(de -> de.getOffences().stream())
                            .anyMatch(o -> o.getId().equals(offenceId)))
                    .findFirst()
                    .map(ProsecutionCase::getId)
                    .orElse(null);

            courtApplicationId = ofNullable(this.momento.getHearing().getCourtApplications()).orElse(emptyList()).stream()
                    .filter(ca -> ofNullable(ca.getCourtApplicationCases()).orElse(emptyList()).stream()
                            .flatMap(cac -> ofNullable(cac.getOffences()).map(Collection::stream).orElseGet(Stream::empty))
                            .anyMatch(o -> o.getId().equals(offenceId)) ||
                            (ca.getCourtOrder() != null &&
                                    ca.getCourtOrder().getCourtOrderOffences().stream().anyMatch(co -> co.getOffence().getId().equals(offenceId)))
                    )
                    .findFirst()
                    .map(CourtApplication::getId)
                    .orElse(null);

        } else {
            prosecutionCaseId = null;
            courtApplicationId = verdict.getApplicationId();
        }
        if (prosecutionCaseId != null || courtApplicationId != null) {

            final Plea existingOffencePlea = momento.getPleas().get(ofNullable(offenceId).orElse(courtApplicationId));
            final boolean convictionDateAlreadySetForOffence = momento.getConvictionDates().containsKey(ofNullable(offenceId).orElse(courtApplicationId));
            final boolean guiltyPleaForOffenceAlreadySet = nonNull(existingOffencePlea) && guiltyPleaTypes.contains(existingOffencePlea.getPleaValue());

            if (isGuiltyVerdict(verdict.getVerdictType())) {
                if (!convictionDateAlreadySetForOffence
                        || replacesReopenClonedConvictionDate(enteredAtThisHearing, offenceId, courtApplicationId)) {
                    events.add(convictionDateAdded()
                            .setCaseId(prosecutionCaseId)
                            .setHearingId(hearingId)
                            .setOffenceId(offenceId)
                            .setConvictionDate(verdict.getVerdictDate())
                            .setCourtApplicationId(courtApplicationId));
                }
            } else if (!guiltyPleaForOffenceAlreadySet && convictionDateAlreadySetForOffence) {
                events.add(convictionDateRemoved()
                        .setCaseId(prosecutionCaseId)
                        .setHearingId(hearingId)
                        .setOffenceId(offenceId)
                        .setCourtApplicationId(courtApplicationId));
            }
        }
    }

    /**
     * A conviction date cloned onto a REOPEN application offence from an earlier hearing is replaced by a
     * guilty verdict entered at this hearing. Cloned means the offence arrived with it: it was recorded on arrival
     * and no conviction date has been added or removed at this hearing since. Not applied to a verdict passed on
     * from an associated hearing.
     */
    private boolean replacesReopenClonedConvictionDate(final boolean enteredAtThisHearing, final UUID offenceId, final UUID courtApplicationId) {
        return enteredAtThisHearing && ofNullable(this.momento.getHearing().getCourtApplications()).orElse(emptyList()).stream()
                .filter(ca -> ca.getId().equals(courtApplicationId))
                .filter(ApplicationClonedValues::isReopenApplication)
                .anyMatch(ca -> momento.getApplicationOffenceValueHistory().isConvictionDateAsCloned(ca.getId(), offenceId));
    }
}
