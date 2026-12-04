package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static org.apache.http.HttpHeaders.ACCEPT;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.services.common.configuration.Value;
import uk.gov.justice.services.core.dispatcher.SystemUserProvider;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandPrompt;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.AffectedDefendant;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.AffectedOffence;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationErrors;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationIssue;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.ws.rs.core.Response;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.http.HttpResponse;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Validates that every NHCCS (Crown next hearing, fbed768b-…) result line carrying a
 * bookingReference is consistent with its week commencing prompts.
 *
 * <p>Week commencing booking: detected by the presence of the {@code weekCommencing} prompt on the
 * result line. For such lines: exactly one slot, the {@code weekCommencing} date matches the slot's
 * {@code sessionDate} from {@code GET /unconfirmedBooking}, no {@code fixedDate}/{@code HDATE}
 * prompt, and HEST does not exceed 1440 minutes (4 court days × 360 min/day).
 *
 * <p><b>Fails closed.</b> If courtscheduler cannot be reached the share is blocked rather than risk
 * listing a next hearing against a session that cannot be confirmed.
 *
 * <p>Must run <em>after</em> {@link SessionAvailabilityValidator}, so an expired hold has been
 * re-reserved (reserveIfExpired=true) before this validator looks up the booking's slot data.
 */
@ApplicationScoped
public class WeekCommencingBookingValidator {

    public static final String RULE_ID = "WEEK_COMMENCING_BOOKING";
    public static final String NOT_CHECKED_MESSAGE = "The week commencing session could not be checked. Try sharing again.";
    public static final String MULTIPLE_SESSIONS_MESSAGE = "A week commencing booking must hold exactly one session. Select a different session.";
    public static final String DATE_MISMATCH_MESSAGE = "The week commencing date does not match the booked session. Select the session for the week shown.";
    public static final String HAS_FIXED_DATE_MESSAGE = "A week commencing booking must not carry a fixed date. Remove the fixed date and try again.";
    public static final String MISSING_WC_DATE_MESSAGE = "A week commencing booking is present but no week commencing date was recorded. Select the week again.";
    public static final String OVERSIZE_ESTIMATE_MESSAGE = "The hearing estimate exceeds 4 days (1440 minutes), the maximum for a week commencing session.";

    // Error codes sent to the UI; the UI maps these to displayed messages.
    public static final String WC_LOOKUP_FAILED   = "WC_LOOKUP_FAILED";
    public static final String WC_ONE_SESSION     = "WC_ONE_SESSION";
    public static final String WC_DATE_TYPE       = "WC_DATE_TYPE";
    public static final String WC_WEEK_MISMATCH   = "WC_WEEK_MISMATCH";
    public static final String WC_DURATION        = "WC_DURATION";

    // Crown Court next hearing (NHCCS) result definition id
    static final String NHCCS_RESULT_DEFINITION_ID = "fbed768b-ee95-4434-87c8-e81cbc8d24c8";
    // 4 court days × 360 min/court-day
    static final int MAX_WC_ESTIMATE_MINUTES = 1440;

    // Bookings in these statuses were confirmed at first share; skip the WC check on re-shares.
    private static final Set<String> SKIP_STATUSES = Set.of("SHARED", "UNLISTED", "SURPLUS");

    private static final Logger LOGGER = LoggerFactory.getLogger(WeekCommencingBookingValidator.class);
    private static final String CJSCPPUID = "CJSCPPUID";
    private static final String BOOKING_REFERENCE = "bookingReference";
    private static final String WEEK_COMMENCING = "weekCommencing";
    private static final String FIXED_DATE = "fixedDate";
    private static final String HDATE = "HDATE";
    private static final String HEST = "HEST";
    private static final String GET_UNCONFIRMED_BOOKING_MEDIA_TYPE = "application/vnd.courtscheduler.get.unconfirmed.booking+json";

