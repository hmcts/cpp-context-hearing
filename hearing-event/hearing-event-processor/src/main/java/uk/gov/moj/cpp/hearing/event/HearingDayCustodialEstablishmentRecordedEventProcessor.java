package uk.gov.moj.cpp.hearing.event;

import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.domain.event.HearingDayCustodialEstablishmentRecorded;

import javax.inject.Inject;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObjectBuilder;

/**
 * Publishes the hearing's full custodial establishment state after a multi-day hearing share: the
 * hearing id and one item per person per hearing date, in the shape the hearing query returns
 * them ({@code hearingDayCustodialEstablishments}). These are the rows the event listener leaves
 * in the view store, so a consumer can replace what it holds for the hearing. When the hearing has
 * none, the list is left out and only the hearing id is sent.
 */
@ServiceComponent(EVENT_PROCESSOR)
public class HearingDayCustodialEstablishmentRecordedEventProcessor {

    static final String PUBLIC_EVENT_NAME = "public.hearing.hearing-day-custodial-establishment-recorded";

    @Inject
    private Sender sender;

    @Inject
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @Handles("hearing.events.hearing-day-custodial-establishment-recorded")
    public void hearingDayCustodialEstablishmentRecorded(final JsonEnvelope event) {
        final HearingDayCustodialEstablishmentRecorded recorded =
                jsonObjectToObjectConverter.convert(event.payloadAsJsonObject(), HearingDayCustodialEstablishmentRecorded.class);

        final JsonObjectBuilder payload = createObjectBuilder().add("hearingId", recorded.getHearingId().toString());
        // Left out when the hearing has no custodial establishment.
        if (!recorded.getHearingDayCustodialEstablishments().isEmpty()) {
            final JsonArrayBuilder establishments = createArrayBuilder();
            recorded.getHearingDayCustodialEstablishments().forEach(details -> establishments.add(createObjectBuilder()
                    .add("personId", details.getPersonId().toString())
                    .add("hearingDate", details.getHearingDate().toString())
                    .add("establishment", details.getEstablishment())));
            payload.add("hearingDayCustodialEstablishments", establishments);
        }

        sender.send(envelopeFrom(metadataFrom(event.metadata()).withName(PUBLIC_EVENT_NAME), payload.build()));
    }
}
