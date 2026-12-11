package uk.gov.moj.cpp.hearing.event.listener.performance;

/**
 * PEG-3764 performance runs only, never merged: the failure injected by {@link AfterCommitFailureInjector}.
 */
public class InjectedFailureAfterCommitException extends RuntimeException {

    public InjectedFailureAfterCommitException(final String message) {
        super(message);
    }
}
