package uk.gov.moj.cpp.hearing.command;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * The payload of {@code hearing.command.record-hearing-day-custodial-establishment}. The handler
 * converts the envelope into this class, so the property names must match the command schema.
 */
class RecordHearingDayCustodialEstablishmentCommandTest {

    private static final LocalDate HEARING_DAY = LocalDate.of(2026, 12, 1);

    private final ObjectMapper mapper = new ObjectMapperProducer().objectMapper();

    private final UUID hearingId = randomUUID();
    private final UUID defendantId = randomUUID();
    private final UUID subjectId = randomUUID();
    private final UUID applicationId = randomUUID();

    @Test
    void shouldExposeAllValuesGivenToTheConstructor() {
        final HearingDayEstablishment establishment = new HearingDayEstablishment(defendantId, "HMP Example", null);

        final RecordHearingDayCustodialEstablishmentCommand command =
                new RecordHearingDayCustodialEstablishmentCommand(hearingId, HEARING_DAY, List.of(establishment));

        assertThat(command.getHearingId(), is(hearingId));
        assertThat(command.getHearingDay(), is(HEARING_DAY));
        assertThat(command.getEstablishments(), contains(establishment));
    }

    @Test
    void shouldNotBeChangedThroughTheGivenOrReturnedEstablishments() {
        final HearingDayEstablishment first = new HearingDayEstablishment(defendantId, "HMP Example", null);
        final List<HearingDayEstablishment> establishments = new ArrayList<>(List.of(first));
        final RecordHearingDayCustodialEstablishmentCommand command =
                new RecordHearingDayCustodialEstablishmentCommand(hearingId, HEARING_DAY, establishments);

        establishments.add(new HearingDayEstablishment(subjectId, "HMP Other", applicationId));

        assertThat(command.getEstablishments(), contains(first));
        assertThrows(UnsupportedOperationException.class, () -> command.getEstablishments().add(first));
    }

    @Test
    void shouldDeserialiseFromTheCommandPayload() throws Exception {
        final String json = String.format("{\"hearingId\":\"%s\",\"hearingDay\":\"2026-12-01\",\"establishments\":["
                        + "{\"personId\":\"%s\",\"establishment\":\"HMP Example\"},"
                        + "{\"personId\":\"%s\",\"establishment\":\"HMP Other\",\"applicationId\":\"%s\"}]}",
                hearingId, defendantId, subjectId, applicationId);

        final RecordHearingDayCustodialEstablishmentCommand command =
                mapper.readValue(json, RecordHearingDayCustodialEstablishmentCommand.class);

        assertThat(command.getHearingId(), is(hearingId));
        assertThat(command.getHearingDay(), is(HEARING_DAY));
        assertThat(command.getEstablishments(), contains(
                new HearingDayEstablishment(defendantId, "HMP Example", null),
                new HearingDayEstablishment(subjectId, "HMP Other", applicationId)));
    }
}
