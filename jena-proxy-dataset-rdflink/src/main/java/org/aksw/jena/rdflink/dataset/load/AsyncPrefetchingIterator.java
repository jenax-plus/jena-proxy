package org.aksw.jena.rdflink.dataset.load;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.atlas.iterator.IteratorCloseable;

/**
 * One batch being consumed and at most one future batch. Each refill returns
 * control to the transaction worker even if the caller stops reading.
 */
public class AsyncPrefetchingIterator<T, I extends Iterator<T>> implements IteratorCloseable<T> {
    private final WorkerThreadBase worker;
    private final Supplier<I> iteratorSupplier;
    private final int batchSize;
    private final int threshold;

    private I iterator; // worker only
    private List<T> batch = List.of();
    private int index;
    private Future<List<T>> pending;
    private boolean exhausted;
    private boolean closed;
    private long position;

    public AsyncPrefetchingIterator(Executor executor, Supplier<I> iteratorSupplier, int batchSize, int threshold) {
        if (batchSize <= 0 || threshold < 0 || threshold > batchSize) {
            throw new IllegalArgumentException("Expected 0 <= threshold <= batchSize and a positive batchSize");
        }
        this.worker = new WorkerThreadBase(Objects.requireNonNull(executor));
        this.iteratorSupplier = Objects.requireNonNull(iteratorSupplier);
        this.batchSize = batchSize;
        this.threshold = threshold;
    }

    /** Retained for callers using the original marker-based API. */
    public AsyncPrefetchingIterator(Executor executor, Supplier<I> supplier, T poison, int batchSize, int threshold) {
        this(executor, supplier, batchSize, threshold);
    }

    /** Detach an item from any resources tied to the backend and/or the worker thread. */
    protected T detach(T item) {
        return item;
    }

    /** Worker only, including when reading metadata before the first refill. */
    protected I getOrCreateBackend() {
        if (iterator == null) {
            iterator = iteratorSupplier.get();
        }
        return iterator;
    }

    protected WorkerThreadBase worker() {
        return worker;
    }

    protected long position() {
        return position;
    }

    private List<T> fetch() {
        I it = getOrCreateBackend();
        List<T> result = new ArrayList<>(batchSize);
        while (result.size() < batchSize && it.hasNext()) {
            result.add(detach(it.next()));
        }
        return result;
    }

    @Override
    public boolean hasNext() {
        if (closed) {
            return false;
        }
        if (index < batch.size()) {
            return true;
        }
        if (!exhausted) {
            batch = pending == null ? worker.submitAndAwait(this::fetch) : WorkerThreadBase.await(pending);
            pending = null;
            index = 0;
            exhausted = batch.size() < batchSize;
            if (!batch.isEmpty()) {
                return true;
            }
        }
        close();
        return false;
    }

    @Override
    public T next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        if (!exhausted && pending == null && batch.size() - index - 1 <= threshold) {
            pending = worker.submit(this::fetch);
        }
        ++position;
        return batch.get(index++);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        pending = null;
        batch = List.of();
        // Transaction completion already closed all outstanding queries.
        if (worker.es instanceof LoadSession session && !session.isActive()) {
            return;
        }
        // FIFO order puts close after any bounded refill, without interrupting
        // the transaction worker or racing the backend iterator.
        worker.submitAndAwait(() -> {
            if (iterator != null) {
                Iter.close(iterator);
            }
        });
    }
}
