package uk.gov.moj.cpp.hearing.event.listener;

import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.command.RecordedHearingDayEstablishment;
import uk.gov.moj.cpp.hearing.domain.event.HearingDayCustodialEstablishmentRecorded;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishment;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishmentKey;
import uk.gov.moj.cpp.hearing.repository.HearingDayCustodialEstablishmentRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import javax.inject.Inject;
import javax.transaction.Transactional;

/**
 * Replaces the row of each person on each of that person's days listed in the event: one delete
 * of exactly those keys, then one insert per key. Rows for other days and other people of the hearing are left
 * untouched.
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

        final List<HearingDayCustodialEstablishment> rows = new ArrayList<>();
        for (final RecordedHearingDayEstablishment establishment : recorded.getEstablishments()) {
            for (final LocalDate hearingDate : establishment.getHearingDates()) {
                rows.add(new HearingDayCustodialEstablishment(
                        new HearingDayCustodialEstablishmentKey(recorded.getHearingId(), establishment.getPersonId(), hearingDate),
                        establishment.getEstablishment()));
            }
        }

        repository.deleteByKeys(rows.stream().map(HearingDayCustodialEstablishment::getId).toList());
        rows.forEach(repository::save);
    }
}
