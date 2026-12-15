package uk.gov.moj.cpp.hearing.repository;

import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingApplication;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingApplicationKey;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Target;

import java.util.List;
import java.util.UUID;

import javax.transaction.Transactional;

import org.apache.deltaspike.data.api.AbstractEntityRepository;
import org.apache.deltaspike.data.api.Query;
import org.apache.deltaspike.data.api.QueryParam;
import org.apache.deltaspike.data.api.Repository;


@Repository(forEntity = HearingApplication.class)
public abstract class HearingApplicationRepository extends AbstractEntityRepository<HearingApplication, HearingApplicationKey> {

    @Query(value = "from HearingApplication ha where ha.id.applicationId = :applicationId")
    public abstract List<HearingApplication> findByApplicationId(@QueryParam("applicationId") final UUID applicationId);

    /**
     * Inserts a link row between a court application and a hearing.
     * Uses PostgreSQL's ON CONFLICT DO NOTHING so concurrent event redeliveries
     * are handled atomically by the database without throwing a duplicate-key exception
     * or leaving the JDBC connection in an error state.
     */
    @Transactional
    public void insertIfAbsent(final UUID applicationId, final UUID hearingId) {
        entityManager()
                .createNativeQuery(
                        "INSERT INTO ha_hearing_application (application_id, hearing_id) " +
                        "VALUES (:applicationId, :hearingId) ON CONFLICT DO NOTHING")
                .setParameter("applicationId", applicationId)
                .setParameter("hearingId", hearingId)
                .executeUpdate();
    }

}