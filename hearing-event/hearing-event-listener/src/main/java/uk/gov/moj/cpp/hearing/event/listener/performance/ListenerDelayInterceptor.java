package uk.gov.moj.cpp.hearing.event.listener.performance;

import uk.gov.justice.services.core.interceptor.Interceptor;
import uk.gov.justice.services.core.interceptor.InterceptorChain;
import uk.gov.justice.services.core.interceptor.InterceptorContext;

import javax.inject.Inject;

/**
 * PEG-3764 performance runs only, never merged: makes every event listener call slower, as the listeners are in
 * production because of the amount of data in the viewstore. The delay happens inside the event's own transaction,
 * while it holds its database connection, as a slow viewstore query would.
 */
public class ListenerDelayInterceptor implements Interceptor {

    @Inject
    private ListenerDelay listenerDelay;

    @Override
    public InterceptorContext process(final InterceptorContext interceptorContext, final InterceptorChain interceptorChain) {
        listenerDelay.pause();
        return interceptorChain.processNext(interceptorContext);
    }
}
