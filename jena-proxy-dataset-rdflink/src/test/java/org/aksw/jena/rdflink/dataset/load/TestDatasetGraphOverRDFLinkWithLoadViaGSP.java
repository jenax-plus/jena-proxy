package org.aksw.jena.rdflink.dataset.load;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import org.aksw.jena.sparql.core.remote.DsgSparqlExecutorImpl;
import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.fuseki.main.FusekiServer;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.query.TxnType;
import org.apache.jena.rdflink.RDFLink;
import org.apache.jena.rdflink.RDFLinkHTTP;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.sparql.JenaTransactionException;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Match;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.system.AutoTxn;
import org.apache.jena.system.Txn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Streaming, transaction and failure scenarios with bounded waits for deadlock detection. */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class TestDatasetGraphOverRDFLinkWithLoadViaGSP {

    private static DatasetGraph newBackend() {
        return DatasetGraphFactory.create();
    }

    /** Mirrors MainPlaygroundFastLoad: anonymous subclass with a local RDFLink backend. */
    private static DatasetGraphOverRDFLinkWithLoadViaGSP newFrontend(DatasetGraph backend) {
        return new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(),
                backend.supportsTransactions(), backend.supportsTransactionAbort()) {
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
        return dsg.contains(org.apache.jena.graph.Node.ANY, t.getSubject(), t.getPredicate(), t.getObject());
    }

    // ---------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------

    @Test
    public void txnStateIsVisibleOnClientThread() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            assertTrue(frontend.isInTransaction(),
                "client thread must see the transaction it began");
            assertEquals(ReadWrite.WRITE, frontend.transactionMode());
        }
    }

    @Test
    public void writeAddCommitLoadsAllQuads() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        int n = 5;
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            for (int i = 0; i < n; ++i) {
                frontend.add(quad(i));
            }
            auto.commit();
        }
        for (int i = 0; i < n; ++i) {
            assertTrue(contains(backend, triple(i)), "quad not loaded into backend: " + triple(i));
        }
    }

    @Test
    public void interleavedAddAndReadIsNonBlocking() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.add(quad(0));

            Iterator<Quad> it1 = frontend.find();
            assertTrue(it1.hasNext(), "find() must make progress while a load window is open");
            Quad first = it1.next();
            assertNotNull(first, "iterator emitted a null quad (poll-timeout phantom)");
            // Read back the first write within the transaction.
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
    }

    @Test
    public void deleteQuadRemovesFromBackend() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.add(quad(0));
            frontend.add(quad(1));
            frontend.delete(quad(0));
            auto.commit();
        }
        assertFalse(contains(backend, triple(0)), "deleted quad is still present");
        assertTrue(contains(backend, triple(1)), "untouched quad went missing");
    }

    @Test
    public void backendFailureSurfacesOnClientThread() {
        var frontend = interceptLoads(data -> {
            throw new IllegalStateException("injected-failure");
        });
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> {
            try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                frontend.add(quad(0));
                auto.commit();
            }
        }, "worker-side failure must propagate to the client thread");
        assertEquals("injected-failure", failure.getMessage());
    }

    @Test
    public void closeWithOpenLoadWindowIsPrompt() {
        DatasetGraph backend = newBackend();
        DatasetGraphOverRDFLinkWithLoadViaGSP frontend = newFrontend(backend);

        long startNs = System.nanoTime();
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            for (int i = 0; i < 5; ++i) {
                frontend.add(quad(i));
            }
        } // no commit - exercises the close/abort path with an open load window
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
        assertTrue(elapsedMs < 3000, "txn close stalled for " + elapsedMs + "ms");
    }

    private static DatasetGraphOverRDFLinkWithLoadViaGSP interceptLoads(Consumer<DatasetGraph> load) {
        return interceptLoads(true, load);
    }

    private static DatasetGraphOverRDFLinkWithLoadViaGSP interceptLoads(boolean separateDefaultAndNamedGraphs,
            Consumer<DatasetGraph> load) {
        return new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), true, true,
                separateDefaultAndNamedGraphs) {
            @Override
            public RDFLink newLink() {
                Thread owner = Thread.currentThread();
                RDFLink link = RDFLink.connect(DatasetGraphFactory.createTxnMem());
                return (RDFLink) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { RDFLink.class },
                        (proxy, method, args) -> {
                            assertEquals(owner, Thread.currentThread(), method.getName());
                            if ("loadDataset".equals(method.getName())) {
                                load.accept((DatasetGraph)args[0]);
                                return null;
                            }
                            try {
                                return method.invoke(link, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
            }
        };
    }

    @Test
    public void streamsBeforeCommitAndStaysOpenAcrossIdlePeriods() throws InterruptedException {
        CountDownLatch first = new CountDownLatch(1);
        CountDownLatch drained = new CountDownLatch(1);
        AtomicReference<Thread> worker = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger items = new AtomicInteger();
        var frontend = interceptLoads(data -> {
            calls.incrementAndGet();
            worker.set(Thread.currentThread());
            data.find().forEachRemaining(item -> {
                assertEquals(quad(items.getAndIncrement()), item);
                first.countDown();
            });
            drained.countDown();
        });

        frontend.begin(ReadWrite.WRITE);
        try {
            frontend.add(quad(0));
            assertTrue(first.await(3, TimeUnit.SECONDS), "first quad must reach the link before commit");
            assertFalse(drained.await(150, TimeUnit.MILLISECONDS), "idle time must not end the stream");
            assertEquals(TxnType.WRITE, frontend.transactionType());
            assertTrue(frontend.isInTransaction());
            for (int i = 1; i < 1024; ++i) {
                frontend.add(quad(i));
            }
            frontend.commit();
            assertEquals(0, drained.getCount());
            assertEquals(1, calls.get());
            assertEquals(1024, items.get());
        } finally {
            if (frontend.isInTransaction()) {
                frontend.abort();
            }
            frontend.end();
        }
        assertTrue(worker.get().join(Duration.ofSeconds(1)), "worker must terminate at end");
    }

    @Test
    public void failureUnderBackpressureUnblocksProducerAndPreventsCommit() {
        CountDownLatch full = new CountDownLatch(1);
        var frontend = interceptLoads(data -> {
            try {
                assertTrue(full.await(3, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            throw new IllegalStateException("consumer failed");
        });
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            for (int i = 0; i < LoadStream.CAPACITY; ++i) {
                frontend.add(quad(i));
            }
            full.countDown();
            var failure = assertThrows(IllegalStateException.class, () -> frontend.add(quad(LoadStream.CAPACITY)));
            assertEquals("consumer failed", failure.getMessage());
            assertThrows(JenaTransactionException.class, auto::commit);
        }
        assertFalse(frontend.isInTransaction());
    }

    @Test
    public void abortInterruptsLoadAndDiscardsFullQueueBeforeBackendAbort() throws Exception {
        var started = new CountDownLatch(1);
        var events = new ArrayList<String>();
        var frontend = new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), true, true) {
            @Override
            public RDFLink newLink() {
                Thread owner = Thread.currentThread();
                return new RDFLinkWrapperBase(RDFLink.connect(DatasetGraphFactory.createTxnMem())) {
                    @Override public void loadDataset(DatasetGraph data) {
                        started.countDown();
                        try {
                            new CountDownLatch(1).await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException expected) {
                            events.add("interrupted");
                        }
                        // Even a consumer that clears the interrupt must not read queued data or see EOF.
                        assertThrows(CancellationException.class, () -> data.find().hasNext());
                        events.add("load exited");
                    }

                    @Override public void abort() {
                        assertEquals(owner, Thread.currentThread());
                        assertFalse(Thread.currentThread().isInterrupted());
                        getDelegate().abort();
                        events.add("backend aborted");
                    }
                };
            }
        };

        frontend.begin(ReadWrite.WRITE);
        try {
            for (int i = 0; i < LoadStream.CAPACITY; ++i) {
                frontend.add(quad(i));
            }
            assertTrue(started.await(3, TimeUnit.SECONDS));
            frontend.abort();
            assertEquals(List.of("interrupted", "load exited", "backend aborted"), events);
            assertFalse(frontend.isInTransaction());
        } finally {
            frontend.end();
        }
    }

    @Test
    public void abortRollsBackAndNextTransactionCanReuseFrontend() {
        var frontend = newFrontend(DatasetGraphFactory.createTxnMem());
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.add(quad(1));
            assertTrue(frontend.contains(quad(1)));
            frontend.add(quad(2));
        }
        frontend.begin(TxnType.WRITE);
        try {
            assertFalse(frontend.contains(quad(1)));
            assertFalse(frontend.contains(quad(2)));
            assertThrows(JenaTransactionException.class, () -> frontend.begin(ReadWrite.WRITE));
            frontend.add(quad(3));
            frontend.commit();
        } finally {
            frontend.end();
        }
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.READ)) {
            assertTrue(frontend.contains(quad(3)));
            assertThrows(JenaTransactionException.class, () -> frontend.add(quad(4)));
        }
    }

    @Test
    public void iteratorsRefillIndependentlyAndCloseDuringLoad() {
        var frontend = newFrontend(DatasetGraphFactory.createTxnMem());
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            for (int i = 0; i < 513; ++i) {
                frontend.add(quad(i));
            }
            Iterator<Quad> first = frontend.find();
            Iterator<Quad> second = frontend.find();
            assertTrue(first.hasNext());
            assertTrue(second.hasNext());
            int count = 0;
            while (first.hasNext()) {
                first.next();
                ++count;
            }
            assertEquals(513, count);
            frontend.add(quad(513));
            Iter.close(second);
            assertTrue(frontend.contains(quad(513)));
            auto.commit();
        }
    }

    @Test
    public void nonTransactionalOperationsFinishSynchronously() {
        var frontend = newFrontend(newBackend());
        frontend.add(quad(0));
        assertTrue(frontend.contains(quad(0)));
        frontend.delete(quad(0));
        assertFalse(frontend.contains(quad(0)));
    }

    @Test
    public void rowSetMetadataBeforeFirstReadDoesNotResubmitOnWorker() {
        var frontend = newFrontend(DatasetGraphFactory.createTxnMem());
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.READ);
                var query = frontend.query(QueryFactory.create("SELECT ?x { VALUES ?x { 1 2 3 } }"))) {
            var rows = query.select();
            assertEquals("x", rows.getResultVars().getFirst().getVarName());
            assertTrue(rows.hasNext());
            assertEquals(0, rows.getRowNumber());
            rows.next();
            assertEquals(1, rows.getRowNumber());
            rows.close();
        }
    }

    @Test
    public void simultaneousCallersHaveSeparateLoadStreams() throws Exception {
        CountDownLatch started = new CountDownLatch(2);
        AtomicInteger calls = new AtomicInteger();
        var frontend = interceptLoads(data -> {
            calls.incrementAndGet();
            started.countDown();
            var items = data.find();
            Quad first = items.next();
            assertEquals(first, items.next());
            assertFalse(items.hasNext());
        });
        try (var callers = Executors.newFixedThreadPool(2)) {
            var a = callers.submit(() -> addTwice(frontend, started, quad(1)));
            var b = callers.submit(() -> addTwice(frontend, started, quad(2)));
            a.get();
            b.get();
        }
        assertEquals(2, calls.get());
    }

    private static void addTwice(DatasetGraph frontend, CountDownLatch started, Quad quad) {
        try (AutoTxn txn = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.add(quad);
            assertTrue(started.await(3, TimeUnit.SECONDS));
            frontend.add(quad);
            txn.commit();
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    public void failedPrefetchReachesReader() {
        try (var worker = Executors.newSingleThreadExecutor()) {
            var source = new Iterator<Integer>() {
                private int value;

                @Override public boolean hasNext() { return true; }
                @Override public Integer next() {
                    if (value == 2) throw new IllegalStateException("failed refill");
                    return value++;
                }
            };
            var it = new AsyncPrefetchingIterator<>(worker, () -> source, 2, 1);
            try {
                assertEquals(0, it.next());
                assertEquals(1, it.next());
                assertEquals("failed refill", assertThrows(IllegalStateException.class, it::hasNext).getMessage());
            } finally {
                it.close();
            }
        }
    }

    private static Quad namedQuad(String graph, int i) {
        return Quad.create(NodeFactory.createURI("http://example/" + graph), triple(i));
    }

    @Test
    public void onlySwitchingGraphCategoryStartsANewLoad() {
        var loads = new ArrayList<List<Quad>>();
        var frontend = interceptLoads(data -> loads.add(Iter.toList(data.find())));
        Quad explicit = Quad.create(Quad.defaultGraphIRI, triple(1));
        var input = List.of(quad(0), explicit, namedQuad("a", 2), namedQuad("b", 3),
                quad(4), namedQuad("a", 5), quad(6));

        Txn.executeWrite(frontend, () -> input.forEach(frontend::add));

        assertEquals(List.of(input.subList(0, 2), input.subList(2, 4), List.of(quad(4)),
                List.of(namedQuad("a", 5)), List.of(quad(6))), loads);
    }

    @Test
    public void inactiveGraphViewDoesNotConsumeTheStream() {
        AtomicInteger call = new AtomicInteger();
        var frontend = interceptLoads(data -> {
            if (call.getAndIncrement() == 0) {
                assertFalse(data.findNG(null, null, null, null).hasNext());
                assertEquals(List.of(triple(0), triple(1)), data.getDefaultGraph().find().toList());
            } else {
                assertTrue(data.getDefaultGraph().isEmpty());
                assertEquals(List.of(namedQuad("a", 2), namedQuad("b", 3)),
                        Iter.toList(data.findNG(null, null, null, null)));
            }
        });
        Txn.executeWrite(frontend, () -> {
            frontend.add(quad(0));
            frontend.add(Quad.create(Quad.defaultGraphIRI, triple(1)));
            frontend.add(namedQuad("a", 2));
            frontend.add(namedQuad("b", 3));
        });
        assertEquals(2, call.get());
    }

    @Test
    public void singlePassLinkCanKeepAlternatingGraphsInOneLoad() {
        var loads = new ArrayList<List<Quad>>();
        var frontend = interceptLoads(false, data -> loads.add(Iter.toList(data.find())));
        var input = List.of(namedQuad("a", 0), quad(1), namedQuad("b", 2), quad(3));
        Txn.executeWrite(frontend, () -> input.forEach(frontend::add));
        assertEquals(List.of(input), loads);
    }

    @Test
    public void mixedLoadRejectsTwoPassWriter() {
        var frontend = interceptLoads(false, data -> data.getDefaultGraph().find());
        assertThrows(UnsupportedOperationException.class, () -> {
            try (AutoTxn txn = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                frontend.add(namedQuad("a", 0));
                frontend.add(quad(1));
                txn.commit();
            }
        });
    }

    @Test
    public void graphSwitchReportsFailureBeforeStartingAnotherLoad() {
        AtomicInteger calls = new AtomicInteger();
        var frontend = interceptLoads(data -> {
            calls.incrementAndGet();
            assertEquals(List.of(quad(0)), Iter.toList(data.find()));
            throw new IllegalStateException("failed to finish default graph");
        });
        try (AutoTxn txn = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.add(quad(0));
            var failure = assertThrows(IllegalStateException.class, () -> frontend.add(namedQuad("a", 1)));
            assertEquals("failed to finish default graph", failure.getMessage());
            assertThrows(JenaTransactionException.class, txn::commit);
        }
        assertEquals(1, calls.get());
    }

    @Test
    public void loadAndReadThroughFuseki() {
        checkAlternatingGraphsThroughFuseki(url ->
                new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), false, false) {
                    @Override
                    public RDFLink newLink() {
                        return RDFLinkHTTP.newBuilder().destination(url).build();
                    }
                });
    }

    @Test
    public void loadMixedGraphsThroughFusekiWithNQuads() {
        checkAlternatingGraphsThroughFuseki(url ->
                new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), false, false, false) {
                    @Override
                    public RDFLink newLink() {
                        return RDFLinkHTTP.newBuilder().destination(url).quadsFormat(RDFFormat.NQUADS).build();
                    }
                });
    }

    private static void checkAlternatingGraphsThroughFuseki(Function<String, DatasetGraph> createFrontend) {
        var backend = DatasetGraphFactory.createTxnMem();
        var server = FusekiServer.create().loopback(true).port(0).add("/data", backend).build();
        server.start();
        try {
            var frontend = createFrontend.apply("http://localhost:" + server.getPort() + "/data");
            Quad named = Quad.create(NodeFactory.createURI("http://example/graph"), triple(0));
            try (AutoTxn txn = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                frontend.add(named);
                for (int i = 1; i <= 256; ++i) {
                    frontend.add(quad(i));
                }
                assertTrue(frontend.contains(named));
                Txn.executeRead(backend, () -> {
                    assertEquals(257, Iter.count(backend.find()));
                    assertTrue(backend.contains(named));
                });
                frontend.add(quad(257));
                frontend.add(namedQuad("a", 258));
                frontend.add(Quad.create(Quad.defaultGraphIRI, triple(259)));
                frontend.add(namedQuad("b", 260));
                frontend.add(quad(261));
                txn.commit();
            }
            Txn.executeRead(backend, () -> {
                assertTrue(backend.contains(named));
                assertTrue(backend.contains(quad(257)));
                assertTrue(backend.contains(namedQuad("a", 258)));
                assertTrue(backend.contains(quad(259)));
                assertTrue(backend.contains(namedQuad("b", 260)));
                assertTrue(backend.contains(quad(261)));
                assertEquals(262, Iter.count(backend.find()));
            });
        } finally {
            server.stop();
        }
    }

    // ---------------------------------------------------------------------
    // Buffered (streaming) deletes.
    //
    // Contract: delete(Quad) inside a transaction buffers client-side; the batch is
    // replayed as ONE DELETE DATA update at the next dispatch boundary (query, add
    // after a buffered delete, commit, close). Ordering invariant: all stream adds
    // predate all buffered deletes, so drain-then-flush replays in issue order.
    // A failed flush surfaces at the triggering boundary and poisons the session.
    // Abort discards unflushed buffers (rollback covers everything already applied).
    // ---------------------------------------------------------------------

    /** Proxy counting update round-trips: one RDFLink.newUpdate() per executed UPDATE request. */
    private static DatasetGraphOverRDFLinkWithLoadViaGSP newCountingFrontend(DatasetGraph backend,
            AtomicInteger updateRequests) {
        return new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), true, true) {
            @Override
            public RDFLink newLink() {
                Thread owner = Thread.currentThread();
                RDFLink link = RDFLink.connect(backend);
                return (RDFLink) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] { RDFLink.class },
                        (proxy, method, args) -> {
                            assertEquals(owner, Thread.currentThread(), method.getName());
                            if ("newUpdate".equals(method.getName())) {
                                updateRequests.incrementAndGet();
                            }
                            try {
                                return method.invoke(link, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
            }
        };
    }

    private static void seed(DatasetGraph backend, int... indices) {
        for (int i : indices) {
            Txn.executeWrite(backend, () -> backend.add(quad(i)));
        }
    }

    /** Commit sends all buffered deletes in a single DELETE DATA request. */
    @Test
    public void deleteBatchReachesBackendAsSingleUpdate() {
        DatasetGraph backend = newBackend();
        seed(backend, 0, 1, 2, 3, 4);
        AtomicInteger updateRequests = new AtomicInteger();
        var frontend = newCountingFrontend(backend, updateRequests);

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            for (int i = 0; i < 5; ++i) {
                frontend.delete(quad(i)); // buffered - no worker contact expected yet
            }
            assertEquals(0, updateRequests.get(), "buffered deletes must not hit the backend per call");
            auto.commit();
        }
        assertEquals(1, updateRequests.get(), "the batch must flush as a single UPDATE request");
        for (int i = 0; i < 5; ++i) {
            assertFalse(contains(backend, triple(i)), "deleted quad is still present: " + triple(i));
        }
    }

    /** Ordering barrier: delete-then-add of the SAME quad must end with the quad present. */
    @Test
    public void orderingDeleteThenAddSameQuadReinserts() {
        DatasetGraph backend = newBackend();
        seed(backend, 0);
        var frontend = newFrontend(backend);

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.delete(quad(0)); // buffered
            frontend.add(quad(0));    // must flush the delete FIRST, then stream the re-insert
            auto.commit();
        }
        assertTrue(contains(backend, triple(0)), "re-inserted quad vanished - deletes replayed after adds");
    }

    /** Read-your-deletes: a buffered delete plus an open add stream must be visible to adapter reads. */
    @Test
    public void deleteAfterAddWithinTransactionHidesQuad() {
        var frontend = newFrontend(DatasetGraphFactory.createTxnMem());

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.add(quad(0));   // opens the load stream
            frontend.delete(quad(0)); // buffers alongside the open stream
            assertFalse(frontend.contains(quad(0)),
                "adapter read must replay pending writes (drain stream, then flush deletes)");
        }
    }

    /** Abort discards buffered deletes: nothing was dispatched, and rollback covers applied writes. */
    @Test
    public void bufferedDeletesDiscardedOnAbort() {
        DatasetGraph backend = newBackend();
        seed(backend, 0);
        var frontend = newFrontend(backend);

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.delete(quad(0)); // buffered - never dispatched before close() aborts
        }
        assertTrue(contains(backend, triple(0)), "aborted transaction must not have deleted anything");

        // The frontend stays usable: a committed delete afterwards works.
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.delete(quad(0));
            auto.commit();
        }
        assertFalse(contains(backend, triple(0)));
    }

    /**
     * The delete is buffered. Commit reports the injected update failure,
     * and the session rejects subsequent writes.
     */
    @Test
    public void deleteFailureSurfacesAtBoundaryNotAtDeleteCall() {
        DatasetGraph backend = newBackend();
        seed(backend, 0);
        var frontend = new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), true, true) {
            @Override
            public RDFLink newLink() {
                Thread owner = Thread.currentThread();
                RDFLink link = RDFLink.connect(backend);
                return (RDFLink) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] { RDFLink.class },
                        (proxy, method, args) -> {
                            assertEquals(owner, Thread.currentThread(), method.getName());
                            if ("newUpdate".equals(method.getName())) {
                                throw new IllegalStateException("injected-update-failure");
                            }
                            try {
                                return method.invoke(link, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
            }
        };

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.delete(quad(0)); // must NOT throw - the delete is buffered
            assertThrows(IllegalStateException.class, auto::commit,
                "the flush failure must surface at the boundary that triggers it");
            // Session poisoned while the transaction is still open: further writes are rejected.
            assertThrows(JenaTransactionException.class, () -> frontend.add(quad(1)));
        }
        assertTrue(contains(backend, triple(0)), "failed delete batch must not have removed anything");
    }

    /** Pattern deletes stay synchronous but must replay pending buffers first (they were issued earlier). */
    @Test
    public void patternDeleteFlushesPendingWritesFirst() {
        DatasetGraph backend = newBackend();
        seed(backend, 0);
        var frontend = newFrontend(backend);

        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            frontend.delete(quad(0)); // buffered
            frontend.add(namedQuad("g", 1));
            Triple target = triple(1);
            frontend.deleteAny(NodeFactory.createURI("http://example/g"),
                    target.getSubject(), target.getPredicate(), target.getObject());
            auto.commit();
        }
        assertFalse(contains(backend, triple(0)), "buffered delete must have been replayed before the pattern delete");
        assertFalse(contains(backend, triple(1)), "pattern delete missed its target");
    }

    /** Overflow flushes the full buffer once. Commit sends the remaining deletes in a second request. */
    @Test
    public void bufferOverflowFlushesWithoutHanging() {
        DatasetGraph backend = newBackend();
        AtomicInteger updateRequests = new AtomicInteger();
        var frontend = newCountingFrontend(backend, updateRequests);

        int n = TxnSession.DELETE_BUFFER_CAPACITY + 5;
        try (AutoTxn auto = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            for (int i = 0; i < n; ++i) {
                frontend.delete(quad(i)); // deleting absent quads: valid no-ops, keeps the test focused on batching
            }
            auto.commit();
        }
        assertEquals(2, updateRequests.get(),
            "expected exactly one overflow barrier flush plus the final commit flush");
    }
}
