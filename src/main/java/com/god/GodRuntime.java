package com.god;

import com.god.data.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * Main execution loop.
 * Orchestrates: Introspect → Reason → Modify → Observe → Learn
 */
public final class GodRuntime {
    private static final Logger log = LoggerFactory.getLogger(GodRuntime.class);

    private final Config config;
    private final Introspector introspector;
    private final Cortex cortex;
    private final Modifier modifier;
    private final Memory memory;
    private final Store store;
    private final RuntimeObserver observer;

    private volatile boolean running = true;

    public GodRuntime(Config config, RuntimeObserver observer) {
        this.config = config;
        this.observer = observer;
        this.introspector = new Introspector();
        this.cortex = new Cortex(config);
        this.modifier = new Modifier(config);
        this.memory = new Memory(config.runtime().max_outcomes());
        this.store = new Store();
    }

    /**
     * The main loop - runs forever until shutdown.
     */
    public void run() {
        int iteration = 0;

        while (running) {
            iteration++;
            observer.onIterationStart(iteration);
            log.info("=== Iteration {} ===", iteration);

            try {
                // 1. OBSERVE → Snapshot
                Snapshot snapshot = introspector.capture(memory.recentOutcomes());
                observer.onSnapshotCaptured(snapshot, introspector.getCreatedClassCount());
                log.debug("Captured snapshot: {} classes ({} created), {} capabilities",
                    snapshot.classes().size(), introspector.getCreatedClassCount(), snapshot.capabilities().size());

                // 2. REASON → Proposal?
                observer.onLLMThinking();
                Optional<Proposal> proposal;
                String llmResponse = null;
                try {
                    var result = cortex.reasonWithResponse(snapshot);
                    proposal = result.proposal();
                    llmResponse = result.rawResponse();
                    observer.onLLMResponse(llmResponse);
                } catch (Exception e) {
                    observer.onError("LLM", e);
                    log.warn("LLM error, retrying after backoff", e);
                    sleep(config.runtime().idle_interval_ms() * 2);
                    continue;
                }

                if (proposal.isEmpty()) {
                    observer.onNoProposal();
                    log.info("No modification proposed. Sleeping...");

                    observer.onIterationEnd(iteration);
                    if (!observer.waitForUser()) {
                        running = false;
                        break;
                    }
                    sleep(config.runtime().idle_interval_ms());
                    continue;
                }

                Proposal p = proposal.get();
                observer.onProposal(p);
                log.info("Proposal: {} {} - {}",
                    p.type(), p.targetClass(), p.reasoning());

                // 3. TRANSFORM → Patch
                observer.onCompiling(p);
                Patch patch;
                Snapshot.Metrics beforeMetrics = Snapshot.Metrics.capture();
                try {
                    patch = modifier.createPatch(p, snapshot);
                    observer.onPatchCreated(patch);
                } catch (Exception e) {
                    observer.onCompileError(e.getMessage());
                    log.error("Patch creation failed", e);
                    memory.record(Outcome.failure(p, e));

                    observer.onIterationEnd(iteration);
                    if (!observer.waitForUser()) {
                        running = false;
                        break;
                    }
                    continue;
                }

                // 4. PERSIST before applying
                store.savePatch(patch);

                // 5. VALIDATE in sandbox
                observer.onSandboxTesting(patch);
                Outcome sandboxResult = modifier.testInSandbox(patch);
                observer.onSandboxResult(sandboxResult);

                if (!sandboxResult.success()) {
                    log.warn("Sandbox test failed: {}", sandboxResult.error());
                    memory.record(sandboxResult);

                    observer.onIterationEnd(iteration);
                    if (!observer.waitForUser()) {
                        running = false;
                        break;
                    }
                    continue;
                }

                // 6. APPLY live
                observer.onLiveDeploying(patch);
                long startTime = System.currentTimeMillis();
                Outcome liveResult = modifier.applyLive(patch);
                long duration = System.currentTimeMillis() - startTime;
                observer.onLiveResult(liveResult);

                if (liveResult.success()) {
                    log.info("Modification applied successfully in {}ms", duration);
                    Snapshot.Metrics afterMetrics = Snapshot.Metrics.capture();
                    memory.record(Outcome.success(patch, beforeMetrics, afterMetrics, duration));

                    // Register new classes with Introspector so they appear in future snapshots
                    if (patch.isNewClass()) {
                        Class<?> createdClass = modifier.getCreatedClass(patch.targetClass());
                        if (createdClass != null) {
                            introspector.registerCreatedClass(patch.targetClass(), createdClass);
                        }
                    }
                } else {
                    log.error("Live apply failed: {}", liveResult.error());
                    observer.onRollback(patch);
                    modifier.rollback(patch);
                    memory.record(Outcome.rollback(patch, liveResult.error()));
                }

                observer.onIterationEnd(iteration);
                if (!observer.waitForUser()) {
                    running = false;
                    break;
                }

            } catch (Exception e) {
                observer.onError("main loop", e);
                log.error("Unexpected error in main loop", e);
                sleep(config.runtime().idle_interval_ms() * 3);
            }
        }

        log.info("Runtime loop exited");
    }

    public void shutdown() {
        running = false;
        store.flush();
        log.info("Shutdown complete");
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
