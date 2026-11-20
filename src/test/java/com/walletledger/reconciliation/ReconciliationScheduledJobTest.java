package com.walletledger.reconciliation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReconciliationScheduledJobTest {

    private ReconciliationRunner reconciliationRunner;
    private ReconciliationScheduledJob scheduledJob;

    @BeforeEach
    void setUp() {
        reconciliationRunner = mock(ReconciliationRunner.class);
        scheduledJob = new ReconciliationScheduledJob(reconciliationRunner);
    }

    @Test
    void invokesReconciliationRunnerWhenRunExecutes() {
        when(reconciliationRunner.runOnce()).thenReturn(true);

        assertDoesNotThrow(scheduledJob::executeScheduledReconciliation);

        verify(reconciliationRunner).runOnce();
    }

    @Test
    void handlesSkippedRunWhenAnotherInstanceHoldsLock() {
        when(reconciliationRunner.runOnce()).thenReturn(false);

        assertDoesNotThrow(scheduledJob::executeScheduledReconciliation);

        verify(reconciliationRunner).runOnce();
    }

    @Test
    void catchesReconciliationExceptionsWithoutPropagatingThem() {
        when(reconciliationRunner.runOnce())
                .thenThrow(new IllegalStateException("Simulated failure"));

        assertDoesNotThrow(scheduledJob::executeScheduledReconciliation);

        verify(reconciliationRunner).runOnce();
    }
}