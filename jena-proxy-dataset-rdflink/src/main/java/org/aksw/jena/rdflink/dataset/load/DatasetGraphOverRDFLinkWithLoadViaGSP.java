package org.aksw.jena.rdflink.dataset.load;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.aksw.jena.rdflink.dataset.DatasetGraphOverRDFLink;
import org.aksw.jena.sparql.core.remote.DsgSparqlExecutor;
import org.apache.commons.io.IOUtils;
import org.apache.jena.query.Query;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.query.TxnType;
import org.apache.jena.rdflink.RDFLink;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.exec.QueryExec;
import org.apache.jena.sparql.exec.UpdateExec;
import org.apache.jena.sparql.modify.request.QuadDataAcc;
import org.apache.jena.sparql.modify.request.UpdateDataDelete;
import org.apache.jena.system.AutoTxn;
import org.apache.jena.system.Txn;
import org.apache.jena.update.UpdateRequest;

/**
 * Bidirectional streaming adapter with transaction thread affinity (succinctly summarized by ChatGPT).
 *
 * Add and delete calls put the graph into waiting state for a short while.
 * If new data arrives within the time window, it will be batched with the rest.
 *
 *
 * Adding a quad puts the graph into 'loading' state where the worker thread awaits data
 * until another method is called.
 *
 * Consecutive addition of quads adds to a blocking queue which the worker thread
 * passes to the RDFLink.
 *
 *
 * This class is not thread safe - instances must only be operated from the same thread.
 */