    // Duration constants matching Constants.java / NextHearingHelperV3 conversion
    private static final int MINUTES_IN_HOUR = 60;
    private static final int MINUTES_IN_COURT_DAY = 360;  // 6-hour court day
    private static final int COURT_DAYS_IN_WEEK = 5;      // 5-day working week

    // Accepts yyyy-MM-dd (UI draft) and dd/MM/yyyy (legacy outgoing format)
    private static final DateTimeFormatter WC_DATE_PARSER =
            DateTimeFormatter.ofPattern("[yyyy-MM-dd][dd/MM/yyyy][dd MMM yyyy]");

    @Inject
    @Value(key = "courtscheduler.base.url",
            defaultValue = "http://localhost:8080/listingcourtscheduler-api/rest/courtscheduler")
    protected String baseUri;

    @Inject
    @Value(key = "weekcommencing.booking.validation", defaultValue = "enabled")
    protected String validationEnabled;

    @Inject
    private ObjectMapper objectMapper;

    @Inject
    private HttpClient httpClient;

    @Inject
    private SystemUserProvider systemUserProvider;

    /**
     * @param resultLines    lines from the share-days-results command
     * @param hearing        the aggregate hearing, used for per-offence titles in error messages
     * @param bookingStatuses per-booking status received from the session-availability check;
     *                        bookings whose status is SHARED, UNLISTED or SURPLUS are skipped
     * @return validation errors for NHCCS lines whose booking is inconsistent with their prompts;
     *         empty when every booking is consistent or no NHCCS line carries a booking
     */
    public ValidationErrors validate(final List<SharedResultsCommandResultLineV2> resultLines,
                                     final Hearing hearing,
                                     final Map<String, String> bookingStatuses) {
        if (!"enabled".equalsIgnoreCase(validationEnabled)) {
            LOGGER.info("WeekCommencingBookingValidator disabled by JNDI switch weekcommencing.booking.validation");
            return new ValidationErrors();
        }

        final Map<String, List<SharedResultsCommandResultLineV2>> nhccsLinesByBooking =
                nhccsLinesByBooking(resultLines);
        if (nhccsLinesByBooking.isEmpty()) {
            return new ValidationErrors();
        }

        // Skip bookings already confirmed: SHARED, UNLISTED and SURPLUS were checked at first share
        // and may no longer resolve through GET /unconfirmedBooking.
        final Map<String, List<SharedResultsCommandResultLineV2>> toCheck = new LinkedHashMap<>();
        nhccsLinesByBooking.forEach((bookingId, lines) -> {
            final String status = bookingStatuses.getOrDefault(bookingId, "");
            if (!SKIP_STATUSES.contains(status)) {
                toCheck.put(bookingId, lines);
            } else {
                LOGGER.debug("WC booking {} is {} — skipping WC check on re-share", bookingId, status);
            }
        });
        if (toCheck.isEmpty()) {
            return new ValidationErrors();
        }

        final Map<String, String> offenceTitles = offenceTitles(hearing);

        final Map<String, BookingSlotInfo> bookingInfos = resolveBookings(toCheck.keySet());
        if (bookingInfos == null) {
            LOGGER.error("WeekCommencingBookingValidator: could not resolve bookings — blocking share (fail-closed)");
            return notCheckedErrors(toCheck, offenceTitles);
        }

        final Map<String, String> errors = new LinkedHashMap<>();
        for (final Map.Entry<String, List<SharedResultsCommandResultLineV2>> entry : toCheck.entrySet()) {
            final String bookingId = entry.getKey();
            final List<SharedResultsCommandResultLineV2> lines = entry.getValue();
            final BookingSlotInfo slotInfo = bookingInfos.get(bookingId);
            if (slotInfo == null || slotInfo.slotCount() == 0) {
                LOGGER.warn("WC booking {} resolved to no slots in GET /unconfirmedBooking — blocking (fail-closed)", bookingId);
                errors.put(bookingId, WC_LOOKUP_FAILED);
                continue;
            }

            // WC classification: a line carrying a weekCommencing prompt is a WC booking.
            // The weekCommencing prompt in the payload is the authoritative signal — no
            // secondary /sessions call is needed to determine whether the session is WC.
            final boolean hasWcPrompt = lines.stream()
                    .anyMatch(line -> promptValue(line, WEEK_COMMENCING) != null);
            if (hasWcPrompt) {
                final String error = validateWeekCommencingLines(
                        lines, slotInfo.slotCount(), slotInfo.sessionDate(), bookingId);
                if (error != null) {
                    errors.put(bookingId, error);
                }
            }
        }

        if (!errors.isEmpty()) {
            LOGGER.info("WeekCommencingBookingValidator: share blocked for bookings {}", errors.keySet());
        }
        return toValidationErrors(toCheck, errors, offenceTitles);
    }

