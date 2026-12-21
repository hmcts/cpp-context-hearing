package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.emptyList;
import static java.util.Comparator.nullsFirst;
import static java.util.Objects.isNull;
import static java.util.Optional.ofNullable;
import static java.util.UUID.fromString;
import static java.util.stream.Collectors.toList;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.applicationTypeCode;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.hasSameValue;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.isStatDecApplication;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Target2;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.event.result.AdjustedApplicationOffence;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationClonedValuesAdjusted;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationClonedValuesAdjusted.Adjustment;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Clears (granted) or restores (not granted) the plea, indicated plea, verdict and conviction date cloned onto a
 * STAT DEC application's offences from an earlier hearing. The value each
 * offence should hold is computed from its {@link ApplicationOffenceValueHistory}, and where that differs from
 * what the hearing holds now, an {@link ApplicationClonedValuesAdjusted} records the change; applying it changes
 * aggregate and view-store state.
 */
class ApplicationClonedValuesAdjuster {

    private static final UUID G = fromString("2b3f7c20-8fc1-4fad-9076-df196c24b27e");
    private static final UUID STDEC = fromString("e2f6e11b-c3a2-4e76-8d29-fbede4174988");
    private static final UUID RFSD = fromString("d3902789-4cc8-4753-a15f-7e26dd39f6ae");
    private static final UUID DISM = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");
    private static final UUID WDRN = fromString("eb2e4c4f-b738-4a4d-9cce-0572cecb7cb8");

    private static final Set<UUID> GRANTED_RESULTS = Set.of(G, STDEC);
    private static final Set<UUID> NOT_GRANTED_RESULTS = Set.of(RFSD, DISM, WDRN);
    private static final Comparator<ZonedDateTime> AMENDMENT_ORDER = nullsFirst(Comparator.<ZonedDateTime>naturalOrder());

    private final HearingAggregateMomento momento;

    ApplicationClonedValuesAdjuster(final HearingAggregateMomento momento) {
        this.momento = momento;
    }

    /**
     * At share: replaces the shared hearing's STAT DEC applications with copies carrying the adjusted values and
     * returns one event per application whose values change.
     */
    List<ApplicationClonedValuesAdjusted> adjust(final UUID hearingId, final LocalDate hearingDay, final Hearing sharedHearing,
                                                 final List<SharedResultsCommandResultLineV2> resultLines) {
        if (isNull(sharedHearing.getCourtApplications())) {
            return emptyList();
        }

        final List<ApplicationClonedValuesAdjusted> events = new ArrayList<>();
        sharedHearing.setCourtApplications(sharedHearing.getCourtApplications().stream()
                .map(courtApplication -> isStatDecApplication(courtApplication)
                        ? latestAdjustingResult(courtApplication.getId(), hearingDay, resultLines)
                                .map(adjustingResult -> adjustApplication(hearingId, hearingDay, courtApplication, adjustingResult, events))
                                .orElse(courtApplication)
                        : courtApplication)
                .collect(toList()));
        return events;
    }

    /**
     * When hearing-extended replaces a STAT DEC application the hearing has already shared, its offences arrive
     * with the cloned values again: re-applies the adjusted values from the latest shared outcome.
     */
    Optional<ApplicationClonedValuesAdjusted> reapply(final UUID hearingId, final UUID applicationId) {
        final Hearing hearing = momento.getHearing();
        if (isNull(hearing)) {
            return Optional.empty();
        }
        final List<ApplicationClonedValuesAdjusted> events = new ArrayList<>();
        ofNullable(hearing.getCourtApplications()).map(Collection::stream).orElseGet(Stream::empty)
                .filter(courtApplication -> courtApplication.getId().equals(applicationId))
                .filter(courtApplication -> isStatDecApplication(courtApplication))
                .findFirst()
                .ifPresent(courtApplication -> latestAdjustingResultOnOtherDays(applicationId, null)
                        .ifPresent(adjustingResult -> adjustApplication(hearingId, adjustingResult.hearingDay(), courtApplication, adjustingResult, events)));
        return events.stream().findFirst();
    }

    /**
     * The application with its offences' adjusted values, adding the event that records the change to {@code events};
     * the application itself, and no event, when no offence changes.
     */
    private CourtApplication adjustApplication(final UUID hearingId, final LocalDate hearingDay, final CourtApplication courtApplication,
                                               final ApplicationResult adjustingResult, final List<ApplicationClonedValuesAdjusted> events) {
        final List<AdjustedApplicationOffence> adjustedOffences = new ArrayList<>();

        final List<CourtApplicationCase> courtApplicationCases = ofNullable(courtApplication.getCourtApplicationCases()).orElse(emptyList()).stream()
                .map(courtApplicationCase -> CourtApplicationCase.courtApplicationCase()
                        .withValuesFrom(courtApplicationCase)
                        .withOffences(ofNullable(courtApplicationCase.getOffences()).map(offences -> offences.stream()
                                .map(offence -> adjustOffence(courtApplication.getId(), offence, adjustingResult, adjustedOffences))
                                .collect(toList())).orElse(null))
                        .build())
                .collect(toList());

        if (adjustedOffences.isEmpty()) {
            return courtApplication;
        }

        events.add(ApplicationClonedValuesAdjusted.builder()
                .withHearingId(hearingId)
                .withHearingDay(hearingDay)
                .withApplicationId(courtApplication.getId())
                .withApplicationTypeCode(applicationTypeCode(courtApplication))
                .withAdjustment(adjustingResult.isGranted() ? Adjustment.CLEARED : Adjustment.RESTORED)
                .withResultDefinitionId(adjustingResult.resultDefinitionId())
                .withOffences(adjustedOffences)
                .build());

        return CourtApplication.courtApplication()
                .withValuesFrom(courtApplication)
                .withCourtApplicationCases(courtApplicationCases)
                .build();
    }

