package uk.gov.moj.cpp.hearing.event.listener.performance;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

import uk.gov.justice.services.core.interceptor.InterceptorChain;
import uk.gov.justice.services.core.interceptor.InterceptorContext;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class ListenerDelayInterceptorTest {

    @Mock
    private ListenerDelay listenerDelay;

    @Mock
    private InterceptorChain interceptorChain;

    @Mock
    private InterceptorContext incomingInterceptorContext;

    @Mock
    private InterceptorContext outgoingInterceptorContext;

    @InjectMocks
    private ListenerDelayInterceptor listenerDelayInterceptor;

    @Test
    public void shouldPauseBeforeCallingTheRestOfTheChainAndReturnItsResult() {
        when(interceptorChain.processNext(incomingInterceptorContext)).thenReturn(outgoingInterceptorContext);

        final InterceptorContext result = listenerDelayInterceptor.process(incomingInterceptorContext, interceptorChain);

        assertThat(result, is(outgoingInterceptorContext));
        final InOrder inOrder = inOrder(listenerDelay, interceptorChain);
        inOrder.verify(listenerDelay).pause();
        inOrder.verify(interceptorChain).processNext(incomingInterceptorContext);
    }
}
