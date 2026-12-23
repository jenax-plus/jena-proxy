package org.aksw.jena.rdflink.dataset.load;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

public class IteratorBlockingQueue<T> implements Iterator<T> {
    private BlockingQueue<T> queue;
    private long pollTimeout;
    private TimeUnit pollTimeUnit;

    private boolean finished = false;
    private T slot = null;
    private boolean slotSet = false;
    private T endMarker;

    public IteratorBlockingQueue(BlockingQueue<T> queue, T endMarker, long pollTimeout, TimeUnit pollTimeUnit) {
        this.queue = Objects.requireNonNull(queue);
        this.endMarker = Objects.requireNonNull(endMarker);

        this.pollTimeout = pollTimeout;
        this.pollTimeUnit = pollTimeUnit;
    }

    protected boolean abortPrematurely() {
        return false;
    }

    @Override
    public boolean hasNext() {
        System.out.println("HasNext called!");
        if ( finished )
            return false;
        if ( slotSet )
            return true;
        boolean aborted = abortPrematurely();
        if (!aborted) {
            try {
                // TODO: Polling empty queue returns null...
                // After hitting timeout, should probably repoll abort condition.
                slot = queue.poll(pollTimeout, pollTimeUnit);
                slotSet = true;
            } catch (InterruptedException e) {
                aborted = true;
            }
        }
        if ( aborted || slot == endMarker ) {
            finished = true;
            slot = null;
            slotSet = false;
            return false;
        }
        return true;
    }

    @Override
    public T next() {
        if ( !hasNext() )
            throw new NoSuchElementException();
        T item = slot;
        slot = null;
        slotSet = false;
        System.out.println("Returned " + item);
        if (item == null) {
            System.out.println("WTF");
        }
        return item;
    }
}
