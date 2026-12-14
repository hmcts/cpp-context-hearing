package uk.gov.moj.cpp.hearing.event;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.verify;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.framework.api.JsonObjectConvertersFactory;

import java.util.UUID;

import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HearingDayCustodialEstablishmentRecordedEventProcessorTest {

    @Mock
    private Sender sender;

    @Spy
    private JsonObjectToObjectConverter jsonObjectToObjectConverter = new JsonObjectConvertersFactory().jsonObjectToObjectConverter();

    @Captor
    private ArgumentCaptor<JsonEnvelope> envelopeCaptor;

    @InjectMocks
    private HearingDayCustodialEstablishmentRecordedEventProcessor processor;

    private final UUID hearingId = randomUUID();
    private final UUID defendantId = randomUUID();
    private final UUID subjectId = randomUUID();

    /**
     * The payload is the full state the event carries, not only what this share recorded: the
     * subject's day-1 value was recorded by an earlier share.
     */
    @Test
    void shouldPublishTheFullStateWithTheHearingId() {
        final JsonEnvelope event = event(createObjectBuilder()
                .add("hearingId", hearingId.toString())
                .add("hearingDay", "2026-12-14")
                .add("establishments", createArrayBuilder()
                        .add(createObjectBuilder()
                                .add("personId", defendantId.toString())
                                .add("establishment", "HMP Brixton")
                                .add("hearingDates", createArrayBuilder().add("2026-12-14").add("2026-12-15"))))
                .add("hearingDayCustodialEstablishments", createArrayBuilder()
                        .add(item(defendantId, "2026-12-14", "HMP Brixton"))
                        .add(item(defendantId, "2026-12-15", "HMP Brixton"))
                        .add(item(subjectId, "2026-12-13", "Broadmoor Hospital"))));

        final JsonObject payload = publishedPayload(event);
        assertThat(payload.getString("hearingId"), is(hearingId.toString()));
        assertThat(payload.containsKey("hearingDay"), is(false));

        final JsonArray items = payload.getJsonArray("hearingDayCustodialEstablishments");
        assertThat(items.size(), is(3));
        assertItem(items.getJsonObject(0), defendantId, "2026-12-14", "HMP Brixton");
        assertItem(items.getJsonObject(1), defendantId, "2026-12-15", "HMP Brixton");
        assertItem(items.getJsonObject(2), subjectId, "2026-12-13", "Broadmoor Hospital");
    }

    @Test
    void shouldPublishTheHearingIdOnlyWhenTheHearingHasNoEstablishment() {
        final JsonObject payload = publishedPayload(event(createObjectBuilder()
                .add("hearingId", hearingId.toString())
                .add("hearingDay", "2026-12-14")
                .add("establishments", createArrayBuilder())
                .add("hearingDayCustodialEstablishments", createArrayBuilder())));

        assertThat(payload.getString("hearingId"), is(hearingId.toString()));
        assertThat(payload.containsKey("hearingDayCustodialEstablishments"), is(false));
    }

    private static JsonEnvelope event(final JsonObjectBuilder payload) {
        return envelopeFrom(metadataWithRandomUUID("hearing.events.hearing-day-custodial-establishment-recorded"), payload.build());
    }

    private static JsonObjectBuilder item(final UUID personId, final String hearingDate, final String establishment) {
        return createObjectBuilder().add("personId", personId.toString()).add("hearingDate", hearingDate).add("establishment", establishment);
    }

    private JsonObject publishedPayload(final JsonEnvelope event) {
        processor.hearingDayCustodialEstablishmentRecorded(event);

        verify(sender).send(envelopeCaptor.capture());
        final JsonEnvelope sent = envelopeCaptor.getValue();
        assertThat(sent.metadata().name(), is("public.hearing.hearing-day-custodial-establishment-recorded"));
        return sent.payloadAsJsonObject();
    }

    private static void assertItem(final JsonObject item, final UUID personId, final String hearingDate, final String establishment) {
        assertThat(item.size(), is(3));
        assertThat(item.getString("personId"), is(personId.toString()));
        assertThat(item.getString("hearingDate"), is(hearingDate));
        assertThat(item.getString("establishment"), is(establishment));
    }
}
