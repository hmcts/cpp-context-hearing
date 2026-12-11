package uk.gov.moj.cpp.hearing.event.listener.performance;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.core.interceptor.InterceptorChainEntry;

import java.util.List;

import org.junit.jupiter.api.Test;

public class ListenerDelayInterceptorProviderTest {

    private final ListenerDelayInterceptorProvider listenerDelayInterceptorProvider = new ListenerDelayInterceptorProvider();

    @Test
    public void shouldProvideTheDelayInterceptorForTheEventListener() {
        final List<InterceptorChainEntry> interceptorChainEntries = listenerDelayInterceptorProvider.interceptorChainTypes();

        assertThat(listenerDelayInterceptorProvider.component(), is(EVENT_LISTENER));
        assertThat(interceptorChainEntries.size(), is(1));
        final InterceptorChainEntry interceptorChainEntry = interceptorChainEntries.get(0);
        assertThat(interceptorChainEntry.getInterceptorType(), is(ListenerDelayInterceptor.class));
        assertThat(interceptorChainEntry.getPriority(), is(5000));
    }
}
