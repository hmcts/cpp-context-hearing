package uk.gov.moj.cpp.hearing.event.listener;

import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.domain.event.result.AdjustedApplicationOffence;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationClonedValuesAdjusted;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;
import uk.gov.moj.cpp.hearing.mapping.HearingJPAMapper;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Hearing;
import uk.gov.moj.cpp.hearing.repository.HearingRepository;

import java.util.Optional;

import javax.inject.Inject;
import javax.transaction.Transactional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes the plea, indicated plea, verdict and conviction date a share cleared or restored on a STAT DEC
 * application's offences into the hearing's court applications, so hearing.get.hearing shows what was shared.
 * An absent value clears the field.
 */
@ServiceComponent(EVENT_LISTENER)
public class ApplicationClonedValuesAdjustedEventListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApplicationClonedValuesAdjustedEventListener.class);

    @Inject
    private HearingRepository hearingRepository;

    @Inject
    private HearingJPAMapper hearingJPAMapper;

    @Inject
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @Transactional
    @Handles("hearing.events.application-cloned-values-adjusted")
    public void applicationClonedValuesAdjusted(final JsonEnvelope envelope) {
        final ApplicationClonedValuesAdjusted event = jsonObjectToObjectConverter.convert(envelope.payloadAsJsonObject(), ApplicationClonedValuesAdjusted.class);
        LOGGER.debug("hearing.events.application-cloned-values-adjusted event received for hearingId {} with applicationId {}", event.getHearingId(), event.getApplicationId());

        final Optional<Hearing> hearing = hearingRepository.findOptionalBy(event.getHearingId());
        if (hearing.isEmpty()) {
            return;
        }
        final Hearing hearingEntity = hearing.get();
        String courtApplicationsJson = hearingEntity.getCourtApplicationsJson();
        for (final AdjustedApplicationOffence adjustedOffence : event.getOffences()) {
            final ApplicationOffenceValues adjusted = adjustedOffence.getAdjusted();
            courtApplicationsJson = hearingJPAMapper.updateOffenceValuesInCourtApplication(courtApplicationsJson, event.getApplicationId(), adjustedOffence.getOffenceId(),
                    adjusted.getPlea(), adjusted.getIndicatedPlea(), adjusted.getVerdict(), adjusted.getConvictionDate());
        }
        hearingEntity.setCourtApplicationsJson(courtApplicationsJson);
        hearingRepository.save(hearingEntity);
    }
}