    // ── filter ──────────────────────────────────────────────────────────────

    private static Map<String, List<SharedResultsCommandResultLineV2>> nhccsLinesByBooking(
            final List<SharedResultsCommandResultLineV2> resultLines) {
        final Map<String, List<SharedResultsCommandResultLineV2>> map = new LinkedHashMap<>();
        if (resultLines == null) {
            return map;
        }
        resultLines.stream()
                .filter(line -> !line.getIsDeleted())
                .filter(line -> line.getResultDefinitionId() != null
                        && NHCCS_RESULT_DEFINITION_ID.equals(line.getResultDefinitionId().toString()))
                .forEach(line -> {
                    final String bookingId = promptValue(line, BOOKING_REFERENCE);
                    if (bookingId != null) {
                        map.computeIfAbsent(bookingId, id -> new ArrayList<>()).add(line);
                    }
                });
        return map;
    }

    private static String promptValue(final SharedResultsCommandResultLineV2 line, final String ref) {
        if (line.getPrompts() == null) {
            return null;
        }
        return line.getPrompts().stream()
                .filter(p -> ref.equals(p.getPromptRef()))
                .map(SharedResultsCommandPrompt::getValue)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
    }

    // ── courtscheduler call ──────────────────────────────────────────────────

    private record BookingSlotInfo(int slotCount, String sessionDate) {}

    /**
     * GET /unconfirmedBooking?bookingIds=id1,id2 → bookingId → slot count and session date.
     * Session date (ISO yyyy-MM-dd) is taken from the first slot that carries one.
     * Returns null when courtscheduler cannot answer (fail-closed).
     */
    private Map<String, BookingSlotInfo> resolveBookings(final Set<String> bookingIds) {
        final String joined = String.join(",", bookingIds);
        try {
            final HttpGet get = new HttpGet(baseUri + "/unconfirmedBooking?bookingIds=" + joined);
            get.addHeader(ACCEPT, GET_UNCONFIRMED_BOOKING_MEDIA_TYPE);
            get.addHeader(CJSCPPUID, systemUserId());

            final HttpResponse response = httpClient.execute(get);
            if (response.getStatusLine().getStatusCode() != Response.Status.OK.getStatusCode()) {
                LOGGER.error("GET /unconfirmedBooking returned {} — blocking share",
                        response.getStatusLine().getStatusCode());
                EntityUtils.consumeQuietly(response.getEntity());
                return null;
            }
            // Response: { "provisionalSlots": [ { bookingId, courtScheduleId, sessionDate, ... }, ... ] }
            final Map<String, Integer> slotCounts = new HashMap<>();
            final Map<String, String> sessionDates = new HashMap<>();
            try (final InputStream body = response.getEntity().getContent()) {
                objectMapper.readTree(body).path("provisionalSlots").forEach(slot -> {
                    final String bookingId = slot.path("bookingId").asText(null);
                    if (bookingId != null) {
                        slotCounts.merge(bookingId, 1, Integer::sum);
                        // computeIfAbsent: mapping function returning null records nothing,
                        // so the first non-null sessionDate wins across multiple slots.
                        sessionDates.computeIfAbsent(bookingId, id -> slot.path("sessionDate").asText(null));
                    }
                });
            }
            final Map<String, BookingSlotInfo> result = new HashMap<>();
            bookingIds.forEach(id -> result.put(id, new BookingSlotInfo(
                    slotCounts.getOrDefault(id, 0),
                    sessionDates.get(id))));
            return result;
        } catch (final Exception ex) {
            LOGGER.error("GET /unconfirmedBooking failed — blocking share", ex);
            return null;
        }
    }

