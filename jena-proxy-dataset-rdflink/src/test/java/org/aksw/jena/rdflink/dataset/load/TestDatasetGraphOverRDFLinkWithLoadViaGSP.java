package org.aksw.jena.rdflink.dataset.load;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.Iterator;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.aksw.jena.sparql.core.remote.DsgSparqlExecutorImpl;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdflink.RDFLink;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Match;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.system.AutoTxn;
import org.apache.jena.system.Txn;
import org.junit.jupiter.api.Test;

/**
 * Scenario tests for the streaming write adapter {@link DatasetGraphOverRDFLinkWithLoadViaGSP}.
 *
 * RED-FIRST suite: these encode the intended contract of
 * "dsg.add(Quad) streams into RDFLink.loadDataset() without blocking the client thread,
 *  with transaction state visible on the operating (client) thread".
 * Several tests are expected to FAIL against the current draft; each test's Javadoc names
 * the audit finding it pins down. Every scenario runs under a hard wall-clock bound so that
 * deadlocks surface as test failures instead of hanging the build.
 *
 * Note: cancelled scenarios leave the adapter's own (non-daemon) worker thread stuck in its
 * poll loop - an accepted leak while tests are red; it must disappear once the deadlock
 * findings (#4/#5 in the audit) are fixed.
 */
public class TestDatasetGraphOverRDFLinkWithLoadViaGSP {

    // ---------------------------------------------------------------------
    // Harness: every scenario body runs on a separate daemon thread and must
    // finish within the bound, otherwise the test fails (deadlock detector).
    // ---------------------------------------------------------------------

