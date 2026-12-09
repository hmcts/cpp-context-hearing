package uk.gov.moj.cpp.hearing.command.handler;

import static java.util.Objects.nonNull;
import static java.util.UUID.fromString;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;
import static uk.gov.justice.services.core.annotation.Component.COMMAND_HANDLER;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Target;
import uk.gov.justice.core.courts.YouthCourt;
import uk.gov.justice.services.common.util.Clock;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.eventsourcing.source.core.EventStream;
import uk.gov.justice.services.eventsourcing.source.core.exception.EventStreamException;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.command.handler.service.ReferenceDataService;
import uk.gov.moj.cpp.hearing.command.result.DeleteDraftResultV2Command;
import uk.gov.moj.cpp.hearing.command.result.SaveDraftResultV2Command;
import uk.gov.moj.cpp.hearing.command.result.SaveMultipleDaysResultsCommand;
import uk.gov.moj.cpp.hearing.command.result.SaveMultipleResultsCommand;
import uk.gov.moj.cpp.hearing.command.result.ShareDaysResultsCommand;
import uk.gov.moj.cpp.hearing.command.result.ShareResultsCommand;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.command.result.UpdateDaysResultLinesStatusCommand;
import uk.gov.moj.cpp.hearing.command.result.UpdateResultLinesStatusCommand;
import uk.gov.moj.cpp.hearing.command.handler.service.validation.ResultsValidator;
import uk.gov.moj.cpp.hearing.command.handler.service.validation.SessionAvailabilityValidator;
import uk.gov.moj.cpp.hearing.command.handler.service.validation.ValidationRequestMapper;
import uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationResponse;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationErrors;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationIssue;
import uk.gov.moj.cpp.hearing.domain.aggregate.ApplicationAggregate;
import uk.gov.moj.cpp.hearing.domain.aggregate.HearingAggregate;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsValidationFailed;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.inject.Inject;
import javax.json.JsonObject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ServiceComponent(COMMAND_HANDLER)
public class ShareResultsCommandHandler extends AbstractCommandHandler {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(ShareResultsCommandHandler.class.getName());

    /**
     * Canonical wire format for the validation-failed event timestamp: always UTC, always seconds precision.
     * Prevents OffsetDateTime.toString() from dropping ":00" seconds, which would make the persisted/published
     * timestamp vary in shape and break exact-string matching by downstream consumers of the public event.
     */
    private static final DateTimeFormatter VALIDATION_TIMESTAMP_FORMAT = DateTimeFormatter.ISO_INSTANT;

    @Inject
    private Clock clock;

    @Inject
    private ReferenceDataService referenceDataService;

    @Inject
    private ResultsValidator resultsValidationClient;

    @Inject
    private ValidationRequestMapper validationRequestMapper;

    @Inject
    private SessionAvailabilityValidator sessionAvailabilityValidator;

    @Inject
    private WeekCommencingBookingValidator weekCommencingBookingValidator;


