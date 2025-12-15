package com.god;

import com.god.data.*;

/**
 * Observer interface for runtime events.
 * Allows external visibility into the GOD binary's operation.
 */
public interface RuntimeObserver {

    void onIterationStart(int iteration);

    void onSnapshotCaptured(Snapshot snapshot, int createdClassCount);

    void onLLMThinking();

    void onLLMResponse(String fullResponse);

    void onProposal(Proposal proposal);

    void onNoProposal();

    void onCompiling(Proposal proposal);

    void onCompileError(String error);

    void onPatchCreated(Patch patch);

    void onSandboxTesting(Patch patch);

    void onSandboxResult(Outcome outcome);

    void onLiveDeploying(Patch patch);

    void onLiveResult(Outcome outcome);

    void onRollback(Patch patch);

    void onError(String phase, Exception e);

    void onIterationEnd(int iteration);

    /**
     * Called between iterations. Implementation may block for user input.
     * @return true to continue, false to stop
     */
    boolean waitForUser();
}
