package uk.gov.moj.cpp.hearing.utils;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static java.lang.String.format;
import static javax.ws.rs.core.Response.Status.ACCEPTED;
import static javax.ws.rs.core.Response.Status.OK;
import static uk.gov.moj.cpp.hearing.utils.FileUtil.getPayload;

import java.util.List;
import java.util.stream.Collectors;

import io.restassured.path.json.JsonPath;

public class CourtSchedulerStub {

    private static final String COURT_SCHEDULER_BASE_URL = "/listingcourtscheduler-api/rest/courtscheduler";
    private static final String HOST = System.getProperty("INTEGRATION_HOST_KEY", "localhost");

    private static final String UNCONFIRMED_BOOKING = "/unconfirmedBooking";
    private static final String RELEASE_UNCONFIRMED_BOOKINGS = UNCONFIRMED_BOOKING + "/release";
    private static final String BOOKING_STATUS = UNCONFIRMED_BOOKING + "/status";

    public static final String STUB_DATA_UNCONFIRMED_BOOKING_BOOK_SLOTS_RESPONSE = "stub-data/courtscheduler.provisionalbooking-book-slots-response.json";

    static {
        configureFor(HOST, 8080);
    }

    public static void stubProvisionalBookSlots() {
        stubFor(post(urlPathMatching(format("%s", COURT_SCHEDULER_BASE_URL + UNCONFIRMED_BOOKING)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withBody(getPayload(STUB_DATA_UNCONFIRMED_BOOKING_BOOK_SLOTS_RESPONSE))
                        .withHeader("Content-Type", "application/json")
                ));
    }

    /**
     * courtscheduler refusing the reservation, in the exact shape its GlobalExceptionHandler
     * produces: a status plus {@code {"error":"<message>"}}. The status and message together are
     * what ProvisionalBookingService turns into a failure code, so a stub that invented its own
     * shape would prove nothing - it would exercise a mapping that never runs in production.
     *
     * <p>Registered after {@link #stubProvisionalBookSlots()} in a test that wants a refusal:
     * WireMock prefers the most recently added matching stub.
     */
    public static void stubProvisionalBookSlotsRefusedWith(final int status, final String message) {
        stubFor(post(urlPathMatching(format("%s", COURT_SCHEDULER_BASE_URL + UNCONFIRMED_BOOKING)))
                .willReturn(aResponse().withStatus(status)
                        .withBody(format("{\"error\":\"%s\"}", message))
                        .withHeader("Content-Type", "application/json")
                ));
    }

    /** courtscheduler's bulk release of unconfirmed holds, answering 202 with no body as it does. */
    public static void stubReleaseUnconfirmedBookings() {
        stubFor(post(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + RELEASE_UNCONFIRMED_BOOKINGS))
                .willReturn(aResponse().withStatus(ACCEPTED.getStatusCode())));
    }

    /**
     * courtscheduler's answer to the booking status check hearing makes at share, for a single
     * booking, in the shape of courtscheduler.query.booking.status.response.
     */
    public static void stubBookingStatus(final String bookingId, final String status, final boolean safeToShare) {
        stubFor(post(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + BOOKING_STATUS))
                .withRequestBody(matchingJsonPath("$.bookingIds[?(@ == '" + bookingId + "')]"))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader("Content-Type", "application/json")
                        .withBody(format("{\"bookings\":[{\"bookingId\":\"%s\",\"status\":\"%s\",\"safeToShare\":%s}]}",
                                bookingId, status, safeToShare))));
    }

    /** courtscheduler failing the booking status check for this booking, so hearing cannot tell whether it is held. */
    public static void stubBookingStatusFails(final String bookingId) {
        stubFor(post(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + BOOKING_STATUS))
                .withRequestBody(matchingJsonPath("$.bookingIds[?(@ == '" + bookingId + "')]"))
                .willReturn(aResponse().withStatus(503)));
    }

    /** The bookingIds of every booking status check courtscheduler has received, flattened. */
    public static List<String> bookingIdsCheckedForStatus() {
        return findAll(postRequestedFor(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + BOOKING_STATUS))).stream()
                .flatMap(request -> JsonPath.from(request.getBodyAsString()).<String>getList("bookingIds").stream())
                .collect(Collectors.toList());
    }

    /** The bookingIds of every bulk release courtscheduler has received, flattened. */
    public static List<String> releasedBookingIds() {
        return findAll(postRequestedFor(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + RELEASE_UNCONFIRMED_BOOKINGS))).stream()
                .flatMap(request -> JsonPath.from(request.getBodyAsString()).<String>getList("bookingIds").stream())
                .collect(Collectors.toList());
    }

    /**
     * courtscheduler's answer to GET /unconfirmedBooking?bookingIds=... carrying a single slot for
     * this booking on the given session date, in the shape WeekCommencingBookingValidator expects.
     */
    public static void stubGetUnconfirmedBooking(final String bookingId, final String sessionDate) {
        stubFor(get(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + UNCONFIRMED_BOOKING))
                .withQueryParam("bookingIds", containing(bookingId))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader("Content-Type", "application/json")
                        .withBody(format(
                                "{\"provisionalSlots\":[{\"bookingId\":\"%s\",\"courtScheduleId\":\"cs-1\",\"sessionDate\":\"%s\"}]}",
                                bookingId, sessionDate))));
    }

    /** Two slots for the same booking — triggers WC_ONE_SESSION (R1). */
    public static void stubGetUnconfirmedBookingWithMultipleSlots(final String bookingId, final String sessionDate) {
        stubFor(get(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + UNCONFIRMED_BOOKING))
                .withQueryParam("bookingIds", containing(bookingId))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader("Content-Type", "application/json")
                        .withBody(format(
                                "{\"provisionalSlots\":[" +
                                "{\"bookingId\":\"%s\",\"courtScheduleId\":\"cs-a\",\"sessionDate\":\"%s\"}," +
                                "{\"bookingId\":\"%s\",\"courtScheduleId\":\"cs-b\",\"sessionDate\":\"%s\"}" +
                                "]}",
                                bookingId, sessionDate, bookingId, sessionDate))));
    }

    /** courtscheduler failing the GET /unconfirmedBooking call — triggers WC_LOOKUP_FAILED (fail-closed). */
    public static void stubGetUnconfirmedBookingFails(final String bookingId) {
        stubFor(get(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + UNCONFIRMED_BOOKING))
                .withQueryParam("bookingIds", containing(bookingId))
                .willReturn(aResponse().withStatus(503)));
    }

    /** courtscheduler returning an empty slot list — triggers WC_LOOKUP_FAILED (fail-closed). */
    public static void stubGetUnconfirmedBookingEmpty(final String bookingId) {
        stubFor(get(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + UNCONFIRMED_BOOKING))
                .withQueryParam("bookingIds", containing(bookingId))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"provisionalSlots\":[]}")));
    }

    /** True if GET /unconfirmedBooking was called with this booking id in the query string. */
    public static boolean getUnconfirmedBookingWasCalledFor(final String bookingId) {
        return !findAll(getRequestedFor(urlPathEqualTo(COURT_SCHEDULER_BASE_URL + UNCONFIRMED_BOOKING))
                .withQueryParam("bookingIds", containing(bookingId))).isEmpty();
    }
}
