package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.emptyList;
import static java.util.Comparator.nullsFirst;
import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.Optional.ofNullable;
import static java.util.UUID.fromString;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toSet;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.applicationTypeCode;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.isCloned;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.isReopenApplication;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.ApplicationClonedValues.isStatDecApplication;
import static uk.gov.moj.cpp.hearing.domain.event.result.AdjustedApplicationOffence.CONVICTION_DATE;
import static uk.gov.moj.cpp.hearing.domain.event.result.AdjustedApplicationOffence.PLEA;
import static uk.gov.moj.cpp.hearing.domain.event.result.AdjustedApplicationOffence.VERDICT;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCase;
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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Clears (granted) or restores (not granted) the plea, verdict and conviction date cloned onto a
 * STAT DEC application's offences from an earlier hearing. For a REOPEN application, whatever the result, clears the
 * cloned verdict and conviction date of an offence given a new plea, but no new verdict, at this hearing. The value each
 * offence should hold is computed from its {@link ApplicationOffenceValueHistory}, and where that differs from
 * what the hearing holds now, an {@link ApplicationClonedValuesAdjusted} records the change; applying it changes
 * aggregate and view-store state.
 */
class ApplicationClonedValuesAdjuster {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApplicationClonedValuesAdjuster.class);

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
     * Records the values a STAT DEC or REOPEN application's offences arrive with, as cloned and as entered. An offence
     * already recorded keeps its values. For REOPEN the record tells a cloned offence and conviction date from ones
     * set at this hearing.
     */
    static void recordArrival(final ApplicationOffenceValueHistory history, final CourtApplication courtApplication) {
        if (isStatDecApplication(courtApplication) || isReopenApplication(courtApplication)) {
            applicationOffences(courtApplication)
                    .forEach(offence -> history.recordArrival(courtApplication.getId(), offence.getId(), ApplicationOffenceValues.of(offence)));
        }
    }

    /**
     * At share: replaces the shared hearing's STAT DEC and REOPEN applications with copies carrying the adjusted values
     * and returns one event per application whose values change.
     */
    List<ApplicationClonedValuesAdjusted> adjust(final UUID hearingId, final LocalDate hearingDay, final ZonedDateTime sharedTime,
                                                 final Hearing sharedHearing, final List<SharedResultsCommandResultLineV2> resultLines) {
        if (isNull(sharedHearing.getCourtApplications())) {
            return emptyList();
        }

        final Set<UUID> caseOffenceIds = caseOffenceIds(sharedHearing);
        final List<ApplicationClonedValuesAdjusted> events = new ArrayList<>();
        sharedHearing.setCourtApplications(sharedHearing.getCourtApplications().stream()
                .map(courtApplication -> {
                    final Optional<ApplicationResult> result;
                    if (isStatDecApplication(courtApplication)) {
                        result = decidingResult(courtApplication.getId(), hearingDay, resultLines);
                    } else if (isReopenApplication(courtApplication)) {
                        result = reopenResult(courtApplication.getId(), hearingDay, resultLines);
                    } else {
                        return courtApplication;
                    }
                    return result
                            .map(decidingResult -> {
                                final Adjusted adjusted = adjust(hearingId, hearingDay, sharedTime, courtApplication, decidingResult, caseOffenceIds);
                                adjusted.event.ifPresent(events::add);
                                return adjusted.courtApplication;
                            })
                            .orElse(courtApplication);
                })
                .collect(toList()));
        return events;
    }

    /**
     * When hearing-extended replaces a STAT DEC application the hearing has already shared, its offences arrive
     * with the cloned values again: re-applies the adjusted values from the latest shared outcome.
     */
    Optional<ApplicationClonedValuesAdjusted> reapply(final UUID hearingId, final UUID applicationId, final ZonedDateTime adjustedTime) {
        final Hearing hearing = momento.getHearing();
        if (isNull(hearing)) {
            return Optional.empty();
        }
        return ofNullable(hearing.getCourtApplications()).map(Collection::stream).orElseGet(Stream::empty)
                .filter(courtApplication -> courtApplication.getId().equals(applicationId))
                .filter(courtApplication -> isStatDecApplication(courtApplication) || isReopenApplication(courtApplication))
                .findFirst()
                .flatMap(courtApplication -> (isReopenApplication(courtApplication)
                        ? reopenResultOnOtherDays(applicationId, null)
                        : decidingResultOnOtherDays(applicationId, null))
                        .flatMap(decidingResult -> adjust(hearingId, decidingResult.hearingDay, adjustedTime, courtApplication,
                                decidingResult, caseOffenceIds(hearing)).event));
    }

    private Adjusted adjust(final UUID hearingId, final LocalDate hearingDay, final ZonedDateTime sharedTime, final CourtApplication courtApplication,
                            final ApplicationResult decidingResult, final Set<UUID> caseOffenceIds) {
        final List<AdjustedApplicationOffence> adjustedOffences = new ArrayList<>();

        final List<CourtApplicationCase> courtApplicationCases = ofNullable(courtApplication.getCourtApplicationCases()).orElse(emptyList()).stream()
                .map(courtApplicationCase -> CourtApplicationCase.courtApplicationCase()
                        .withValuesFrom(courtApplicationCase)
                        .withOffences(ofNullable(courtApplicationCase.getOffences()).map(offences -> offences.stream()
                                .map(offence -> {
                                    if (caseOffenceIds.contains(offence.getId())) {
                                        // progression can copy a case offence id onto an application offence: changing it would change the case
                                        LOGGER.warn("Cloned values not adjusted for offence {} of application {} on hearing {}: the id is also a case offence on the hearing",
                                                offence.getId(), courtApplication.getId(), hearingId);
                                        return offence;
                                    }
                                    final ApplicationOffenceValues previous = ApplicationOffenceValues.of(offence);
                                    final ApplicationOffenceValues adjusted = isReopenApplication(courtApplication)
                                            ? reopenAdjustedValues(hearingId, courtApplication, offence.getId(), previous)
                                            : statDecAdjustedValues(hearingId, courtApplication, offence.getId(), previous, decidingResult);
                                    if (adjusted.equals(previous)) {
                                        return offence;
                                    }
                                    adjustedOffences.add(new AdjustedApplicationOffence(offence.getId(), fieldsChanged(previous, adjusted), previous, adjusted));
                                    return Offence.offence()
                                            .withValuesFrom(offence)
                                            .withPlea(adjusted.getPlea())
                                            .withVerdict(adjusted.getVerdict())
                                            .withConvictionDate(adjusted.getConvictionDate())
                                            .build();
                                })
                                .collect(toList())).orElse(null))
                        .build())
                .collect(toList());

        final Optional<ApplicationClonedValuesAdjusted> event = adjustedOffences.isEmpty() ? Optional.empty() : Optional.of(ApplicationClonedValuesAdjusted.builder()
                .withHearingId(hearingId)
                .withHearingDay(hearingDay)
                .withSharedTime(sharedTime)
                .withApplicationId(courtApplication.getId())
                .withApplicationTypeCode(applicationTypeCode(courtApplication))
                .withAdjustment(decidingResult.isGranted() || isReopenApplication(courtApplication) ? Adjustment.CLEARED : Adjustment.RESTORED)
                .withResultDefinitionId(decidingResult.resultDefinitionId)
                .withOffences(adjustedOffences)
                .build());

        return new Adjusted(CourtApplication.courtApplication()
                .withValuesFrom(courtApplication)
                .withCourtApplicationCases(courtApplicationCases)
                .build(), event);
    }

    /**
     * Granted: the entered values without the cloned plea and verdict (from another hearing), and without a conviction
     * date not added or removed at this hearing. Not granted: the cloned values. An application first seen at this
     * share has no history yet: it arrived with the values it holds now ({@code previous}).
     */
    private ApplicationOffenceValues statDecAdjustedValues(final UUID hearingId, final CourtApplication courtApplication, final UUID offenceId,
                                                           final ApplicationOffenceValues previous, final ApplicationResult decidingResult) {
        final ApplicationOffenceValueHistory history = momento.getApplicationOffenceValueHistory();
        if (!decidingResult.isGranted()) {
            return history.cloned(courtApplication.getId(), offenceId).orElse(previous);
        }
        final ApplicationOffenceValues entered = history.entered(courtApplication.getId(), offenceId).orElse(previous);
        return new ApplicationOffenceValues(
                isCloned(entered.getPlea(), hearingId) ? null : entered.getPlea(),
                isCloned(entered.getVerdict(), hearingId) ? null : entered.getVerdict(),
                history.isConvictionDateEntered(courtApplication.getId(), offenceId) ? entered.getConvictionDate() : null);
    }

    /**
     * REOPEN, new plea only: an offence the application arrived with, given a plea at this hearing but no verdict,
     * loses the cloned verdict, and the conviction date unless it was added or removed at this hearing (a guilty plea
     * sets it to the plea date). Otherwise the result never changes the values. Read from the entered values, not
     * {@code previous}, so a re-delivery of the cloned values after the share is cleared again.
     */
    private ApplicationOffenceValues reopenAdjustedValues(final UUID hearingId, final CourtApplication courtApplication, final UUID offenceId,
                                                          final ApplicationOffenceValues previous) {
        final ApplicationOffenceValueHistory history = momento.getApplicationOffenceValueHistory();
        if (history.cloned(courtApplication.getId(), offenceId).isEmpty()) {
            return previous;
        }
        final ApplicationOffenceValues entered = history.entered(courtApplication.getId(), offenceId).orElse(previous);
        final boolean newPleaOnly = nonNull(entered.getPlea()) && !isCloned(entered.getPlea(), hearingId)
                && (isNull(entered.getVerdict()) || isCloned(entered.getVerdict(), hearingId));
        if (!newPleaOnly) {
            return previous;
        }
        return new ApplicationOffenceValues(entered.getPlea(), null,
                history.isConvictionDateEntered(courtApplication.getId(), offenceId) ? entered.getConvictionDate() : null);
    }

    private static List<String> fieldsChanged(final ApplicationOffenceValues previous, final ApplicationOffenceValues adjusted) {
        final List<String> fieldsChanged = new ArrayList<>();
        if (!Objects.equals(previous.getPlea(), adjusted.getPlea())) {
            fieldsChanged.add(PLEA);
        }
        if (!Objects.equals(previous.getVerdict(), adjusted.getVerdict())) {
            fieldsChanged.add(VERDICT);
        }
        if (!Objects.equals(previous.getConvictionDate(), adjusted.getConvictionDate())) {
            fieldsChanged.add(CONVICTION_DATE);
        }
        return fieldsChanged;
    }

    /**
     * The latest non-deleted application-level result that grants or refuses: from the lines being shared, otherwise
     * from the most recent other hearing day's saved results. G and/or STDEC grant,
     * RFSD/DISM/WDRN do not; any other result leaves the values alone.
     */
    private Optional<ApplicationResult> decidingResult(final UUID applicationId, final LocalDate hearingDay, final List<SharedResultsCommandResultLineV2> resultLines) {
        final Optional<ApplicationResult> sharedNow = latest(resultLines.stream()
                .filter(line -> applicationId.equals(line.getApplicationId()) && isNull(line.getOffenceId()) && !line.getIsDeleted())
                .map(line -> new ApplicationResult(line.getResultDefinitionId(), line.getAmendmentDate(), hearingDay)));
        return sharedNow.isPresent() ? sharedNow : decidingResultOnOtherDays(applicationId, hearingDay);
    }

    /**
     * REOPEN: the latest non-deleted result on the application or one of its offences, from the lines being shared,
     * otherwise from the most recent other hearing day's saved results. The new-plea-only rule does not depend on which
     * result; it only needs the application to have been resulted, so a sentence-only share or a later day of a
     * multi-day hearing still applies it.
     */
    private Optional<ApplicationResult> reopenResult(final UUID applicationId, final LocalDate hearingDay,
                                                     final List<SharedResultsCommandResultLineV2> resultLines) {
        final Optional<ApplicationResult> sharedNow = latestOfAny(resultLines.stream()
                .filter(line -> applicationId.equals(line.getApplicationId()) && !line.getIsDeleted())
                .map(line -> new ApplicationResult(line.getResultDefinitionId(), line.getAmendmentDate(), hearingDay)));
        return sharedNow.isPresent() ? sharedNow : reopenResultOnOtherDays(applicationId, hearingDay);
    }

    private Optional<ApplicationResult> reopenResultOnOtherDays(final UUID applicationId, final LocalDate hearingDay) {
        return momento.getMultiDaySavedTargets().entrySet().stream()
                .filter(day -> !day.getKey().equals(hearingDay))
                .sorted(Map.Entry.<LocalDate, Map<UUID, Target2>>comparingByKey().reversed())
                .map(day -> latestOfAny(savedResults(applicationId, day.getKey(), day.getValue(), false)))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private Optional<ApplicationResult> decidingResultOnOtherDays(final UUID applicationId, final LocalDate hearingDay) {
        return momento.getMultiDaySavedTargets().entrySet().stream()
                .filter(day -> !day.getKey().equals(hearingDay))
                .sorted(Map.Entry.<LocalDate, Map<UUID, Target2>>comparingByKey().reversed())
                .map(day -> latest(savedResults(applicationId, day.getKey(), day.getValue(), true)))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private static Stream<ApplicationResult> savedResults(final UUID applicationId, final LocalDate hearingDay, final Map<UUID, Target2> targets,
                                                          final boolean applicationLevelOnly) {
        return targets.values().stream()
                .map(Target2::getResultLines)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(line -> applicationId.equals(line.getApplicationId()) && (!applicationLevelOnly || isNull(line.getOffenceId()))
                        && !Boolean.TRUE.equals(line.getIsDeleted()))
                .map(line -> new ApplicationResult(line.getResultDefinitionId(), line.getAmendmentDate(), hearingDay));
    }

    private static Optional<ApplicationResult> latest(final Stream<ApplicationResult> results) {
        // stable: of equally dated results the last one wins
        return results
                .filter(result -> GRANTED_RESULTS.contains(result.resultDefinitionId) || NOT_GRANTED_RESULTS.contains(result.resultDefinitionId))
                .reduce((earlier, later) -> AMENDMENT_ORDER.compare(later.amendmentDate, earlier.amendmentDate) >= 0 ? later : earlier);
    }

    private static Optional<ApplicationResult> latestOfAny(final Stream<ApplicationResult> results) {
        // stable: of equally dated results the last one wins
        return results.reduce((earlier, later) -> AMENDMENT_ORDER.compare(later.amendmentDate, earlier.amendmentDate) >= 0 ? later : earlier);
    }

    private static Set<UUID> caseOffenceIds(final Hearing hearing) {
        return ofNullable(hearing.getProsecutionCases()).map(Collection::stream).orElseGet(Stream::empty)
                .map(ProsecutionCase::getDefendants)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .flatMap(defendant -> ofNullable(defendant.getOffences()).map(Collection::stream).orElseGet(Stream::empty))
                .map(Offence::getId)
                .collect(toSet());
    }

    static Stream<Offence> applicationOffences(final CourtApplication courtApplication) {
        return ofNullable(courtApplication.getCourtApplicationCases()).map(Collection::stream).orElseGet(Stream::empty)
                .flatMap(courtApplicationCase -> ofNullable(courtApplicationCase.getOffences()).map(Collection::stream).orElseGet(Stream::empty));
    }

    private static final class Adjusted {
        private final CourtApplication courtApplication;
        private final Optional<ApplicationClonedValuesAdjusted> event;

        private Adjusted(final CourtApplication courtApplication, final Optional<ApplicationClonedValuesAdjusted> event) {
            this.courtApplication = courtApplication;
            this.event = event;
        }
    }

    private static final class ApplicationResult {
        private final UUID resultDefinitionId;
        private final ZonedDateTime amendmentDate;
        private final LocalDate hearingDay;

        private ApplicationResult(final UUID resultDefinitionId, final ZonedDateTime amendmentDate, final LocalDate hearingDay) {
            this.resultDefinitionId = resultDefinitionId;
            this.amendmentDate = amendmentDate;
            this.hearingDay = hearingDay;
        }

        private boolean isGranted() {
            return GRANTED_RESULTS.contains(resultDefinitionId);
        }
    }
}
