package uk.gov.moj.cpp.hearing.domain.event;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class PleaUpsertTest {

    private static final UUID HEARING_ID = UUID.fromString("f417ca41-54be-43bf-bee1-bc3b7ee0db94");
    private static final UUID CLONED_FROM = UUID.fromString("5a76f73c-ba33-4172-91d8-9ac20d3b18e3");
    private static final UUID OFFENCE_ID = UUID.fromString("15579245-1734-48c5-a895-24b9ee2ef46d");

    @Test
    void storedPleaWithoutAnOriginatingHearingIsReadAsEnteredAtTheEventsHearing() throws Exception {
        final PleaUpsert event = read("""
                {"hearingId":"%s","pleaModel":{"offenceId":"%s",
                 "plea":{"offenceId":"%s","pleaDate":"2025-12-11","pleaValue":"GUILTY"}}}""".formatted(HEARING_ID, OFFENCE_ID, OFFENCE_ID));

        assertThat(event.getPleaModel().getPlea().getOriginatingHearingId(), is(HEARING_ID));
    }

    @Test
    void storedPleaKeepsItsOriginatingHearing() throws Exception {
        // a cloned plea re-submitted unchanged on a STAT DEC application offence keeps the hearing it was cloned from
        final PleaUpsert event = read("""
                {"hearingId":"%s","pleaModel":{"offenceId":"%s",
                 "plea":{"offenceId":"%s","originatingHearingId":"%s","pleaDate":"2025-12-11","pleaValue":"GUILTY"}}}"""
                .formatted(HEARING_ID, OFFENCE_ID, OFFENCE_ID, CLONED_FROM));

        assertThat(event.getPleaModel().getPlea().getOriginatingHearingId(), is(CLONED_FROM));
    }

    @Test
    void storedPleaUpsertWithoutAPleaIsRead() throws Exception {
        final PleaUpsert event = read("""
                {"hearingId":"%s","pleaModel":{"offenceId":"%s"}}""".formatted(HEARING_ID, OFFENCE_ID));

        assertThat(event.getHearingId(), is(HEARING_ID));
    }

    private static PleaUpsert read(final String json) throws Exception {
        return new ObjectMapperProducer().objectMapper().readValue(json, PleaUpsert.class);
    }
}
