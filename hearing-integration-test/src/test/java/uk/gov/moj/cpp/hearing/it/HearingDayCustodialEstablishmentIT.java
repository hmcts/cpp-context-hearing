package uk.gov.moj.cpp.hearing.it;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.randomUUID;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.core.courts.HearingDay.hearingDay;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;
import static uk.gov.moj.cpp.hearing.it.UseCases.initiateHearing;
import static uk.gov.moj.cpp.hearing.it.Utilities.listenFor;
import static uk.gov.moj.cpp.hearing.steps.HearingStepDefinitions.givenAUserHasLoggedInAsACourtClerk;
import static uk.gov.moj.cpp.hearing.test.CommandHelpers.h;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.utils.WireMockStubUtils.stubUsersAndGroupsUserRoles;

import uk.gov.justice.core.courts.HearingDay;
import uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand;
import uk.gov.moj.cpp.hearing.it.Utilities.EventListener;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.jms.JMSException;
import javax.jms.MessageProducer;
import javax.jms.Session;
import javax.jms.TextMessage;
import javax.json.JsonObject;

import io.restassured.path.json.JsonPath;
import org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory;
import org.apache.activemq.artemis.jms.client.ActiveMQQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CHD-2926, first slice: {@code hearing.command.record-hearing-day-custodial-establishment}
 * through the real stack. The flow runs command handler, then aggregate, then
 * {@code hearing.events.hearing-day-custodial-establishment-recorded}, then the listener, and
 * ends in {@code ha_hearing_day_custodial_establishment}.
 *
 * <p>The command has no REST endpoint, and the share-time processor that will send it is not
 * written yet. So the test puts the command straight on the command-handler queue, as the
 * processor will. It verifies the private event and the view-store rows, because there is no
 * query yet either.
 *
 * <p>The hearing's days are all in the future (tomorrow onwards), so the future-date rule never
 * hides a day here.
 */
@SuppressWarnings("squid:S2699")
class HearingDayCustodialEstablishmentIT extends AbstractIT {

    private static final String COMMAND = "hearing.command.record-hearing-day-custodial-establishment";
    private static final String EVENT = "hearing.events.hearing-day-custodial-establishment-recorded";
    private static final String COMMAND_HANDLER_QUEUE = "jms.queue.hearing.handler.command";
    private static final String HOST = System.getProperty("INTEGRATION_HOST_KEY", "localhost");

    private static final LocalDate DAY_1 = LocalDate.now(ZoneId.of("Europe/London")).plusDays(1);
    private static final LocalDate DAY_2 = DAY_1.plusDays(1);
    private static final LocalDate DAY_3 = DAY_1.plusDays(2);

    private final UUID userId = randomUUID();
    private UUID hearingId;

    @BeforeEach
    void givenAThreeDayHearingStartingTomorrow() {
        givenAUserHasLoggedInAsACourtClerk(userId);
        stubUsersAndGroupsUserRoles(userId);

        final InitiateHearingCommand command = standardInitiateHearingTemplate();
        command.getHearing().setHearingDays(List.of(day(DAY_1, 0), day(DAY_2, 1), day(DAY_3, 2)));
        hearingId = h(initiateHearing(getRequestSpec(), command)).getHearing().getId();
    }

    @Test
    void recordsTheEstablishmentOfEachPersonForTheSharedDayAndEveryLaterDay() throws Exception {
        final UUID personA = randomUUID();
        final UUID personB = randomUUID();

        try (EventListener recorded = listenFor(EVENT, "hearing.event")
                .withFilter(isJson(withJsonPath("$.hearingId", is(hearingId.toString()))))) {

            sendRecordCommand(DAY_1, establishment(personA, "HMP Example"), establishment(personB, "HMP Sample"));

            final JsonPath event = recorded.waitFor();
            assertThat(event.getList("establishments[0].hearingDates"), contains(DAY_1.toString(), DAY_2.toString(), DAY_3.toString()));
            assertThat(event.getList("establishments[1].hearingDates"), contains(DAY_1.toString(), DAY_2.toString(), DAY_3.toString()));
        }

        awaitRows(personA, List.of(row(DAY_1, "HMP Example"), row(DAY_2, "HMP Example"), row(DAY_3, "HMP Example")));
        awaitRows(personB, List.of(row(DAY_1, "HMP Sample"), row(DAY_2, "HMP Sample"), row(DAY_3, "HMP Sample")));
    }