    // ── business rules ───────────────────────────────────────────────────────

    private String validateWeekCommencingLines(
            final List<SharedResultsCommandResultLineV2> lines,
            final int slotCount,
            final String sessionDate,
            final String bookingId) {

        if (slotCount != 1) {
            LOGGER.warn("WC booking {} has {} slots — expected exactly 1", bookingId, slotCount);
            return WC_ONE_SESSION;
        }
        for (final SharedResultsCommandResultLineV2 line : lines) {
            final String wcDate = promptValue(line, WEEK_COMMENCING);
            if (wcDate == null) {
                LOGGER.warn("WC booking {} has NHCCS line without weekCommencing prompt", bookingId);
                return WC_DATE_TYPE;
            }
            if (promptValue(line, FIXED_DATE) != null || promptValue(line, HDATE) != null) {
                LOGGER.warn("WC booking {} has NHCCS line with fixedDate/HDATE prompt", bookingId);
                return WC_DATE_TYPE;
            }
            if (sessionDate != null && !datesMatch(wcDate, sessionDate)) {
                LOGGER.warn("WC booking {}: weekCommencing={} does not match sessionDate={}",
                        bookingId, wcDate, sessionDate);
                return WC_WEEK_MISMATCH;
            }
            final String hestValue = promptValue(line, HEST);
            if (hestValue != null) {
                final int minutes = convertHestToMinutes(hestValue);
                if (minutes > MAX_WC_ESTIMATE_MINUTES) {
                    LOGGER.warn("WC booking {}: HEST={} minutes ({}) exceeds {} limit",
                            bookingId, minutes, hestValue, MAX_WC_ESTIMATE_MINUTES);
                    return WC_DURATION;
                }
            }
        }
        return null;
    }

    private static boolean datesMatch(final String wcDate, final String sessionDate) {
        try {
            return LocalDate.parse(wcDate, WC_DATE_PARSER).equals(LocalDate.parse(sessionDate, WC_DATE_PARSER));
        } catch (final Exception ex) {
            LOGGER.warn("Could not compare dates wcDate={} sessionDate={}", wcDate, sessionDate, ex);
            return false;
        }
    }

    /**
     * Converts an HEST duration string (e.g. "2 DAYS, 3 HOURS") to minutes using court-day units
     * (1 court day = 6 hours = 360 minutes; 1 court week = 5 days = 1800 minutes).
     * Matches the conversion used by NextHearingHelperV3.populateEstimatedDuration.
     */
    static int convertHestToMinutes(final String hestValue) {
        int total = 0;
        for (final String part : hestValue.split("\\s*,\\s*")) {
            final String lower = part.toLowerCase().trim();
            final int digits = extractDigits(lower);
            if (lower.contains("week")) {
                total += digits * COURT_DAYS_IN_WEEK * MINUTES_IN_COURT_DAY;
            } else if (lower.contains("day")) {
                total += digits * MINUTES_IN_COURT_DAY;
            } else if (lower.contains("hour")) {
                total += digits * MINUTES_IN_HOUR;
            } else if (lower.contains("minute")) {
                total += digits;
            }
        }
        return total;
    }