    private static void runWithTimeout(Duration timeout, Runnable body) {
        ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "scenario-runner");
            t.setDaemon(true); // a cancelled scenario must not block test JVM shutdown
            return t;
        });
        try {
            Future<?> f = runner.submit(body);
            try {
                f.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                f.cancel(true); // unblock interruptible waits inside the scenario
                fail("Scenario did not complete within " + timeout
                    + " - deadlock or hang (see audit findings #4/#5/#7)");
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException re) throw re;
                if (cause instanceof Error err) throw err;
                throw new RuntimeException(cause);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        } finally {
            runner.shutdownNow();
        }
    }

    // ---------------------------------------------------------------------
    // Fixtures
    // ---------------------------------------------------------------------

    private static DatasetGraph newBackend() {
        return DatasetGraphFactory.create();
    }

    /** Mirrors MainPlaygroundFastLoad: anonymous subclass with a local RDFLink backend. */
    private static DatasetGraphOverRDFLinkWithLoadViaGSP newFrontend(DatasetGraph backend) {
        return new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), false, false) {
            @Override
            public RDFLink newLink() {
                return RDFLink.connect(backend);
            }
        };
    }

    private static Triple triple(int i) {
        return Triple.create(
            NodeFactory.createURI("http://example/s" + i),
            NodeFactory.createURI("http://example/p"),
            NodeFactory.createURI("http://example/o" + i));
    }

    private static Quad quad(int i) {
        return Quad.create(Quad.defaultGraphNodeGenerated, triple(i));
    }

    /** Graph-name-insensitive existence check over the raw backend (bypasses the adapter). */
    private static boolean contains(DatasetGraph dsg, Triple t) {
        for (Iterator<Quad> it = dsg.find(); it.hasNext();) {
            Quad q = it.next();
            if (Match.match(q, org.apache.jena.graph.Node.ANY, t.getSubject(), t.getPredicate(), t.getObject())) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------

    /**
     * RED (#1): begin(TxnType) is submitted to the worker executor, so the RDFLink ThreadLocal
     * in TransactionalOverRDFLink is set on the WORKER thread. All client-side transaction
     * introspection (isInTransaction/transactionMode - and therefore AutoTxn.commit(), which
     * gates on isInTransaction()) then observes "no transaction" on the calling thread, making
     * commit() a silent no-op.
     */
    @Test
    public void txnStateIsVisibleOnClientThread() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        runWithTimeout(Duration.ofSeconds(10), () -> {
            try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                assertTrue(frontend.isInTransaction(),
                    "client thread must see the transaction it began");
                assertEquals(ReadWrite.WRITE, frontend.transactionMode());
            }
        });
    }

    /**
     * Data-flow contract: quads added inside a write transaction must be visible in the backend
     * after commit + close.
     *
     * Expected RED today via multiple paths: AutoTxn.commit() is skipped because
     * isInTransaction() is false on the client thread (#1); the poll-timeout null-item bug
     * (#6) may kill or corrupt the streaming task; and whether an in-memory backend makes
     * uncommitted writes visible anyway is incidental - the contract must hold through a real
     * commit, not by accident. May partially pass today; it stays as the data-flow guard.
     */
    @Test
    public void writeAddCommitLoadsAllQuads() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        int n = 5;
        runWithTimeout(Duration.ofSeconds(20), () -> {
            try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                for (int i = 0; i < n; ++i) {
                    frontend.add(quad(i));
                }
                auto.commit();
            }
            for (int i = 0; i < n; ++i) {
                assertTrue(contains(backend, triple(i)), "quad not loaded into backend: " + triple(i));
            }
        });
    }

    /**
     * RED (#7/#6): the headline scenario - add, read while the load window is open, add again.
     * Today find() queues behind a StateLoad task that never terminates until poison arrives,
     * so the client blocks in query().get(); alternatively the null-item bug makes next()
     * return null. Either way this must not hang and must not emit nulls.
     */
    @Test
    public void interleavedAddAndReadIsNonBlocking() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        runWithTimeout(Duration.ofSeconds(20), () -> {
            try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                frontend.add(quad(0));

                Iterator<Quad> it1 = frontend.find();
                assertTrue(it1.hasNext(), "find() must make progress while a load window is open");
                Quad first = it1.next();
                assertNotNull(first, "iterator emitted a null quad (poll-timeout phantom)");
                // Read-your-writes within the transaction: the first quad was added before this
                // find() and must come back. Content-asserted on purpose - a non-null check alone
                // passed today against a stream that had already died (phantom iteration).
                Triple t0 = triple(0);
                assertTrue(Match.match(first, org.apache.jena.graph.Node.ANY,
                        t0.getSubject(), t0.getPredicate(), t0.getObject()),
                    "expected to read back the previously added quad, got: " + first);

                frontend.add(quad(1));

                Iterator<Quad> it2 = frontend.find();
                assertTrue(it2.hasNext());
                Quad second = it2.next();
                assertNotNull(second, "iterator emitted a null quad (poll-timeout phantom)");

                auto.commit();
            }
        });
    }

    /**
     * RED (#5/#13): deletes must reach the backend. Two failure mechanisms observed/anticipated:
     * - Lurking self-deadlock (#5): StateDelete.run() executes ON the single worker thread and
     *   process(batch) -&gt; update(...) submits to that same executor and blocks on .get().
     * - Observed today instead: end() shuts the executor down while the delete task is still
     *   queued/running, so its internal submit dies with RejectedExecutionException (#13), the
     *   exception is swallowed by the dropped future, and the delete silently never happens.
     * Expected: delete works like add, batched through the stream.
     */
    @Test
    public void deleteQuadRemovesFromBackend() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        runWithTimeout(Duration.ofSeconds(20), () -> {
            try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                frontend.add(quad(0));
                frontend.add(quad(1));
                frontend.delete(quad(0));
                auto.commit();
            }
            assertFalse(contains(backend, triple(0)), "deleted quad is still present");
            assertTrue(contains(backend, triple(1)), "untouched quad went missing");
        });
    }

    /**
     * RED (#2/#10): a failure inside the worker task (here injected at RDFLink.loadDataset)
     * must surface on the client thread - via add(), commit() or close(). Today the state-task
     * futures are dropped on the floor, so the scenario completes "successfully" while nothing
     * was loaded: silent data loss. The contract under test: an exception escapes the scenario.
     */
    @Test
    public void backendFailureSurfacesOnClientThread() {
        DatasetGraph backend = newBackend();

        RDFLink realLink = RDFLink.connect(backend);
        RDFLink failingLink = (RDFLink) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { RDFLink.class },
            (proxy, method, args) -> {
                if ("loadDataset".equals(method.getName())) {
                    throw new IllegalStateException("injected-failure");
                }
                try {
                    return method.invoke(realLink, args);
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof RuntimeException re) throw re;
                    if (cause instanceof Error err) throw err;
                    throw new RuntimeException(cause);
                }
            });

        DatasetGraphOverRDFLinkWithLoadViaGSP frontend =
            new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), false, false) {
                @Override
                public RDFLink newLink() {
                    return failingLink;
                }
            };

        runWithTimeout(Duration.ofSeconds(20), () -> {
            assertThrows(RuntimeException.class, () -> {
                try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                    frontend.add(quad(0));
                    auto.commit();
                }
            }, "worker-side failure must propagate to the client thread - currently swallowed");
        });
    }

    /**
     * RED (#4): closing a transaction whose load window is still open must not stall. Today
     * closeCurrentState() (the only source of the poison pill) runs INSIDE endActual, which is
     * queued behind the blocked StateLoad.run() on the same single-thread executor: end() burns
     * its full awaitTermination(5s) budget and abandons a permanently polling worker thread
     * (non-daemon - this is why MainPlaygroundFastLoad needed System.exit).
     *
     * Caveat: today this can pass accidentally if the null-item bug (#6) kills the load task
     * early, freeing the worker before endActual runs. After #4/#6 are fixed it becomes the
     * deterministic regression guard for stall + thread leak.
     */
    @Test
    public void closeWithOpenLoadWindowIsPrompt() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        runWithTimeout(Duration.ofSeconds(20), () -> {
            long startNs = System.nanoTime();
            try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                for (int i = 0; i < 5; ++i) {
                    frontend.add(quad(i));
                }
            } // no commit - exercises the close/abort path with an open load window
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
            assertTrue(elapsedMs < 3000,
                "txn close stalled for " + elapsedMs + "ms (awaitTermination budget is 5000ms) "
                    + "- poison pill deadlocked behind the blocked load task (#4)");
        });
    }
}