    @Test
    void aLaterDaysValueReplacesThatDayAndTheDaysAfterButLeavesEarlierDays() throws Exception {
        final UUID person = randomUUID();

        sendRecordCommand(DAY_1, establishment(person, "HMP Example"));
        awaitRows(person, List.of(row(DAY_1, "HMP Example"), row(DAY_2, "HMP Example"), row(DAY_3, "HMP Example")));

        sendRecordCommand(DAY_2, establishment(person, "HMP Sample"));
        awaitRows(person, List.of(row(DAY_1, "HMP Example"), row(DAY_2, "HMP Sample"), row(DAY_3, "HMP Sample")));
    }

    @Test
    void anUnknownHearingRecordsNothingAndLeavesTheQueueUsable() throws Exception {
        final UUID person = randomUUID();
        final UUID unknownHearingId = randomUUID();

        sendRecordCommand(unknownHearingId, DAY_1, establishment(person, "HMP Example"));

        // The rejection is a hearing-change-ignored event, not an exception, so a later command
        // for a real hearing still goes through.
        sendRecordCommand(DAY_1, establishment(person, "HMP Sample"));
        awaitRows(person, List.of(row(DAY_1, "HMP Sample"), row(DAY_2, "HMP Sample"), row(DAY_3, "HMP Sample")));
        assertThat(rowsFor(unknownHearingId, person).isEmpty(), is(true));
    }

    private static HearingDay day(final LocalDate date, final int sequence) {
        return hearingDay()
                .withSittingDay(date.atTime(10, 0).atZone(ZoneOffset.UTC))
                .withListedDurationMinutes(30)
                .withListingSequence(sequence)
                .build();
    }

    private static JsonObject establishment(final UUID personId, final String establishment) {
        return createObjectBuilder()
                .add("personId", personId.toString())
                .add("establishment", establishment)
                .build();
    }

    private static String row(final LocalDate date, final String establishment) {
        return date + "=" + establishment;
    }

    private void sendRecordCommand(final LocalDate hearingDay, final JsonObject... establishments) throws JMSException {
        sendRecordCommand(hearingId, hearingDay, establishments);
    }

    private void sendRecordCommand(final UUID targetHearingId, final LocalDate hearingDay, final JsonObject... establishments) throws JMSException {
        final var list = createArrayBuilder();
        for (final JsonObject establishment : establishments) {
            list.add(establishment);
        }
        final JsonObject payload = createObjectBuilder()
                .add("hearingId", targetHearingId.toString())
                .add("hearingDay", hearingDay.toString())
                .add("establishments", list)
                .build();
        final String json = envelopeFrom(metadataWithRandomUUID(COMMAND).withUserId(userId.toString()).build(), payload)
                .asJsonObject().toString();

        final ActiveMQConnectionFactory factory = new ActiveMQConnectionFactory("tcp://" + HOST + ":61616");
        try (javax.jms.Connection connection = factory.createConnection();
             Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
             MessageProducer producer = session.createProducer(new ActiveMQQueue(COMMAND_HANDLER_QUEUE))) {
            final TextMessage message = session.createTextMessage(json);
            message.setStringProperty("CPPNAME", COMMAND);
            producer.send(message);
        }
    }

    private void awaitRows(final UUID personId, final List<String> expected) {
        await().atMost(30, SECONDS).pollInterval(1, SECONDS)
                .until(() -> rowsFor(hearingId, personId).equals(expected));
    }

    private List<String> rowsFor(final UUID targetHearingId, final UUID personId) throws SQLException {
        final List<String> rows = new ArrayList<>();
        try (Connection connection = testJdbcConnectionProvider.getViewStoreConnection("hearing");
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT hearing_date, establishment FROM ha_hearing_day_custodial_establishment "
                             + "WHERE hearing_id = ? AND person_id = ? ORDER BY hearing_date")) {
            statement.setObject(1, targetHearingId);
            statement.setObject(2, personId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rows.add(resultSet.getDate("hearing_date").toLocalDate() + "=" + resultSet.getString("establishment"));
                }
            }
        }
        return rows;
    }
}
