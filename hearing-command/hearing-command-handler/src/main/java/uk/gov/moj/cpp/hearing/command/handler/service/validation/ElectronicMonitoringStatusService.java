package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.joining;
import static uk.gov.justice.services.core.annotation.Component.COMMAND_API;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DefendantDto;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.OffenceDto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoField;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.json.JsonObject;
import javax.json.JsonString;
import javax.json.JsonValue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sets {@code hasActiveElectronicMonitoring} on every offence of a results-validation request so the
 * validator's DR-EMON-017 rule can run at share time.
 *
 * <p>Electronic monitoring status is owned by the results context, so it is read from
 * {@code results.get-defendants-tracking-status}. An offence counts as EM-flagged when its
 * {@code emStatus} is true and EM was last modified before the hearing day. That is the same rule
 * cpp-ui-hearing uses for its Enter Results EM panel ({@code getElectronicMonitoringOffences}), so
 * an offence whose EM was imposed at this hearing is not flagged.
 *
 * <p>Fails open: if the query fails, every offence is sent as not flagged and sharing carries on,
 * in line with the validator call itself not blocking a share on an outage. Offences whose EM
 * timestamp is missing or unreadable, or whose hearing day is unknown, are not flagged either
 * (matching the UI) and are logged with the offence id.
 */
@ApplicationScoped
public class ElectronicMonitoringStatusService {

    static final String RESULTS_GET_DEFENDANTS_TRACKING_STATUS = "results.get-defendants-tracking-status";

    private static final String DEFENDANTS = "defendants";
    private static final String TRACKING_STATUS = "trackingStatus";

    private static final Logger LOGGER = LoggerFactory.getLogger(ElectronicMonitoringStatusService.class);
    private static final ZoneId UK_ZONE = ZoneId.of("Europe/London");
    /** ISO date-time with an optional offset; a timestamp without one is read as UTC. */
    private static final DateTimeFormatter EM_TIMESTAMP_FORMAT = new DateTimeFormatterBuilder()
            .append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            .optionalStart().appendOffsetId().optionalEnd()
            .parseDefaulting(ChronoField.OFFSET_SECONDS, 0)
            .toFormatter();

    @Inject
    @ServiceComponent(COMMAND_API)
    private Requester requester;

    public void applyTo(final DraftValidationRequest request) {
        final List<OffenceDto> offences = request.getOffences();
        if (offences == null || offences.isEmpty()) {
            return;
        }
        final Set<String> emOffenceIds = activeElectronicMonitoringOffenceIds(request);
        offences.forEach(offence -> offence.setHasActiveElectronicMonitoring(emOffenceIds.contains(offence.getOffenceId())));
    }

    private Set<String> activeElectronicMonitoringOffenceIds(final DraftValidationRequest request) {
        final String defendantIds = request.getDefendants() == null ? "" : request.getDefendants().stream()
                .map(DefendantDto::getDefendantId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(joining(","));
        if (defendantIds.isEmpty()) {
            return Set.of();
        }
        try {
            return activeElectronicMonitoringOffenceIds(queryTrackingStatus(defendantIds), request.getHearingDay());
        } catch (final RuntimeException e) {
            LOGGER.warn("Unable to retrieve electronic monitoring status for hearing {}; sending no offence as EM-flagged",
                    request.getHearingId(), e);
            return Set.of();
        }
    }

    private JsonObject queryTrackingStatus(final String defendantIds) {
        final JsonEnvelope query = envelopeFrom(
                metadataBuilder()
                        .withName(RESULTS_GET_DEFENDANTS_TRACKING_STATUS)
                        .withId(randomUUID())
                        .build(),
                createObjectBuilder().add("defendantIds", defendantIds).build());
        return requester.requestAsAdmin(query).payloadAsJsonObject();
    }

    private static Set<String> activeElectronicMonitoringOffenceIds(final JsonObject response, final LocalDate hearingDay) {
        final Set<String> offenceIds = new HashSet<>();
        if (!response.containsKey(DEFENDANTS) || response.isNull(DEFENDANTS)) {
            return offenceIds;
        }
        response.getJsonArray(DEFENDANTS).getValuesAs(JsonObject.class).stream()
                .filter(defendant -> defendant.containsKey(TRACKING_STATUS) && !defendant.isNull(TRACKING_STATUS))
                .flatMap(defendant -> defendant.getJsonArray(TRACKING_STATUS).getValuesAs(JsonObject.class).stream())
                .filter(status -> isActive(status, hearingDay))
                .map(status -> status.getString("offenceId", null))
                .filter(Objects::nonNull)
                .forEach(offenceIds::add);
        return offenceIds;
    }

    private static boolean isActive(final JsonObject trackingStatus, final LocalDate hearingDay) {
        if (!isTrue(trackingStatus.get("emStatus"))) {
            return false;
        }
        final String offenceId = trackingStatus.getString("offenceId", null);
        if (hearingDay == null) {
            LOGGER.warn("No hearing day on the results validation request; offence {} with active electronic monitoring is not EM-flagged",
                    offenceId);
            return false;
        }
        final LocalDate emLastModifiedDay = toUkDate(trackingStatus.getString("emLastModifiedTime", null), offenceId);
        return emLastModifiedDay != null && emLastModifiedDay.isBefore(hearingDay);
    }

    private static boolean isTrue(final JsonValue value) {
        if (value == null) {
            return false;
        }
        if (value.getValueType() == JsonValue.ValueType.TRUE) {
            return true;
        }
        // The results query example sends emStatus as "true" in places, so accept the string form too.
        return value.getValueType() == JsonValue.ValueType.STRING
                && "true".equalsIgnoreCase(((JsonString) value).getString());
    }

    /**
     * UK calendar date of an EM timestamp. The results schema declares {@code date-time}, so an
     * offset is expected; a timestamp without one is read as UTC, the platform's storage convention.
     */
    private static LocalDate toUkDate(final String timestamp, final String offenceId) {
        if (timestamp == null || timestamp.isBlank()) {
            LOGGER.warn("Offence {} has active electronic monitoring but no emLastModifiedTime; not EM-flagged", offenceId);
            return null;
        }
        try {
            return OffsetDateTime.parse(timestamp, EM_TIMESTAMP_FORMAT).atZoneSameInstant(UK_ZONE).toLocalDate();
        } catch (final DateTimeParseException e) {
            LOGGER.warn("Offence {} has active electronic monitoring but an unparseable emLastModifiedTime; not EM-flagged",
                    offenceId);
            return null;
        }
    }
}
