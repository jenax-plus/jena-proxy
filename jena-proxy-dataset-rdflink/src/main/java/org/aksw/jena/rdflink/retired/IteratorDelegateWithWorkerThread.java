package org.aksw.jena.rdflink.retired;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;

import org.aksw.jena.rdflink.dataset.load.WorkerThreadBase;
import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.atlas.iterator.IteratorSlotted;

public class IteratorDelegateWithWorkerThread<T, I extends Iterator<T>>
    extends IteratorSlotted<T>
{
    protected WorkerThreadBase helper;

    /** Number of items to transfer in batch from the worker thread to the calling thread */
    protected int batchSize;
    protected I delegate;

    protected Iterator<T> currentBatchIt;

    public IteratorDelegateWithWorkerThread(I delegate, ExecutorService es) {
        this(delegate, es, 128);
    }

    public IteratorDelegateWithWorkerThread(I delegate, ExecutorService es, int batchSize) {
        super();
        this.helper = new WorkerThreadBase(es);
        this.delegate = delegate;
        this.batchSize = batchSize;
    }

    public I getDelegate() {
        return delegate;
    }

    /** Certain objects such as TDB2 Bindings must be copied in order to detach them from
     * resources that are free'd when the iterator is closed.
     */
    protected T copy(T item) {
        return item;
    }

    protected Iterator<T> prefetch() {
        List<T> batch = helper.submitAndAwait(() -> {
            Iterator<T> d = delegate;
            List<T> r = new ArrayList<>(batchSize);
            for (int i = 0; i < batchSize && d.hasNext(); ++i) {
                T rawItem = d.next();
                T item = copy(rawItem);
                r.add(item);
            }
            return r;
        });
        return batch.isEmpty() ? null : batch.iterator();
    }

    // Note: The worker is blocked while retrieving so in that case any close signal won't get through
    @Override
    public void closeIterator() {
        helper.submit(() -> Iter.close(getDelegate()));
    }

    @Override
    protected T moveToNext() {
        while (true) {
            if (currentBatchIt.hasNext()) {
                return currentBatchIt.next();
            } else {
                currentBatchIt = prefetch();

                if (!currentBatchIt.hasNext()) {
                    return null;
                }
            }
        }
    }

    @Override
    protected boolean hasMore() { return true; }
}