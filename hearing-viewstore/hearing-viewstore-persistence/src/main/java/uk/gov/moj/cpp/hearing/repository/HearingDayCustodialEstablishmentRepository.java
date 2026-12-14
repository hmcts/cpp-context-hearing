package uk.gov.moj.cpp.hearing.repository;

import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishment;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishmentKey;

import java.util.List;
import java.util.UUID;

import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaDelete;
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
     * Deletes every row of one hearing in one statement.
     */
    public void deleteByHearingId(final UUID hearingId) {
        final CriteriaBuilder builder = entityManager().getCriteriaBuilder();
        final CriteriaDelete<HearingDayCustodialEstablishment> delete = builder.createCriteriaDelete(HearingDayCustodialEstablishment.class);
        final Root<HearingDayCustodialEstablishment> root = delete.from(HearingDayCustodialEstablishment.class);
        delete.where(builder.equal(root.get("id").get("hearingId"), hearingId));
        entityManager().createQuery(delete).executeUpdate();
    }
}
