package uk.gov.moj.cpp.hearing.query.view.response.hearingresponse;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * The property names are the {@code hearingDayCustodialEstablishments} items of
 * {@code hearing.get.hearing.json}. The round-trip tests use the framework's object mapper so they
 * serialise exactly as the query does, including {@code hearing.get.hearing-for-manage-hearing},
 * which reads the response back into {@link HearingDetailsResponse}.
 */
class HearingDayCustodialEstablishmentDetailsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    private final ObjectMapper mapper = new ObjectMapperProducer().objectMapper();
    private final UUID personId = randomUUID();

    @Test
    void shouldExposeAllValuesGivenToTheConstructor() {
        final HearingDayCustodialEstablishmentDetails details = new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Example");

        assertThat(details.getPersonId(), is(personId));
        assertThat(details.getHearingDate(), is(DAY));
        assertThat(details.getEstablishment(), is("HMP Example"));
    }

    @Test
    void shouldRoundTripWithTheSchemaPropertyNames() throws Exception {
        final String json = mapper.writeValueAsString(new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Example"));

        final JsonNode node = mapper.readTree(json);
        assertThat(node.get("personId").asText(), is(personId.toString()));
        assertThat(node.get("hearingDate").asText(), is("2026-12-01"));
        assertThat(node.get("establishment").asText(), is("HMP Example"));
        assertThat(mapper.readValue(json, HearingDayCustodialEstablishmentDetails.class),
                is(new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Example")));
    }

    @Test
    void shouldCarryTheListThroughTheHearingDetailsResponse() throws Exception {
        final HearingDayCustodialEstablishmentDetails details = new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Example");
        final HearingDetailsResponse response = new HearingDetailsResponse();
        response.setHearingDayCustodialEstablishments(List.of(details));

        final HearingDetailsResponse readBack = mapper.readValue(mapper.writeValueAsString(response), HearingDetailsResponse.class);

        assertThat(readBack.getHearingDayCustodialEstablishments(), contains(details));
    }

    @Test
    void shouldBeEqualOnlyWhenEveryValueIsEqual() {
        final HearingDayCustodialEstablishmentDetails details = new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Example");

        assertThat(details.equals(details), is(true));
        assertThat(details, is(new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Example")));
        assertThat(details.hashCode(), is(new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Example").hashCode()));
        assertThat(details, is(not(new HearingDayCustodialEstablishmentDetails(randomUUID(), DAY, "HMP Example"))));
        assertThat(details, is(not(new HearingDayCustodialEstablishmentDetails(personId, DAY.plusDays(1), "HMP Example"))));
        assertThat(details, is(not(new HearingDayCustodialEstablishmentDetails(personId, DAY, "HMP Sample"))));
        assertThat(details.equals(null), is(false));
        assertThat(details.equals("HMP Example"), is(false));
    }
}