    @Handles("hearing.command.save-draft-result")
    public void saveDraftResult(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.save-draft-result command received {}", envelope.toObfuscatedDebugString());
        }
        final Optional<String> userId = envelope.metadata().userId();
        final Target target = convertToObject(envelope, Target.class);
        if (target != null && userId.isPresent()) {
            aggregate(HearingAggregate.class, target.getHearingId(), envelope,
                    aggregate -> aggregate.saveDraftResults(fromString(userId.get()), target));
        }
    }

    @Handles("hearing.command.save-draft-result-v2")
    public void saveDraftResultV2(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.save-draft-result-v2 command received {}", envelope.toObfuscatedDebugString());
        }
        final Optional<String> userId = envelope.metadata().userId();
        final SaveDraftResultV2Command saveDraftResultV2 = convertToObject(envelope, SaveDraftResultV2Command.class);
        final JsonObject draftResult = convertToObject(envelope, JsonObject.class);

        if (draftResult != null && userId.isPresent() && saveDraftResultV2.getHearingId() != null) {
            aggregate(HearingAggregate.class, saveDraftResultV2.getHearingId(), envelope,
                    aggregate -> aggregate.saveDraftResultV2(fromString(userId.get()), draftResult, saveDraftResultV2.getHearingId(),
                            saveDraftResultV2.getHearingDay(), saveDraftResultV2.getVersion(), saveDraftResultV2.getResultLines(), saveDraftResultV2.getIsResetResults()));
        }
    }

    @Handles("hearing.command.delete-draft-result-v2")
    public void deleteDraftResultV2(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.delete-draft-result-v2 command received {}", envelope.toObfuscatedDebugString());
        }
        final Optional<String> userId = envelope.metadata().userId();
        final DeleteDraftResultV2Command deleteDraftResultV2 = convertToObject(envelope, DeleteDraftResultV2Command.class);


        if (userId.isPresent() && deleteDraftResultV2.getHearingId() != null) {
            aggregate(HearingAggregate.class, deleteDraftResultV2.getHearingId(), envelope,
                    aggregate -> aggregate.deleteDraftResultV2(fromString(userId.get()), deleteDraftResultV2.getHearingId(), deleteDraftResultV2.getHearingDay()));
        }
    }

    @Handles("hearing.command.save-days-draft-result")
    public void saveDraftResultForHearingDay(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.save-days-draft-result command received {}", envelope.toObfuscatedDebugString());
        }
        final Optional<String> userId = envelope.metadata().userId();
        final Target target = convertToObject(envelope, Target.class);
        if (target != null && userId.isPresent()) {
            aggregate(HearingAggregate.class, target.getHearingId(), envelope,
                    aggregate -> aggregate.saveDraftResultForHearingDay(fromString(userId.get()), target));
        }
    }

    @Handles("hearing.command.save-multiple-draft-results")
    @SuppressWarnings("squid:S3655")
    public void saveMultipleDraftResult(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.command.save-multiple-draft-results message received {}", envelope.toObfuscatedDebugString());
        }
        final SaveMultipleResultsCommand saveMultipleResultsCommand = convertToObject(envelope, SaveMultipleResultsCommand.class);
        final EventStream eventStream = eventSource.getStreamById(saveMultipleResultsCommand.getHearingId());
        final HearingAggregate hearingAggregate = aggregateService.get(eventStream, HearingAggregate.class);
        final Optional<String> userId = envelope.metadata().userId();
        eventStream.append(hearingAggregate.saveAllDraftResults(saveMultipleResultsCommand.getTargets(), fromString(userId.get())).map(Enveloper.toEnvelopeWithMetadataFrom(envelope)));
    }

    @Handles("hearing.command.save-days-draft-results")
    @SuppressWarnings("squid:S3655")
    public void saveMultipleDraftResultsForHearingDay(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.command.save-days-draft-results message received {}", envelope.toObfuscatedDebugString());
        }
        final SaveMultipleDaysResultsCommand saveMultipleResultsCommand = convertToObject(envelope, SaveMultipleDaysResultsCommand.class);
        final EventStream eventStream = eventSource.getStreamById(saveMultipleResultsCommand.getHearingId());
        final HearingAggregate hearingAggregate = aggregateService.get(eventStream, HearingAggregate.class);
        final Optional<String> userId = envelope.metadata().userId();
        eventStream.append(hearingAggregate.saveMultipleDraftResultsForHearingDay(saveMultipleResultsCommand.getTargets(), saveMultipleResultsCommand.getHearingDay(), fromString(userId.get())).map(enveloper.withMetadataFrom(envelope)));
    }

    @Handles("hearing.command.share-results")
    public void shareResult(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.command.share-results command received {}", envelope.toObfuscatedDebugString());
        }
        final ShareResultsCommand command = convertToObject(envelope, ShareResultsCommand.class);
        aggregate(HearingAggregate.class, command.getHearingId(), envelope,
                aggregate -> shareResultsEnrichedWithYouthCourt(aggregate, command));
    }

    /**
     * This command will be removed as part of this ticket(DD-10609).
     * This command is replaced by {@link ShareResultsCommandHandler#shareResultForDay(JsonEnvelope)}
     *
     * @param envelope
     * @throws EventStreamException
     */
    @Handles("hearing.command.share-results-v2")
    public void shareResultV2(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.command.share-results-v2 command received {}", envelope.toObfuscatedDebugString());
        }
        final ShareDaysResultsCommand command = convertToObject(envelope, ShareDaysResultsCommand.class);
        aggregate(HearingAggregate.class, command.getHearingId(), envelope,
                aggregate -> aggregate.shareResultsV2(command.getHearingId(), command.getCourtClerk(), clock.now(), command.getResultLines(), command.getHearingDay()));
    }

    @Handles("hearing.command.share-days-results")
    public void shareResultForDay(final JsonEnvelope envelope) throws EventStreamException {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.command.share-days-results command received {}", envelope.toObfuscatedDebugString());
        }
        final ShareDaysResultsCommand command = convertToObject(envelope, ShareDaysResultsCommand.class);
        final UUID userId = envelope.metadata().userId().map(UUID::fromString).orElse(null);
        long start = System.currentTimeMillis();

        final EventStream eventStream = eventSource.getStreamById(command.getHearingId());
        final HearingAggregate hearingAggregate = aggregateService.get(eventStream, HearingAggregate.class);

        final DraftValidationRequest validationRequest = validationRequestMapper.toValidationRequest(command, hearingAggregate.getHearing());
        final String userIdString = userId != null ? userId.toString() : "";

        final DraftValidationResponse resultsValidation = resultsValidationClient.validate(validationRequest, userIdString);
        final SessionAvailabilityValidator.SessionAvailabilityResult sessionResult =
                sessionAvailabilityValidator.validateWithStatuses(command.getResultLines(), hearingAggregate.getHearing());
        final ValidationErrors sessionErrors = sessionResult.errors();
        // Run WC check only after session availability passes: a lost hold must be fixed first.
        final ValidationErrors weekCommencingErrors = SessionAvailabilityValidator.isEmpty(sessionErrors)
                ? weekCommencingBookingValidator.validate(command.getResultLines(), hearingAggregate.getHearing(),
                        sessionResult.bookingStatuses())
                : new ValidationErrors();
        long end = System.currentTimeMillis();
        LOGGER.info("Validation API call took {} ms for userId={} and for hearingId={}", end - start, userIdString, validationRequest.getHearingId());

        // The validator's own rules block only with resultsvalidator.share.blocking on; otherwise they are
        // logged and left out of the failure. A session that is no longer held always blocks the share,
        // reported in the validator's own shape. Week-commencing booking errors always block.
        final boolean shareBlocking = resultsValidationClient.isShareBlockingEnabled();
        if (!shareBlocking && !Boolean.TRUE.equals(resultsValidation.getIsValid())) {
            LOGGER.warn("Results validation failed for hearing {} but share-blocking is disabled (JNDI resultsvalidator.share.blocking); not blocking on it. Validation errors: {}",
                    command.getHearingId(), resultsValidation.getErrors());
        }
        final DraftValidationResponse validationResponse = withWeekCommencingBooking(
                withSessionAvailability(
                        shareBlocking ? resultsValidation : new DraftValidationResponse().isValid(true), sessionErrors),
                weekCommencingErrors);

        if (!Boolean.TRUE.equals(validationResponse.getIsValid())) {
            LOGGER.info("Share blocked by validation errors for hearing {}", command.getHearingId());
            final ResultsValidationFailed failedEvent = buildValidationFailedEvent(command, userIdString, validationResponse);
            eventStream.append(Stream.of(failedEvent).map(enveloper.withMetadataFrom(envelope)));
            return;
        }

        eventStream.append(
                shareDaysResultsEnrichedWithYouthCourt(hearingAggregate, command, userId)
                        .map(enveloper.withMetadataFrom(envelope)));
    }

    @Handles("hearing.command.update-result-lines-status")
    public void updateResultLinesStatus(final JsonEnvelope envelope) throws EventStreamException {

        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.command.update-result-lines-status command received {}", envelope.toObfuscatedDebugString());
        }

        final UpdateResultLinesStatusCommand command = convertToObject(envelope, UpdateResultLinesStatusCommand.class);

        aggregate(HearingAggregate.class, command.getHearingId(), envelope,
                aggregate -> aggregate.updateResultLinesStatus(command.getHearingId(), command.getCourtClerk(), command.getLastSharedDateTime(), command.getSharedResultLines()));

    }

    @Handles("hearing.command.update-days-result-lines-status")
    public void updateDaysResultLinesStatus(final JsonEnvelope envelope) throws EventStreamException {

        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("hearing.command.update-days-result-lines-status command received {}", envelope.toObfuscatedDebugString());
        }

        final UpdateDaysResultLinesStatusCommand command = convertToObject(envelope, UpdateDaysResultLinesStatusCommand.class);

        aggregate(HearingAggregate.class, command.getHearingId(), envelope,
                aggregate -> aggregate.updateDaysResultLinesStatus(command.getHearingId(), command.getCourtClerk(), command.getLastSharedDateTime(), command.getSharedResultLines(), command.getHearingDay()));

    }

    @Handles("hearing.command.replicate-results")
    public void replicateAllSharedResultsForHearing(final JsonEnvelope envelope) throws EventStreamException {
        final UUID hearingId = UUID.fromString(envelope.payloadAsJsonObject().getString("hearingId"));
        aggregate(HearingAggregate.class, hearingId, envelope,
                aggregate -> aggregate.replicateSharedResultsForHearing(hearingId));
    }

    /**
     * The validator's answer with the session check's issues added. Copies rather than appends: a
     * skipped validator answers with immutable empty lists.
     */
    private static DraftValidationResponse withSessionAvailability(final DraftValidationResponse validationResponse,
                                                                   final ValidationErrors sessionErrors) {
        if (SessionAvailabilityValidator.isEmpty(sessionErrors)) {
            return validationResponse;
        }
        final ValidationErrors errors = validationResponse.getErrors() != null ? validationResponse.getErrors() : new ValidationErrors();
        final List<ValidationIssue> issues = new ArrayList<>(errors.getValidationIssues() != null ? errors.getValidationIssues() : List.of());
        issues.addAll(sessionErrors.getValidationIssues());
        final List<String> errorMessages = new ArrayList<>(errors.getErrorMessages() != null ? errors.getErrorMessages() : List.of());
        errorMessages.addAll(sessionErrors.getErrorMessages());
        final List<String> rulesEvaluated = new ArrayList<>(
                validationResponse.getRulesEvaluated() != null ? validationResponse.getRulesEvaluated() : List.of());
        rulesEvaluated.add(SessionAvailabilityValidator.RULE_ID);
        return validationResponse
                .isValid(false)
                .rulesEvaluated(rulesEvaluated)
                .errors(new ValidationErrors().validationIssues(issues).errorMessages(errorMessages));
    }

    private static DraftValidationResponse withWeekCommencingBooking(final DraftValidationResponse validationResponse,
                                                                     final ValidationErrors weekCommencingErrors) {
        if (WeekCommencingBookingValidator.isEmpty(weekCommencingErrors)) {
            return validationResponse;
        }
        final ValidationErrors errors = validationResponse.getErrors() != null ? validationResponse.getErrors() : new ValidationErrors();
        final List<ValidationIssue> issues = new ArrayList<>(errors.getValidationIssues() != null ? errors.getValidationIssues() : List.of());
        issues.addAll(weekCommencingErrors.getValidationIssues());
        final List<String> errorMessages = new ArrayList<>(errors.getErrorMessages() != null ? errors.getErrorMessages() : List.of());
        errorMessages.addAll(weekCommencingErrors.getErrorMessages());
        final List<String> rulesEvaluated = new ArrayList<>(
                validationResponse.getRulesEvaluated() != null ? validationResponse.getRulesEvaluated() : List.of());
        rulesEvaluated.add(WeekCommencingBookingValidator.RULE_ID);
        return validationResponse
                .isValid(false)
                .rulesEvaluated(rulesEvaluated)
                .errors(new ValidationErrors().validationIssues(issues).errorMessages(errorMessages));
    }

    private ResultsValidationFailed buildValidationFailedEvent(final ShareDaysResultsCommand command,
                                                                  final String userId,
                                                                  final DraftValidationResponse validationResponse) {
        return ResultsValidationFailed.builder()
                .withHearingId(command.getHearingId())
                .withHearingDay(command.getHearingDay())
                .withUserId(userId)
                .withValidationId(validationResponse.getValidationId())
                .withTimestamp(validationResponse.getTimestamp() != null
                        ? VALIDATION_TIMESTAMP_FORMAT.format(validationResponse.getTimestamp()) : null)
                .withMode(validationResponse.getMode())
                .withRulesEvaluated(validationResponse.getRulesEvaluated() != null
                        ? validationResponse.getRulesEvaluated() : List.of())
                .withIsValid(Boolean.TRUE.equals(validationResponse.getIsValid()))
                .withErrors(validationResponse.getErrors() != null
                        ? validationResponse.getErrors() : new ValidationErrors())
                .withWarnings(validationResponse.getWarnings() != null
                        ? validationResponse.getWarnings() : List.of())
                .withProcessingTimeMs(validationResponse.getProcessingTimeMs())
                .build();
    }

    private Stream<Object> shareResultsEnrichedWithYouthCourt(final HearingAggregate hearingAggregate, final ShareResultsCommand command ) {

        final Hearing hearing = hearingAggregate.getHearing();
        final YouthCourt youthCourt;

        if(hearing.getYouthCourtDefendantIds() != null && !hearing.getYouthCourtDefendantIds().isEmpty()) {
            youthCourt = referenceDataService.getYouthCourtForMagistrateCourt(hearing.getCourtCentre().getId());
        } else {
            youthCourt = null;
        }

        return hearingAggregate.shareResults(command.getHearingId(), command.getCourtClerk(), clock.now(), command.getResultLines(), command.getNewHearingState(), youthCourt);

    }

    private Stream<Object> shareDaysResultsEnrichedWithYouthCourt(final HearingAggregate hearingAggregate, final ShareDaysResultsCommand command, final UUID userId) {

        final Hearing hearing = hearingAggregate.getHearing();
        final YouthCourt youthCourt;

        if (isNotEmpty(hearing.getYouthCourtDefendantIds())) {
            youthCourt = referenceDataService.getYouthCourtForMagistrateCourt(hearing.getCourtCentre().getId());
        } else {
            youthCourt = null;
        }

        return hearingAggregate.shareResultForDay(command.getHearingId(), command.getCourtClerk(), clock.now(), command.getResultLines(),
                getAdditionalApplications(getDistinctApplicationIdsFromResultLines(command.getResultLines()), command.getHearingId()),
                command.getNewHearingState(), youthCourt, command.getHearingDay(), userId, command.getVersion());

    }

    static Set<UUID> getDistinctApplicationIdsFromResultLines(final List<SharedResultsCommandResultLineV2> resultLines) {
        final Set<UUID> distinctApplicationIds = new HashSet<>();
        resultLines.forEach(resultLine -> {
            final UUID applicationId = resultLine.getApplicationId();
            if (nonNull(applicationId) && !distinctApplicationIds.contains(applicationId)) {
                distinctApplicationIds.add(applicationId);
            }
        });
        return distinctApplicationIds;
    }

    List<CourtApplication> getAdditionalApplications(final Set<UUID> distinctApplicationIds, final UUID resultedHearingId) {
        return distinctApplicationIds.stream()
                .map(applicationId -> {
                    final ApplicationAggregate applicationAggregate = aggregateService.get(eventSource.getStreamById(applicationId), ApplicationAggregate.class);
                    if (isNotEmpty(applicationAggregate.getHearingIds())) {
                        final UUID latestHearingId = applicationAggregate.getHearingIds().get(applicationAggregate.getHearingIds().size() - 1);
                        if (!latestHearingId.equals(resultedHearingId)) {
                            final HearingAggregate hearingAggregate = aggregateService.get(eventSource.getStreamById(latestHearingId), HearingAggregate.class);
                            final List<CourtApplication> courtApplications = hearingAggregate.getHearing().getCourtApplications();
                            if (isNotEmpty(courtApplications)) {
                                return courtApplications.stream()
                                        .filter(application -> application.getId().equals(applicationId))
                                        .findFirst()
                                        .orElse(null);
                            }
                        }
                    }
                    return null;
                })
                .filter(Objects::nonNull)
                .toList();
    }

}
