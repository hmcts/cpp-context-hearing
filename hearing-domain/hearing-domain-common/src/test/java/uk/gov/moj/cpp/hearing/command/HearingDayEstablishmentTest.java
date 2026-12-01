package uk.gov.moj.cpp.hearing.command;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;

import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * The property names are a wire contract with
 * {@code hearing.command.record-hearing-day-custodial-establishment.json}, which is
 * {@code additionalProperties: false}. The round-trip tests use the framework's object mapper so
 * they serialise exactly as the service does.
 */
class HearingDayEstablishmentTest {

    private final ObjectMapper mapper = new ObjectMapperProducer().objectMapper();

    private final UUID personId = randomUUID();
    private final UUID applicationId = randomUUID();

    @Test
    void shouldExposeAllValuesGivenToTheConstructor() {
        final HearingDayEstablishment establishment = new HearingDayEstablishment(personId, "HMP Example", applicationId);

        assertThat(establishment.getPersonId(), is(personId));
        assertThat(establishment.getEstablishment(), is("HMP Example"));
        assertThat(establishment.getApplicationId(), is(applicationId));
    }

    @Test
    void shouldRoundTripWithTheSchemaPropertyNames() throws Exception {
        final String json = mapper.writeValueAsString(new HearingDayEstablishment(personId, "HMP Example", applicationId));

        final JsonNode node = mapper.readTree(json);
        assertThat(node.get("personId").asText(), is(personId.toString()));
        assertThat(node.get("establishment").asText(), is("HMP Example"));
        assertThat(node.get("applicationId").asText(), is(applicationId.toString()));
        assertThat(mapper.readValue(json, HearingDayEstablishment.class),
                is(new HearingDayEstablishment(personId, "HMP Example", applicationId)));
    }

    /**
     * A case defendant has no application id. It must be left out of the payload, not sent as
     * null, and read back as null.
     */
    @Test
    void shouldOmitAnAbsentApplicationId() throws Exception {
        final String json = mapper.writeValueAsString(new HearingDayEstablishment(personId, "HMP Example", null));

        assertThat(mapper.readTree(json).has("applicationId"), is(false));
        assertThat(mapper.readValue(json, HearingDayEstablishment.class).getApplicationId(), is(nullValue()));
    }

    @Test
    void shouldBeEqualOnlyWhenEveryFieldMatches() {
        final HearingDayEstablishment establishment = new HearingDayEstablishment(personId, "HMP Example", applicationId);
        final HearingDayEstablishment same = new HearingDayEstablishment(personId, "HMP Example", applicationId);

        assertThat(establishment, is(establishment));
        assertThat(establishment, is(same));
        assertThat(establishment.hashCode(), is(same.hashCode()));
        assertThat(establishment, is(not(new HearingDayEstablishment(randomUUID(), "HMP Example", applicationId))));
        assertThat(establishment, is(not(new HearingDayEstablishment(personId, "HMP Other", applicationId))));
        assertThat(establishment, is(not(new HearingDayEstablishment(personId, "HMP Example", null))));
        assertThat(establishment.equals(null), is(false));
        assertThat(establishment.equals("HMP Example"), is(false));
    }
}
