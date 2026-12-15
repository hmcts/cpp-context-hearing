package uk.gov.moj.cpp.hearing.event.listener;

import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.domain.event.HearingDayCustodialEstablishmentRecorded;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishment;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishmentKey;
import uk.gov.moj.cpp.hearing.repository.HearingDayCustodialEstablishmentRepository;

import javax.inject.Inject;
import javax.transaction.Transactional;

/**
 * Replaces every row of the hearing with the full state the event carries: one delete of all the
 * hearing's rows, then one insert per person per date.
 */
@ServiceComponent(EVENT_LISTENER)
public class HearingDayCustodialEstablishmentEventListener {

    @Inject
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @Inject
    private HearingDayCustodialEstablishmentRepository repository;

    @Transactional
    @Handles("hearing.events.hearing-day-custodial-establishment-recorded")
    public void hearingDayCustodialEstablishmentRecorded(final JsonEnvelope event) {
        final HearingDayCustodialEstablishmentRecorded recorded =
                jsonObjectToObjectConverter.convert(event.payloadAsJsonObject(), HearingDayCustodialEstablishmentRecorded.class);

        repository.deleteByHearingId(recorded.getHearingId());
        recorded.getHearingDayCustodialEstablishments().forEach(details -> repository.save(new HearingDayCustodialEstablishment(
                new HearingDayCustodialEstablishmentKey(recorded.getHearingId(), details.getPersonId(), details.getHearingDate()),
                details.getEstablishment())));
    }
}
