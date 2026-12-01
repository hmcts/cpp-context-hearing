package uk.gov.moj.cpp.hearing.command.handler;

import static uk.gov.justice.services.core.annotation.Component.COMMAND_HANDLER;

import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.eventsourcing.source.core.exception.EventStreamException;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.command.RecordHearingDayCustodialEstablishmentCommand;
import uk.gov.moj.cpp.hearing.domain.aggregate.HearingAggregate;

@ServiceComponent(COMMAND_HANDLER)
public class HearingDayCustodialEstablishmentCommandHandler extends AbstractCommandHandler {

    @Handles("hearing.command.record-hearing-day-custodial-establishment")
    public void recordHearingDayCustodialEstablishment(final JsonEnvelope envelope) throws EventStreamException {
        final RecordHearingDayCustodialEstablishmentCommand command =
                convertToObject(envelope, RecordHearingDayCustodialEstablishmentCommand.class);

        aggregate(HearingAggregate.class, command.getHearingId(), envelope,
                hearingAggregate -> hearingAggregate.recordHearingDayCustodialEstablishment(
                        command.getHearingId(), command.getHearingDay(), command.getEstablishments()));
    }
}
