package org.aksw.jena.rdflink.dataset.load;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;

/** Dispatches backend operations to a transaction's worker. */
public class WorkerThreadBase {
    protected final Executor es;

    public WorkerThreadBase() {
        this(Executors.newSingleThreadExecutor());
    }

    public WorkerThreadBase(Executor es) {
        this.es = es;
    }

    public static <T> T submitAndAwait(Executor executor, Callable<T> callable) {
        FutureTask<T> task = new FutureTask<>(callable);
        executor.execute(task);
        return await(task);
    }

    // Don't abandon an in-flight begin, commit or cleanup on interruption.
    // Restore the caller's interrupt flag after observing the result.
    static <T> T await(Future<T> task) {
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    return task.get();
                } catch (InterruptedException e) {
                    interrupted = true;
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof RuntimeException re) throw re;
                    if (cause instanceof Error err) throw err;
                    throw new RuntimeException(cause);
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public Future<?> submit(Runnable runnable) {
        return submit(Executors.callable(runnable));
    }

    public <T> Future<T> submit(Callable<T> callable) {
        FutureTask<T> task = new FutureTask<>(callable);
        es.execute(task);
        return task;
    }

    public void submitAndAwait(Runnable runnable) {
        submitAndAwait(Executors.callable(runnable));
    }

    public <T> T submitAndAwait(Callable<T> callable) {
        return submitAndAwait(es, callable);
    }
}
