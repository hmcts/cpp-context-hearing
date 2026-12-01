package uk.gov.moj.cpp.hearing.command;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;

import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * The event item of {@code hearing.events.hearing-day-custodial-establishment-recorded}. Its
 * property names are a wire contract with the listener's event schema.
 */
class RecordedHearingDayEstablishmentTest {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_2 = DAY_1.plusDays(1);

    private final ObjectMapper mapper = new ObjectMapperProducer().objectMapper();

    private final UUID personId = randomUUID();
    private final UUID applicationId = randomUUID();

    @Test
    void shouldExposeAllValuesGivenToTheConstructor() {
        final RecordedHearingDayEstablishment recorded =
                new RecordedHearingDayEstablishment(personId, "HMP Example", applicationId, List.of(DAY_1, DAY_2));

        assertThat(recorded.getPersonId(), is(personId));
        assertThat(recorded.getEstablishment(), is("HMP Example"));
        assertThat(recorded.getApplicationId(), is(applicationId));
        assertThat(recorded.getHearingDates(), contains(DAY_1, DAY_2));
    }

    @Test
    void shouldNotBeChangedThroughTheGivenOrReturnedDates() {
        final List<LocalDate> dates = new ArrayList<>(List.of(DAY_1));
        final RecordedHearingDayEstablishment recorded =
                new RecordedHearingDayEstablishment(personId, "HMP Example", null, dates);

        dates.add(DAY_2);

        assertThat(recorded.getHearingDates(), contains(DAY_1));
        assertThrows(UnsupportedOperationException.class, () -> recorded.getHearingDates().add(DAY_2));
    }

    @Test
    void shouldRoundTripWithTheSchemaPropertyNamesAndIsoDates() throws Exception {
        final RecordedHearingDayEstablishment recorded =
                new RecordedHearingDayEstablishment(personId, "HMP Example", applicationId, List.of(DAY_1, DAY_2));

        final String json = mapper.writeValueAsString(recorded);

        final JsonNode node = mapper.readTree(json);
        assertThat(node.get("personId").asText(), is(personId.toString()));
        assertThat(node.get("establishment").asText(), is("HMP Example"));
        assertThat(node.get("applicationId").asText(), is(applicationId.toString()));
        assertThat(node.get("hearingDates").get(0).asText(), is("2026-12-01"));
        assertThat(node.get("hearingDates").get(1).asText(), is("2026-12-02"));
        assertThat(mapper.readValue(json, RecordedHearingDayEstablishment.class), is(recorded));
    }

    @Test
    void shouldOmitAnAbsentApplicationId() throws Exception {
        final String json = mapper.writeValueAsString(
                new RecordedHearingDayEstablishment(personId, "HMP Example", null, List.of(DAY_1)));

        assertThat(mapper.readTree(json).has("applicationId"), is(false));
    }

    @Test
    void shouldBeEqualOnlyWhenEveryFieldMatches() {
        final RecordedHearingDayEstablishment recorded =
                new RecordedHearingDayEstablishment(personId, "HMP Example", applicationId, List.of(DAY_1));
        final RecordedHearingDayEstablishment same =
                new RecordedHearingDayEstablishment(personId, "HMP Example", applicationId, List.of(DAY_1));

        assertThat(recorded, is(recorded));
        assertThat(recorded, is(same));
        assertThat(recorded.hashCode(), is(same.hashCode()));
        assertThat(recorded, is(not(new RecordedHearingDayEstablishment(randomUUID(), "HMP Example", applicationId, List.of(DAY_1)))));
        assertThat(recorded, is(not(new RecordedHearingDayEstablishment(personId, "HMP Other", applicationId, List.of(DAY_1)))));
        assertThat(recorded, is(not(new RecordedHearingDayEstablishment(personId, "HMP Example", null, List.of(DAY_1)))));
        assertThat(recorded, is(not(new RecordedHearingDayEstablishment(personId, "HMP Example", applicationId, List.of(DAY_2)))));
        assertThat(recorded.equals(null), is(false));
        assertThat(recorded.equals("HMP Example"), is(false));
    }
}
