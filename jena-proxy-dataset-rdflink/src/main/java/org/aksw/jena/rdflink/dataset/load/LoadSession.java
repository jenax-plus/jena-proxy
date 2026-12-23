package org.aksw.jena.rdflink.dataset.load;

import java.util.LinkedHashSet;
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
 */
final class LoadSession implements Executor {
    private final ExecutorService worker;
    private final Consumer<DatasetGraph> load;
    private final Set<QueryExec> queries = new LinkedHashSet<>();
    private LoadStream stream;
    private boolean failed;

    final TxnType type;
    ReadWrite mode;

    LoadSession(ExecutorService worker, TxnType type, Consumer<DatasetGraph> load) {
        this.worker = worker;
        this.type = type;
        this.mode = TxnType.initial(type);
        this.load = load;
    }

    boolean isActive() {
        return mode != null;
    }

    private void checkActive() {
        if (mode == null) {
            throw new JenaTransactionException("Transaction is no longer active");
        }
        if (failed) {
            throw new JenaTransactionException("Load failed, transaction must be aborted");
        }
    }

    void add(Quad quad, LoadStream.Kind kind) {
        checkActive();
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
        finishLoad();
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

    // Abort and end must reach the backend even when streaming failed.
    void cleanup(Runnable action) {
        try {
            finishLoad();
        } finally {
            try {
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
