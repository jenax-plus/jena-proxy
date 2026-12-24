package org.aksw.jena.rdflink.dataset.load;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.query.TxnType;
import org.apache.jena.sparql.JenaTransactionException;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.exec.QueryExec;

/**
 * Owned by one caller for the lifetime of a transaction. The session itself
 * is the executor exposed to lazy queries, so even a later refill or close
 * finishes any intervening load before it needs the worker.
 *
 * <p>The session coordinates two windowed write activities that share the
 * dispatch gate: an open {@link LoadStream} and a buffer of pending deletes.
 * Ordering invariant: every stream add predates every buffered delete, because
 * {@link #add(Quad, LoadStream.Kind)} flushes pending deletes before touching
 * the stream. Draining (finish load, then flush deletes) therefore always
 * replays writes in issue order.</p>
 */
final class TxnSession implements Executor {
    /** Deletes buffer client-side up to this many quads; overflow forces a synchronous barrier flush. */
    static final int DELETE_BUFFER_CAPACITY = 1024;

    private final ExecutorService worker;
    private final Consumer<DatasetGraph> load;
    private final Consumer<List<Quad>> deleteBatch;
    private final List<Quad> pendingDeletes = new ArrayList<>();
    private final Set<QueryExec> queries = new LinkedHashSet<>();
    private LoadStream stream;
    private boolean failed;

    final TxnType type;
    ReadWrite mode;

    TxnSession(ExecutorService worker, TxnType type, Consumer<DatasetGraph> load,
            Consumer<List<Quad>> deleteBatch) {
        this.worker = worker;
        this.type = type;
        this.mode = TxnType.initial(type);
        this.load = load;
        this.deleteBatch = deleteBatch;
    }

    boolean isActive() {
        return mode != null;
    }

    private void checkActive() {
        if (mode == null) {
            throw new JenaTransactionException("Transaction is no longer active");
        }
        if (failed) {
            throw new JenaTransactionException("A transactional write failed - the transaction must be aborted");
        }
    }

    void add(Quad quad, LoadStream.Kind kind) {
        checkActive();
        if (!pendingDeletes.isEmpty()) {
            // Ordering barrier: deletes issued before this add must be replayed first.
            drainPendingWrites();
        }
        if (stream != null && stream.kind != kind) {
            finishLoad();
        }
        if (stream == null) {
            stream = new LoadStream(worker, load, kind);
        }
        try {
            stream.add(quad);
        } catch (RuntimeException | Error e) {
            failed = true;
            throw e;
        }
    }

    /** Buffers a delete client-side. Overflow flushes synchronously as a backpressure barrier. */
    void bufferDelete(Quad quad) {
        checkActive();
        if (pendingDeletes.size() >= DELETE_BUFFER_CAPACITY) {
            drainPendingWrites();
        }
        pendingDeletes.add(quad);
    }

    /**
     * Replays all pending writes in issue order: the load stream first (its adds are always
     * older than the buffered deletes), then one batched delete update. Failures latch and
     * propagate to the caller - at the boundary that triggered this drain.
     */
    private void drainPendingWrites() {
        finishLoad();
        flushDeletes();
    }

    private void flushDeletes() {
        if (pendingDeletes.isEmpty()) {
            return;
        }
        List<Quad> batch = new ArrayList<>(pendingDeletes);
        pendingDeletes.clear();
        try {
            // Dispatch straight to the worker - NOT via execute(): the gate would recurse
            // into this same flush. finishLoad() above guarantees the worker is free, so no
            // ordering or deadlock hazard; the delete runs with link affinity on the worker.
            WorkerThreadBase.submitAndAwait(worker, () -> {
                deleteBatch.accept(batch);
                return null;
            });
        } catch (RuntimeException | Error e) {
            failed = true;
            throw e;
        }
    }

    private void finishLoad() {
        if (stream != null) {
            try {
                stream.finish();
            } catch (RuntimeException | Error e) {
                // A failed add may already have reported this same worker exception.
                if (!failed) {
                    failed = true;
                    throw e;
                }
            } finally {
                stream = null;
            }
        }
    }

    @Override
    public void execute(Runnable task) {
        checkActive();
        drainPendingWrites();
        worker.execute(task);
    }

    <T> T call(Callable<T> action) {
        return WorkerThreadBase.submitAndAwait(this, action);
    }

    QueryExec track(QueryExec query) {
        queries.add(query);
        return new QueryExecWrapperAsync(query, this) {
            @Override
            public void close() {
                if (queries.contains(query)) {
                    super.close();
                    queries.remove(query);
                }
            }
        };
    }

    // Only the worker closes the underlying query executions.
    private void closeQueries() {
        RuntimeException failure = null;
        for (QueryExec query : queries) {
            try {
                query.close();
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else if (e != failure) {
                    failure.addSuppressed(e);
                }
            }
        }
        queries.clear();
        if (failure != null) {
            throw failure;
        }
    }

    void commit(Runnable commit) {
        call(() -> {
            closeQueries();
            commit.run();
            return null;
        });
        mode = null;
    }

    void abort(Runnable abort) {
        // Leave an already completed load for finishLoad() to report any failure.
        if (stream != null && stream.cancel()) {
            stream = null;
        }
        cleanup(abort);
    }

    // Abort and end discard pending deletes and must reach the backend even
    // when the load failed. Only end without an explicit abort drains an open load.
    private void cleanup(Runnable action) {
        pendingDeletes.clear();
        try {
            finishLoad();
        } finally {
            try {
                // A cancelled future can be done while its consumer is unwinding.
                // Submitting to the same single worker orders cleanup after it exits.
                WorkerThreadBase.await(worker.submit(() -> closeAndRun(action)));
            } finally {
                mode = null;
            }
        }
    }

    private void closeAndRun(Runnable action) {
        try {
            closeQueries();
        } finally {
            action.run();
        }
    }

    void end(Runnable end) {
        try {
            cleanup(end);
        } finally {
            worker.close();
        }
    }
}
