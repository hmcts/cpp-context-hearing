package uk.gov.moj.cpp.hearing.it;

import static java.util.UUID.randomUUID;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataOf;
import static uk.gov.moj.cpp.hearing.it.Queries.getHearingPollForMatch;
import static uk.gov.moj.cpp.hearing.it.UseCases.initiateHearingWithoutBreachApplication;
import static uk.gov.moj.cpp.hearing.test.CommandHelpers.h;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.minimumInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.utils.QueueUtil.getPublicTopicInstance;
import static uk.gov.moj.cpp.hearing.utils.QueueUtil.sendMessage;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.moj.cpp.hearing.command.initiate.ExtendHearingCommand;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDetailsResponse;
import uk.gov.moj.cpp.hearing.test.HearingFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.jms.JMSException;
import jakarta.jms.MessageProducer;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.junit.jupiter.api.Test;

/**
 * One extend-hearing command raises two events on two different streams: hearing.events.hearing-extended
 * (on the hearing stream) and hearing.events.registered-hearing-against-application (on the application
 * stream). Both listeners insert the same ha_hearing_application row, and the framework only serialises
 * events within a single stream, so the two inserts can overlap. Neither may fail on
 * pk_ha_hearing_application: a hearing-extended taken from the event buffer is not retried, which leaves
 * the hearing's view store stuck.
 *
 * The overlap is a matter of timing, so several hearings are each extended with a burst of breach applications.
 */
public class ExtendHearingConcurrentApplicationsIT extends AbstractIT {

    private static final String BREACH_APPLICATIONS_TO_BE_ADDED = "public.progression.breach-applications-to-be-added-to-hearing";
    private static final String HEARING_EXTENDED = "public.progression.events.hearing-extended";

    private static final int HEARINGS = Integer.getInteger("extendHearing.hearings", 5);
    private static final int APPLICATIONS_PER_HEARING = Integer.getInteger("extendHearing.applications", 20);

    private static final String LINKED_APPLICATIONS_SQL = "SELECT count(*) FROM ha_hearing_application WHERE hearing_id = ?";

    private static final String STREAM_ERRORS_SQL = """
            SELECT e.event_name, e.position_in_stream, s.position, s.latest_known_position, e.cause_message
            FROM stream_error e
            JOIN stream_status s ON s.stream_error_id = e.id
            WHERE e.component = 'EVENT_LISTENER' AND e.stream_id = ?""";

    private static final String STREAM_UP_TO_DATE_SQL = """
            SELECT count(*) FROM stream_status
            WHERE component = 'EVENT_LISTENER' AND stream_id = ? AND is_up_to_date AND stream_error_id IS NULL""";

    @Test
    public void shouldLinkEveryApplicationWhenHearingIsExtendedWithManyApplicationsAtOnce() throws Exception {
        final List<UUID> hearingIds = Stream.generate(this::createHearingWithoutApplications).limit(HEARINGS).toList();
        final List<UUID> applicationIds = new ArrayList<>();

        for (final UUID hearingId : hearingIds) {
            applicationIds.addAll(extendWithBreachApplications(hearingId));
        }

        final List<UUID> streamIds = Stream.concat(hearingIds.stream(), applicationIds.stream()).toList();

        await("every stream processed without error, and every application linked to its hearing")
                .atMost(90, SECONDS)
                .pollInterval(500, MILLISECONDS)
                .until(() -> findProblems(hearingIds, streamIds), is(List.of()));
    }

    private UUID createHearingWithoutApplications() {
        final UUID hearingId = h(initiateHearingWithoutBreachApplication(getRequestSpec(), minimumInitiateHearingTemplate())).getHearingId();

        // The hearing must already be in the view store, as it is when an existing hearing is extended.
        getHearingPollForMatch(hearingId, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingId))));
        return hearingId;
    }

    private List<UUID> extendWithBreachApplications(final UUID hearingId) throws JsonProcessingException, JMSException {
        final List<UUID> applicationIds = Stream.generate(UUID::randomUUID).limit(APPLICATIONS_PER_HEARING).toList();
        final JsonArrayBuilder breachedApplications = createArrayBuilder();
        applicationIds.forEach(id -> breachedApplications.add(id.toString()));

        // Built before anything is sent, so that the messages go out as close together as possible.
        final List<JsonObject> extensions = new ArrayList<>();
        for (final UUID applicationId : applicationIds) {
            extensions.add(extension(hearingId, applicationId));
        }
        try (final MessageProducer producer = getPublicTopicInstance().createProducer()) {
            publish(producer, BREACH_APPLICATIONS_TO_BE_ADDED, createObjectBuilder()
                    .add("hearingId", hearingId.toString())
                    .add("breachedApplications", breachedApplications)
                    .build());
            extensions.forEach(extension -> publish(producer, HEARING_EXTENDED, extension));
        }

        return applicationIds;
    }

    private JsonObject extension(final UUID hearingId, final UUID applicationId) throws JsonProcessingException {
        final CourtApplication courtApplication = new HearingFactory().courtApplication().build();
        courtApplication.setId(applicationId);

        final ExtendHearingCommand command = new ExtendHearingCommand();
        command.setHearingId(hearingId);
        command.setCourtApplication(courtApplication);
        return Utilities.JsonUtil.objectToJsonObject(command);
    }

    private void publish(final MessageProducer producer, final String eventName, final JsonObject payload) {
        sendMessage(producer, eventName, payload, metadataOf(randomUUID(), eventName).withUserId(randomUUID().toString()).build());
    }

    /** Described rather than counted, so that a timeout reports which streams are stuck and why. */
    private List<String> findProblems(final List<UUID> hearingIds, final List<UUID> streamIds) throws SQLException {
        final List<String> problems = new ArrayList<>();
        try (final Connection connection = testJdbcConnectionProvider.getViewStoreConnection("hearing")) {
            for (final UUID hearingId : hearingIds) {
                final long linked = count(connection, LINKED_APPLICATIONS_SQL, hearingId);
                if (linked != APPLICATIONS_PER_HEARING) {
                    problems.add("hearing %s has %d of %d applications linked".formatted(hearingId, linked, APPLICATIONS_PER_HEARING));
                }
            }
            for (final UUID streamId : streamIds) {
                if (count(connection, STREAM_UP_TO_DATE_SQL, streamId) == 0) {
                    problems.add("stream %s is not up to date %s".formatted(streamId, streamErrors(connection, streamId)));
                }
            }
        }
        return problems;
    }

    private long count(final Connection connection, final String sql, final UUID id) throws SQLException {
        try (final PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            try (final ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getLong(1);
            }
        }
    }

    private List<String> streamErrors(final Connection connection, final UUID streamId) throws SQLException {
        final List<String> errors = new ArrayList<>();
        try (final PreparedStatement statement = connection.prepareStatement(STREAM_ERRORS_SQL)) {
            statement.setObject(1, streamId);
            try (final ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    errors.add("%s failed at position %d (stream at %d of %d): %s".formatted(
                            resultSet.getString("event_name"), resultSet.getLong("position_in_stream"),
                            resultSet.getLong("position"), resultSet.getLong("latest_known_position"),
                            resultSet.getString("cause_message")));
                }
            }
        }
        return errors;
    }
}
