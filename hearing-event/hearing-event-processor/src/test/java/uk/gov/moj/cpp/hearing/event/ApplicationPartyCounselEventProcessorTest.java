package uk.gov.moj.cpp.hearing.event;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.Mockito.verify;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMatcher.jsonEnvelope;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMetadataMatcher.metadata;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopePayloadMatcher.payloadIsJson;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;
import static uk.gov.moj.cpp.hearing.event.Framework5Fix.toJsonEnvelope;

import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.spi.DefaultEnvelope;

import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ApplicationPartyCounselEventProcessorTest {

    private static final String HEARING_ID = randomUUID().toString();

    @Mock
    private Sender sender;

    @Captor
    private ArgumentCaptor<DefaultEnvelope> envelopeArgumentCaptor;

    @InjectMocks
    private ApplicationPartyCounselEventProcessor processor;

    @Test
    void shouldPublishCounselCheckInRecorded() {
        assertPublished("hearing.counsel-check-in-recorded", "public.hearing.counsel-check-in-recorded", processor::publishCounselCheckInRecorded);
    }

    @Test
    void shouldPublishApplicantCounselAdded() {
        assertPublished("hearing.applicant-counsel-added", "public.hearing.applicant-counsel-added", processor::publishApplicantCounselAdded);
    }

    @Test
    void shouldPublishApplicantCounselUpdated() {
        assertPublished("hearing.applicant-counsel-updated", "public.hearing.applicant-counsel-updated", processor::publishApplicantCounselUpdated);
    }

    @Test
    void shouldPublishApplicantCounselRemoved() {
        assertPublished("hearing.applicant-counsel-removed", "public.hearing.applicant-counsel-removed", processor::publishApplicantCounselRemoved);
    }

    @Test
    void shouldPublishRespondentCounselAdded() {
        assertPublished("hearing.respondent-counsel-added", "public.hearing.respondent-counsel-added", processor::publishRespondentCounselAdded);
    }

    @Test
    void shouldPublishRespondentCounselUpdated() {
        assertPublished("hearing.respondent-counsel-updated", "public.hearing.respondent-counsel-updated", processor::publishRespondentCounselUpdated);
    }

    @Test
    void shouldPublishRespondentCounselRemoved() {
        assertPublished("hearing.respondent-counsel-removed", "public.hearing.respondent-counsel-removed", processor::publishRespondentCounselRemoved);
    }

    private void assertPublished(final String privateEventName, final String publicEventName, final Consumer<JsonEnvelope> handler) {
        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID(privateEventName),
                createObjectBuilder().add("hearingId", HEARING_ID).build());

        handler.accept(event);

        verify(sender).send(envelopeArgumentCaptor.capture());
        assertThat(toJsonEnvelope(envelopeArgumentCaptor.getValue()), jsonEnvelope(
                metadata().withName(publicEventName),
                payloadIsJson(withJsonPath("$.hearingId", is(HEARING_ID)))));
    }
}
