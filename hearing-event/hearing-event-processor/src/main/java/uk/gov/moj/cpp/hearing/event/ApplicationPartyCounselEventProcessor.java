package uk.gov.moj.cpp.hearing.event;

import static org.slf4j.LoggerFactory.getLogger;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.justice.services.core.enveloper.Enveloper.envelop;

import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;

import javax.inject.Inject;

import org.slf4j.Logger;

/**
 * Publishes applicant and respondent counsel changes, and the completion of a counsel check-in, to other
 * contexts and to the check-in page (CAD-2010).
 */
@ServiceComponent(EVENT_PROCESSOR)
public class ApplicationPartyCounselEventProcessor {

    private static final Logger LOGGER = getLogger(ApplicationPartyCounselEventProcessor.class);

    @Inject
    private Sender sender;

    @Handles("hearing.counsel-check-in-recorded")
    public void publishCounselCheckInRecorded(final JsonEnvelope event) {
        publish(event, "public.hearing.counsel-check-in-recorded");
    }

    @Handles("hearing.applicant-counsel-added")
    public void publishApplicantCounselAdded(final JsonEnvelope event) {
        publish(event, "public.hearing.applicant-counsel-added");
    }

    @Handles("hearing.applicant-counsel-updated")
    public void publishApplicantCounselUpdated(final JsonEnvelope event) {
        publish(event, "public.hearing.applicant-counsel-updated");
    }

    @Handles("hearing.applicant-counsel-removed")
    public void publishApplicantCounselRemoved(final JsonEnvelope event) {
        publish(event, "public.hearing.applicant-counsel-removed");
    }

    @Handles("hearing.respondent-counsel-added")
    public void publishRespondentCounselAdded(final JsonEnvelope event) {
        publish(event, "public.hearing.respondent-counsel-added");
    }

    @Handles("hearing.respondent-counsel-updated")
    public void publishRespondentCounselUpdated(final JsonEnvelope event) {
        publish(event, "public.hearing.respondent-counsel-updated");
    }

    @Handles("hearing.respondent-counsel-removed")
    public void publishRespondentCounselRemoved(final JsonEnvelope event) {
        publish(event, "public.hearing.respondent-counsel-removed");
    }

    private void publish(final JsonEnvelope event, final String publicEventName) {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("{} event received {}", event.metadata().name(), event.toObfuscatedDebugString());
        }

        sender.send(envelop(event.payloadAsJsonObject())
                .withName(publicEventName)
                .withMetadataFrom(event));
    }
}
