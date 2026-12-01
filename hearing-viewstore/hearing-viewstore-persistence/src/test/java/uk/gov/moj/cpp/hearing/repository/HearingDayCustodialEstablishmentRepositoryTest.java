package uk.gov.moj.cpp.hearing.repository;

import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;

import uk.gov.justice.services.test.utils.persistence.BaseTransactionalTest;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishment;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishmentKey;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import javax.inject.Inject;
import javax.transaction.UserTransaction;

import org.apache.deltaspike.testcontrol.api.junit.CdiTestRunner;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(CdiTestRunner.class)
public class HearingDayCustodialEstablishmentRepositoryTest extends BaseTransactionalTest {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_2 = DAY_1.plusDays(1);

    @Inject
    private HearingDayCustodialEstablishmentRepository repository;

    @Inject
    private UserTransaction userTx;

    /** A hand-written bulk delete runs inside the caller's transaction, as in the listener. */
    private void deleteInTransaction(final List<HearingDayCustodialEstablishmentKey> keys) throws Exception {
        userTx.begin();
        try {
            repository.deleteByKeys(keys);
            userTx.commit();
        } catch (final Exception e) {
            userTx.rollback();
            throw e;
        }
    }

    private HearingDayCustodialEstablishmentKey save(final UUID hearingId, final UUID personId, final LocalDate date, final String establishment) {
        final HearingDayCustodialEstablishmentKey key = new HearingDayCustodialEstablishmentKey(hearingId, personId, date);
        repository.save(new HearingDayCustodialEstablishment(key, establishment));
        return key;
    }

    @Test
    public void findsEveryRowOfOneHearingOnly() {
        final UUID hearingId = randomUUID();
        final UUID otherHearingId = randomUUID();
        final UUID personA = randomUUID();
        final UUID personB = randomUUID();

        final HearingDayCustodialEstablishmentKey a1 = save(hearingId, personA, DAY_1, "HMP Example");
        final HearingDayCustodialEstablishmentKey a2 = save(hearingId, personA, DAY_2, "HMP Example");
        final HearingDayCustodialEstablishmentKey b1 = save(hearingId, personB, DAY_1, "HMP Sample");
        save(otherHearingId, personA, DAY_1, "HMP Other");

        final List<HearingDayCustodialEstablishment> rows = repository.findByHearingId(hearingId);

        assertThat(rows.size(), is(3));
        assertThat(rows.stream().map(HearingDayCustodialEstablishment::getId).toList(), containsInAnyOrder(a1, a2, b1));
    }

    /**
     * Deleting (A, day 1) and (B, day 2) must not touch (A, day 2) or (B, day 1): independent IN
     * lists would cross-match them, exact key matching must not.
     */
    @Test
    public void deletesExactlyTheGivenKeysWithoutCrossMatching() throws Exception {
        final UUID hearingId = randomUUID();
        final UUID personA = randomUUID();
        final UUID personB = randomUUID();

        final HearingDayCustodialEstablishmentKey a1 = save(hearingId, personA, DAY_1, "HMP Example");
        final HearingDayCustodialEstablishmentKey a2 = save(hearingId, personA, DAY_2, "HMP Example");
        final HearingDayCustodialEstablishmentKey b1 = save(hearingId, personB, DAY_1, "HMP Sample");
        final HearingDayCustodialEstablishmentKey b2 = save(hearingId, personB, DAY_2, "HMP Sample");
        final HearingDayCustodialEstablishmentKey other = save(randomUUID(), personA, DAY_1, "HMP Other");

        deleteInTransaction(List.of(a1, b2));

        assertThat(repository.findByHearingId(hearingId).stream().map(HearingDayCustodialEstablishment::getId).toList(),
                containsInAnyOrder(a2, b1));
        assertThat(repository.findBy(other).getEstablishment(), is("HMP Other"));
    }

    @Test
    public void deletesNothingForNoKeys() throws Exception {
        final UUID hearingId = randomUUID();
        final HearingDayCustodialEstablishmentKey key = save(hearingId, randomUUID(), DAY_1, "HMP Example");

        deleteInTransaction(List.of());

        assertThat(repository.findByHearingId(hearingId).stream().map(HearingDayCustodialEstablishment::getId).toList(),
                containsInAnyOrder(key));
    }

    @Test
    public void deletesNothingForNullKeys() throws Exception {
        final UUID hearingId = randomUUID();
        final HearingDayCustodialEstablishmentKey key = save(hearingId, randomUUID(), DAY_1, "HMP Example");

        deleteInTransaction(null);

        assertThat(repository.findByHearingId(hearingId).stream().map(HearingDayCustodialEstablishment::getId).toList(),
                containsInAnyOrder(key));
    }

    @Test
    public void findsARowByItsFullKey() {
        final HearingDayCustodialEstablishmentKey key = save(randomUUID(), randomUUID(), DAY_1, "HMP Example");

        final HearingDayCustodialEstablishment row = repository.findBy(key);

        assertThat(row.getEstablishment(), is("HMP Example"));
    }
}
