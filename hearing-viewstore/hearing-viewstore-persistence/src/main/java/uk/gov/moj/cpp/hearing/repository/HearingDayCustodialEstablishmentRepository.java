package uk.gov.moj.cpp.hearing.repository;

import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishment;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishmentKey;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaDelete;
import javax.persistence.criteria.Path;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;

import org.apache.deltaspike.data.api.AbstractEntityRepository;
import org.apache.deltaspike.data.api.Query;
import org.apache.deltaspike.data.api.QueryParam;
import org.apache.deltaspike.data.api.Repository;

@Repository(forEntity = HearingDayCustodialEstablishment.class)
public abstract class HearingDayCustodialEstablishmentRepository
        extends AbstractEntityRepository<HearingDayCustodialEstablishment, HearingDayCustodialEstablishmentKey> {

    /**
     * Every row of one hearing (each person on each day). Served by the primary key index, whose
     * leading column is {@code hearing_id}.
     */
    @Query(value = "SELECT e FROM HearingDayCustodialEstablishment e WHERE e.id.hearingId = :hearingId")
    public abstract List<HearingDayCustodialEstablishment> findByHearingId(@QueryParam("hearingId") final UUID hearingId);

    /**
     * Deletes exactly the given rows in one statement. Each key is matched by equality on all
     * three primary-key columns and the keys are OR-ed together, so only the listed
     * (hearing, person, date) combinations are removed. Unlike independent IN lists, it never
     * cross-matches one person with another person's date.
     */
    public void deleteByKeys(final Collection<HearingDayCustodialEstablishmentKey> keys) {
        if (keys == null || keys.isEmpty()) {
            return;
        }

        final CriteriaBuilder builder = entityManager().getCriteriaBuilder();
        final CriteriaDelete<HearingDayCustodialEstablishment> delete = builder.createCriteriaDelete(HearingDayCustodialEstablishment.class);
        final Root<HearingDayCustodialEstablishment> root = delete.from(HearingDayCustodialEstablishment.class);
        final Path<HearingDayCustodialEstablishmentKey> id = root.get("id");

        final Predicate[] keyMatches = keys.stream()
                .map(key -> builder.and(
                        builder.equal(id.get("hearingId"), key.getHearingId()),
                        builder.equal(id.get("personId"), key.getPersonId()),
                        builder.equal(id.get("hearingDate"), key.getHearingDate())))
                .toArray(Predicate[]::new);

        delete.where(builder.or(keyMatches));
        entityManager().createQuery(delete).executeUpdate();
    }
}
