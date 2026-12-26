package org.aksw.jena.rdflink.dataset.load;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.exception.UncheckedInterruptedException;

/** A single-consumer iterator. An explicit marker or a configured timeout ends the stream. */
public class IteratorBlockingQueue<T> implements Iterator<T> {
    private final BlockingQueue<T> queue;
    private final T endMarker;
    private final long timeout;
    private final TimeUnit unit;

    private boolean finished;
    private T slot;

    /** Wait indefinitely between items, even if the producer is idle. */
    public IteratorBlockingQueue(BlockingQueue<T> queue, T endMarker) {
        this(queue, endMarker, -1, TimeUnit.NANOSECONDS);
    }

    public IteratorBlockingQueue(BlockingQueue<T> queue, T endMarker, long timeout, TimeUnit unit) {
        this.queue = Objects.requireNonNull(queue);
        this.endMarker = Objects.requireNonNull(endMarker);
        this.timeout = timeout;
        this.unit = Objects.requireNonNull(unit);
    }

    protected boolean abortPrematurely() {
        return false;
    }

    @Override
    public boolean hasNext() {
        if (!finished && slot == null) {
            try {
                if (!abortPrematurely()) {
                    slot = timeout < 0 ? queue.take() : queue.poll(timeout, unit);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new UncheckedInterruptedException(e);
            }
            if (slot == null || slot == endMarker) {
                slot = null;
                finished = true;
            }
        }
        return !finished;
    }

    boolean isFinished() {
        return finished;
    }

    @Override
    public T next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        T result = slot;
        slot = null;
        return result;
    }
}
