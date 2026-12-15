package uk.gov.moj.cpp.hearing.event.listener;

import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithDefaults;

import uk.gov.moj.cpp.hearing.persist.entity.ha.Hearing;
import uk.gov.moj.cpp.hearing.repository.HearingDayCustodialEstablishmentRepository;
import uk.gov.moj.cpp.hearing.repository.HearingRepository;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class HearingUnallocatedEventListenerTest {

    @Mock
    private HearingRepository hearingRepository;

    @Mock
    private PtphDetailRemovalService ptphDetailRemovalService;

    @Mock
    private HearingDayCustodialEstablishmentRepository custodialEstablishmentRepository;

    @InjectMocks
    private HearingUnallocatedEventListener hearingUnallocatedEventListener;

    @Test
    public void shouldDeleteHearingWhenExistsInViewStore() {
        final UUID hearingId = randomUUID();
        final Hearing hearing = new Hearing();

        when(hearingRepository.findBy(hearingId)).thenReturn(hearing);

        hearingUnallocatedEventListener.hearingUnallocated(envelopeFrom(metadataWithDefaults().build(), createObjectBuilder()
                .add("hearingId", hearingId.toString())
                .build()));

        verify(hearingRepository).remove(hearing);
        verify(ptphDetailRemovalService).removeFor(hearingId);
        verify(custodialEstablishmentRepository).deleteByHearingId(hearingId);
    }

    @Test
    public void shouldNotDeleteHearingWhenHearingNotExistsInViewStore() {
        final UUID hearingId = randomUUID();
        final Hearing hearing = new Hearing();

        when(hearingRepository.findBy(hearingId)).thenReturn(null);

        hearingUnallocatedEventListener.hearingUnallocated(envelopeFrom(metadataWithDefaults().build(), createObjectBuilder()
                .add("hearingId", hearingId.toString())
                .build()));

        verify(hearingRepository, never()).remove(hearing);
        verify(ptphDetailRemovalService, never()).removeFor(any());
        verify(custodialEstablishmentRepository, never()).deleteByHearingId(any());
    }
}
