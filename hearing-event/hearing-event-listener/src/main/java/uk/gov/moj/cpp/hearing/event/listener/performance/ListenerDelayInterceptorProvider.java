package uk.gov.moj.cpp.hearing.event.listener.performance;

import static java.util.List.of;
import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.core.interceptor.InterceptorChainEntry;
import uk.gov.justice.services.core.interceptor.InterceptorChainEntryProvider;

import java.util.List;

/**
 * PEG-3764 performance runs only, never merged: adds {@link ListenerDelayInterceptor} to the event listener's
 * interceptor chain, so every hearing event listener call is delayed without changing the listener classes.
 */
public class ListenerDelayInterceptorProvider implements InterceptorChainEntryProvider {

    private static final int PRIORITY = 5000;

    @Override
    public String component() {
        return EVENT_LISTENER;
    }

    @Override
    public List<InterceptorChainEntry> interceptorChainTypes() {
        return of(new InterceptorChainEntry(PRIORITY, ListenerDelayInterceptor.class));
    }
}