public abstract class DatasetGraphOverRDFLinkWithLoadViaGSP
    extends DatasetGraphOverRDFLink {

    protected DatasetGraphOverRDFLinkWithLoadViaGSP(DsgSparqlExecutor execution, boolean supportsTransactions,
            boolean supportsTransactionAbort) {
        super(execution, supportsTransactions, supportsTransactionAbort);
    }

    public static ThreadPoolExecutor newExecutor() {
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());
    }

    private ThreadLocal<ThreadPoolExecutor> executors = new ThreadLocal<>();


    // private ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());

    private State activeState = null;

    sealed interface State extends Closeable, Runnable {
        @Override public default void close() {}
    }

    final class StateLoad implements State {
        protected static Quad POISON = Quad.ANY;
        protected BlockingQueue<Quad> queue = new ArrayBlockingQueue<Quad>(128);

        // Invoked with the client's thread
        public void put(Quad quad) {
            try {
                queue.put(quad);
                System.out.println("Added: " + quad);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }

        // Run on the executor
        @Override
        public void run() {
            System.out.println("Addition task running");
            // Wait some time for data before giving up
            // How to avoid starvation? If there are other tasks waiting then just exit.
            // But if there are no tasks waiting then we could just continue.
            // Well, we could

            long startTimeMs = System.currentTimeMillis();
            long pollTimeoutMs = 50;

            Iterator<Quad> it = new IteratorBlockingQueue<>(queue, POISON, pollTimeoutMs, TimeUnit.MILLISECONDS) {
                // TODO This is likely wrong: Fair play: If there are pending tasks and we spend more time than the poll interval then abort.
                // All requests are expected to come from the same client thread, so it's not about fair play.
                // Its about coordinating data updates and data retrieval.
                @Override
                protected boolean abortPrematurely() {
                    return false;
                    /*
                    boolean abort = false;
                    boolean isEmptyQueue = executor.getQueue().isEmpty();
                    if (!isEmptyQueue) {
                        long nowMs = System.currentTimeMillis();
                        long elapsedMs = nowMs - startTimeMs;
                        abort = elapsedMs > pollTimeoutMs;
                        System.out.println("Additon iterator abort to timeout? " + abort);
                    }
                    return abort;
                    */
                }
            };
            DatasetGraph dsg = new DatasetGraphOverIterator(it);
            System.out.println("Passing dsg wrapper to loadDataset");
            try (AutoTxn txn = Txn.autoTxn(DatasetGraphOverRDFLinkWithLoadViaGSP.this, ReadWrite.WRITE)) {
                RDFLink link = activeLink().get();
                link.loadDataset(dsg);
            }

            System.out.println("Addition task terminated");
        }

        // Invoked by the client's thread
        @Override
        public void close() {
            System.out.println("Closing addition task");
            // Must make sure to put poison even on interrupt to unblock possibly waiting consumer!
            while (true) {
                try {
                    queue.put(POISON);
                    break;
                } catch (InterruptedException e) {
                    queue.clear();
                }
            }
            System.out.println("Closed addition task");
        }
    }

    final class StateDelete implements State {
        protected static Quad POISON = Quad.ANY;
        protected BlockingQueue<Quad> queue = new ArrayBlockingQueue<Quad>(128);

        public void put(Quad quad) {
            try {
                queue.put(quad);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }

        // Run on the executor
        @Override
        public void run() {
            // Wait some time for data before giving up
            // How to avoid starvation? If there are other tasks waiting then just exit.
            // But if there are no tasks waiting then we could just continue.

            int capacity = 1024;
            List<Quad> batch = new ArrayList<>(capacity);
            long timeout = 50;

            long now = System.currentTimeMillis();
            long maxEnd = now + timeout;
            while (true) {
                long remaining = maxEnd - now;
                if (remaining > 0) {
                    try {
                        Quad item = queue.poll(remaining, TimeUnit.MILLISECONDS);
                        batch.add(item);
                    } catch (InterruptedException e) {
                        break;
                    }
                    queue.drainTo(batch, capacity - batch.size());

                    Quad last = batch.getLast();
                    boolean poisonSeen = false;
                    if (last == POISON) {
                        poisonSeen = true;
                        batch.removeLast();
                    }

                    System.out.println("Passing " + batch.size() + " items to processing");
                    process(batch);

                    if (poisonSeen) {
                        break;
                    }

                    now = System.currentTimeMillis();
                } else {
                    break;
                }
            }
            System.out.println("Passing " + batch.size() + " items to processing");

            // If queue is non empty then reschedule itself
            // executor.submit(this);
        }

        private void process(List<Quad> batch) {
            UpdateDataDelete update = new UpdateDataDelete(new QuadDataAcc(batch));
            UpdateExec updateExec = update(new UpdateRequest(update));
            updateExec.execute();
        }

        @Override
        public void close() {
            // Must make sure to put poison even on interrupt to unblock possibly waiting consumer!
            while (true) {
                try {
                    queue.put(POISON);
                    break;
                } catch (InterruptedException e) {
                    queue.clear();
                }
            }
        }
    }

    @Override
    public void begin(TxnType txnType) {
        ThreadPoolExecutor executor = executors.get();
        if (executor == null) {
            executor = newExecutor();
            executors.set(executor);
        }
        executor.submit(() -> super.begin(txnType));
    }

    @Override
    public void end() {
        ExecutorService executor = executors.get();
        executor.submit(this::endActual);
        executor.shutdown();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            System.err.println("Abandoned executor that failed to terminate in time.");
        } finally {
            executors.remove();
        }
    }

    protected void endActual() {
        try {
            closeCurrentState();
        } finally {
            super.end();
        }
    }

    @Override
    public void add(Quad quad) {
        StateLoad loadState = null;
        if (activeState instanceof StateLoad sl) {
            loadState = sl;
        } else {
            loadState = new StateLoad();
            submitState(loadState);
        }
        loadState.put(quad); // May block.
    }

    @Override
    public void delete(Quad quad) {
        StateDelete deleteState = null;
        if (activeState instanceof StateDelete sl) {
            deleteState = sl;
        } else {
            deleteState = new StateDelete();
            submitState(deleteState);
        }
        deleteState.put(quad); // May block.
    }

    private void closeCurrentState() {
        IOUtils.closeQuietly(activeState);
        activeState = null;
    }

    private void submitState(State newState) {
        closeCurrentState();
        activeState = newState;
        ExecutorService executor = executors.get();
        executor.submit(newState);
    }

    @Override
    protected QueryExec query(Query query) {
        ExecutorService executor = executors.get();

        // For robustness we could pass all access to the QueryExec through the executor.
        // But usually only txn coordination and execution needs to be run on the executor.
        QueryExec backend;
        try {
            backend = executor.submit(() -> super.query(query)).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
        return new QueryExecWrapperAsync(backend, executor);
    }

    @Override
    protected UpdateExec update(UpdateRequest updateRequest) {
        ExecutorService executor = executors.get();

        // For robustness we could pass all access to the QueryExec through the executor.
        // But usually only txn coordination and execution needs to be run on the executor.
        UpdateExec backend;
        try {
            backend = executor.submit(() -> super.update(updateRequest)).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
        return new UpdateExecWrapperAsync(backend, executor);
    }
}

//
//
//final record StateRunnable(Runnable runnable) implements State {
//    @Override
//    public void run() {
//        runnable.run();
//    }
//}
//
//final record StateIterate<T>(BlockingQueue<T> destination, T poison, Supplier<Iterator<T>> iteratorSupplier) implements State {
//    @Override
//    public void run() {
//        Iterator<T> it = iteratorSupplier.get();
//        try {
//            it.forEachRemaining(item -> {
//                destination.add(item);
//            });
//        } finally {
//            while (true) {
//                try {
//                    destination.put(poison);
//                    break;
//                } catch(InterruptedException e) {
//                    destination.clear();
//                }
//            }
//        }
//    }
//}

// Future<T> currentAction();

//void awaitFuture() {
//    try {
//        future.get();
//    } catch (InterruptedException | ExecutionException e) {
//        // Ignore
//    }
//}

//@Override
//public void add(Quad quad) {
//    try {
//        queue.put(new TaskAdd(quad));
//    } catch (InterruptedException e) {
//        throw new UncheckedInterruptedException(e);
//    }
//}
//
