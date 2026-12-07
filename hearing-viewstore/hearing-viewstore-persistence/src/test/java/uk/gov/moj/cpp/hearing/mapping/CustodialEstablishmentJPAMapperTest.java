package uk.gov.moj.cpp.hearing.mapping;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static uk.gov.justice.core.courts.CustodialEstablishment.custodialEstablishment;

import uk.gov.moj.cpp.hearing.persist.entity.ha.CustodialEstablishment;

import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

class CustodialEstablishmentJPAMapperTest {

    private static final ZonedDateTime LAST_UPDATED = ZonedDateTime.of(2026, 3, 1, 9, 15, 30, 0, UTC);

    private final CustodialEstablishmentJPAMapper mapper = new CustodialEstablishmentJPAMapper();

    @Test
    void shouldMapAllFieldsIncludingLastUpdatedToJPA() {
        final uk.gov.justice.core.courts.CustodialEstablishment pojo = custodialEstablishment()
                .withId(randomUUID())
                .withName("HMP Belmarsh")
                .withCustody("Prison")
                .withLastUpdated(LAST_UPDATED)
                .build();

        final CustodialEstablishment entity = mapper.toJPA(pojo);

        assertThat(entity.getId(), is(pojo.getId()));
        assertThat(entity.getName(), is("HMP Belmarsh"));
        assertThat(entity.getCustody(), is("Prison"));
        assertThat(entity.getLastUpdated(), is(LAST_UPDATED));
    }

    @Test
    void shouldMapAllFieldsIncludingLastUpdatedFromJPA() {
        final CustodialEstablishment entity = new CustodialEstablishment()
                .setId(randomUUID())
                .setName("HMP Belmarsh")
                .setCustody("Prison")
                .setLastUpdated(LAST_UPDATED);

        final uk.gov.justice.core.courts.CustodialEstablishment pojo = mapper.fromJPA(entity);

        assertThat(pojo.getId(), is(entity.getId()));
        assertThat(pojo.getName(), is("HMP Belmarsh"));
        assertThat(pojo.getCustody(), is("Prison"));
        assertThat(pojo.getLastUpdated(), is(LAST_UPDATED));
    }

    @Test
    void shouldLeaveLastUpdatedEmptyWhenTheEstablishmentHasNoDate() {
        final uk.gov.justice.core.courts.CustodialEstablishment undated = custodialEstablishment()
                .withId(randomUUID())
                .withName("HMP Belmarsh")
                .withCustody("Prison")
                .build();

        assertThat(mapper.toJPA(undated).getLastUpdated(), is(nullValue()));
        assertThat(mapper.fromJPA(mapper.toJPA(undated)).getLastUpdated(), is(nullValue()));
    }

    @Test
    void shouldReturnNullForNullInput() {
        assertThat(mapper.toJPA(null), is(nullValue()));
        assertThat(mapper.fromJPA(null), is(nullValue()));
    }
}