    private static int extractDigits(final String s) {
        final String digits = s.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    // ── error assembly ───────────────────────────────────────────────────────

    private ValidationErrors notCheckedErrors(
            final Map<String, List<SharedResultsCommandResultLineV2>> linesByBooking,
            final Map<String, String> offenceTitles) {
        final Map<String, String> errors = new LinkedHashMap<>();
        linesByBooking.keySet().forEach(id -> errors.put(id, WC_LOOKUP_FAILED));
        return toValidationErrors(linesByBooking, errors, offenceTitles);
    }

    private static ValidationErrors toValidationErrors(
            final Map<String, List<SharedResultsCommandResultLineV2>> linesByBooking,
            final Map<String, String> blocked,
            final Map<String, String> offenceTitles) {
        final Map<String, AffectedOffence> offences = new LinkedHashMap<>();
        final Map<String, AffectedDefendant> defendants = new LinkedHashMap<>();
        final Set<String> offenceCodes = new LinkedHashSet<>();
        final Set<String> defendantCodes = new LinkedHashSet<>();
        final Set<String> errorMessages = new LinkedHashSet<>();

        blocked.forEach((bookingId, message) ->
                linesByBooking.get(bookingId).forEach(line -> {
                    if (line.getOffenceId() != null) {
                        final String offenceId = line.getOffenceId().toString();
                        offences.putIfAbsent(offenceId, new AffectedOffence()
                                .offenceId(offenceId)
                                .offenceTitle(offenceTitles.get(offenceId))
                                .message(message));
                        addIfPresent(offenceCodes, line.getShortCode());
                    } else if (line.getDefendantId() != null) {
                        final String defendantId = line.getDefendantId().toString();
                        defendants.putIfAbsent(defendantId, new AffectedDefendant()
                                .defendantId(defendantId).message(message));
                        addIfPresent(defendantCodes, line.getShortCode());
                    } else {
                        errorMessages.add(message);
                    }
                }));

        final List<ValidationIssue> issues = new ArrayList<>();
        if (!offences.isEmpty()) {
            issues.add(issue(ValidationIssue.ValidationLevelEnum.OFFENCE, offenceCodes)
                    .affectedOffences(new ArrayList<>(offences.values())));
        }
        if (!defendants.isEmpty()) {
            issues.add(issue(ValidationIssue.ValidationLevelEnum.DEFENDANT, defendantCodes)
                    .affectedDefendants(new ArrayList<>(defendants.values())));
        }
        return new ValidationErrors()
                .validationIssues(issues)
                .errorMessages(new ArrayList<>(errorMessages));
    }

    private static ValidationIssue issue(final ValidationIssue.ValidationLevelEnum level,
                                          final Set<String> resultCodes) {
        return new ValidationIssue()
                .ruleId(RULE_ID)
                .severity(ValidationIssue.SeverityEnum.ERROR)
                .validationLevel(level)
                .affectedResultCodes(new ArrayList<>(resultCodes))
                .affectedOffences(new ArrayList<>())
                .affectedDefendants(new ArrayList<>());
    }

    private static void addIfPresent(final Set<String> codes, final String code) {
        if (code != null) {
            codes.add(code);
        }
    }

    private String systemUserId() {
        return systemUserProvider.getContextSystemUserId()
                .orElseThrow(() -> new IllegalStateException("contextSystemUserId missing"))
                .toString();
    }

    private static Map<String, String> offenceTitles(final Hearing hearing) {
        final Map<String, String> titles = new HashMap<>();
        if (hearing == null || hearing.getProsecutionCases() == null) {
            return titles;
        }
        hearing.getProsecutionCases().stream()
                .filter(prosecutionCase -> prosecutionCase.getDefendants() != null)
                .flatMap(prosecutionCase -> prosecutionCase.getDefendants().stream())
                .filter(defendant -> defendant.getOffences() != null)
                .flatMap(defendant -> defendant.getOffences().stream())
                .filter(offence -> offence.getId() != null && offence.getOffenceTitle() != null)
                .forEach(offence -> titles.put(offence.getId().toString(), offence.getOffenceTitle()));
        return titles;
    }

    public static boolean isEmpty(final ValidationErrors errors) {
        return (errors.getValidationIssues() == null || errors.getValidationIssues().isEmpty())
                && (errors.getErrorMessages() == null || errors.getErrorMessages().isEmpty());
    }
}