    /**
     * The offence with its adjusted plea, indicated plea, verdict and conviction date, recording the change in {@code adjustedOffences};
     * the offence unchanged when nothing changes.
     */
    private Offence adjustOffence(final UUID applicationId, final Offence offence,
                                  final ApplicationResult adjustingResult, final List<AdjustedApplicationOffence> adjustedOffences) {
        final ApplicationOffenceValues previous = ApplicationOffenceValues.of(offence);
        final ApplicationOffenceValues adjusted = adjustedValues(applicationId, offence.getId(), previous, adjustingResult);
        if (adjusted.equals(previous)) {
            return offence;
        }
        adjustedOffences.add(new AdjustedApplicationOffence(offence.getId(), previous, adjusted));
        return Offence.offence()
                .withValuesFrom(offence)
                .withPlea(adjusted.getPlea())
                .withIndicatedPlea(adjusted.getIndicatedPlea())
                .withVerdict(adjusted.getVerdict())
                .withConvictionDate(adjusted.getConvictionDate())
                .build();
    }

    /**
     * Granted: a plea, indicated plea or verdict only where its value differs from the cloned one, and the conviction
     * date only where it was added or removed at this hearing. A value equal to the cloned one is cleared whoever
     * entered it: re-entered at the hearing (the hearing UI re-sends a plea unchanged when anything else on the
     * offence changes) it is not a new value. Not granted: the cloned values. An application first seen at this share
     * has no history yet: it arrived with the values it holds now ({@code previous}).
     */
    private ApplicationOffenceValues adjustedValues(final UUID applicationId, final UUID offenceId,
                                                    final ApplicationOffenceValues previous, final ApplicationResult adjustingResult) {
        final ApplicationOffenceValueHistory history = momento.getApplicationOffenceValueHistory();
        final ApplicationOffenceValues cloned = history.cloned(applicationId, offenceId).orElse(previous);
        if (!adjustingResult.isGranted()) {
            return cloned;
        }
        final ApplicationOffenceValues entered = history.entered(applicationId, offenceId).orElse(previous);
        return new ApplicationOffenceValues(
                hasSameValue(entered.getPlea(), cloned.getPlea()) ? null : entered.getPlea(),
                hasSameValue(entered.getIndicatedPlea(), cloned.getIndicatedPlea()) ? null : entered.getIndicatedPlea(),
                hasSameValue(entered.getVerdict(), cloned.getVerdict()) ? null : entered.getVerdict(),
                history.isConvictionDateEntered(applicationId, offenceId) ? entered.getConvictionDate() : null);
    }

    /**
     * The latest non-deleted application-level result (by amendment date) that grants (G and/or STDEC) or does not
     * (RFSD, DISM, WDRN), so an amended result replaces the earlier one: from the lines being shared, otherwise from
     * the most recent other hearing day's saved results. Any other result leaves the values alone.
     */
    private Optional<ApplicationResult> latestAdjustingResult(final UUID applicationId, final LocalDate hearingDay,
                                                              final List<SharedResultsCommandResultLineV2> resultLines) {
        final Optional<ApplicationResult> sharedNow = latestAdjusting(resultLines.stream()
                .filter(line -> applicationId.equals(line.getApplicationId()) && isNull(line.getOffenceId()) && !line.getIsDeleted())
                .map(line -> new ApplicationResult(line.getResultDefinitionId(), line.getAmendmentDate(), hearingDay)));
        return sharedNow.isPresent() ? sharedNow : latestAdjustingResultOnOtherDays(applicationId, hearingDay);
    }

    /**
     * See {@link #latestAdjustingResult}: from the most recent hearing day other than {@code hearingDay}'s saved results.
     */
    private Optional<ApplicationResult> latestAdjustingResultOnOtherDays(final UUID applicationId, final LocalDate hearingDay) {
        return momento.getMultiDaySavedTargets().entrySet().stream()
                .filter(day -> !day.getKey().equals(hearingDay))
                .sorted(Map.Entry.<LocalDate, Map<UUID, Target2>>comparingByKey().reversed())
                .map(day -> latestAdjusting(savedApplicationResults(applicationId, day.getKey(), day.getValue())))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private static Stream<ApplicationResult> savedApplicationResults(final UUID applicationId, final LocalDate hearingDay, final Map<UUID, Target2> targets) {
        return targets.values().stream()
                .map(Target2::getResultLines)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(line -> applicationId.equals(line.getApplicationId()) && isNull(line.getOffenceId()) && !Boolean.TRUE.equals(line.getIsDeleted()))
                .map(line -> new ApplicationResult(line.getResultDefinitionId(), line.getAmendmentDate(), hearingDay));
    }

    /**
     * The latest (by amendment date) of the results that grant or don't grant; other results are ignored.
     */
    private static Optional<ApplicationResult> latestAdjusting(final Stream<ApplicationResult> results) {
        // stable: of equally dated results the last one wins (Stream.max would keep the first)
        return results
                .filter(ApplicationResult::isAdjusting)
                .reduce((earlier, later) -> AMENDMENT_ORDER.compare(later.amendmentDate(), earlier.amendmentDate()) >= 0 ? later : earlier);
    }

    private record ApplicationResult(UUID resultDefinitionId, ZonedDateTime amendmentDate, LocalDate hearingDay) {

        private boolean isGranted() {
            return GRANTED_RESULTS.contains(resultDefinitionId);
        }

        private boolean isAdjusting() {
            return isGranted() || NOT_GRANTED_RESULTS.contains(resultDefinitionId);
        }
    }
}
