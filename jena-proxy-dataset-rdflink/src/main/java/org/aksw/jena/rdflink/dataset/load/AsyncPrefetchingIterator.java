package org.aksw.jena.rdflink.dataset.load;

import java.util.Iterator;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import org.apache.commons.lang3.exception.UncheckedInterruptedException;
import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.atlas.iterator.IteratorSlotted;

public class AsyncPrefetchingIterator<T, I extends Iterator<T>> extends IteratorSlotted<T> {
    private final ExecutorService executor;

    private final Supplier<I> iteratorSupplier;
    private I iterator;

    private final BlockingQueue<T> queue;
    private final T poison;

    // private final int batchSize;
    private final int threshold;

    private final FillUpTask fillUpTask = new FillUpTask();

    private Future<?> pendingFillUp = CompletableFuture.completedFuture(null);

    public AsyncPrefetchingIterator(ExecutorService executor, Supplier<I> iteratorSupplier,
            T poison,
            int batchSize, int threshold) {

        if (threshold > batchSize) {
            throw new IllegalArgumentException("threshold must not be greater than batchSize");
        }

        this.executor = Objects.requireNonNull(executor);
        this.iteratorSupplier = Objects.requireNonNull(iteratorSupplier);
        this.poison = poison; Objects.requireNonNull(poison);
        // this.batchSize = batchSize;
        this.threshold = threshold;
        this.queue = new ArrayBlockingQueue<>(batchSize);
    }

    protected ExecutorService getExecutor() {
        return executor;
    }

    private static <T> void forcePutPoison(BlockingQueue<T> queue, T poison) {
        while (true) {
            try {
                queue.put(poison);
                break;
            } catch (InterruptedException e1) {
                queue.clear();
            }
        }
    }

    class FillUpTask
        implements Runnable
    {
        @Override
        public void run() {
            // Iterator<T> iterator = getOrCreateBackend();
            int cap = queue.remainingCapacity();
            for (int i = 0; i < cap; ++i) {
                if (iterator.hasNext()) {
                    T item = iterator.next();
                    T detachedItem = detach(item);
                    try {
                        queue.put(detachedItem);
                    } catch (InterruptedException e) {
                        // XXX Signal abort to client?
                        forcePutPoison(queue, poison);
                    }
                } else {
                    forcePutPoison(queue, poison);
                }
            }
        }
    }

    protected T detach(T item) {
        return item;
    }

//    private Object lock = new Object();
    protected I getOrCreateBackend() {
        if (iterator == null) {
            try {
                iterator = executor.submit(iteratorSupplier::get).get();
            } catch (InterruptedException | ExecutionException e) {
                throw new RuntimeException(e);
            }
        }
        return iterator;
    }
//        if (iterator == null) {
//            synchronized (lock) {
//                if (iterator == null) {
//                    try {
//                        iterator = executor.submit(iteratorSupplier::get).get();
//
//                        if (isFinished()) {
//                            Iter.close(iterator);
//                        }
//                    } catch (InterruptedException | ExecutionException e) {
//                        throw new RuntimeException(e);
//                    }
//                }
//            }
//        }
//        return iterator;

    @Override
    protected T moveToNext() {
        getOrCreateBackend();

        if (queue.size() <= threshold) {
            // TODO Can we have a race here?
            // if it isn't done we will get items - if it is done then the queue has items  - or?
            if (pendingFillUp.isDone()) {
                pendingFillUp = executor.submit(fillUpTask);
            }
        }
        T result;
        try {
            result = queue.take();
            if (Objects.equals(result, poison)) {
                // Signals 'finished' to the base class - moveToNext will never be called again.
                return null;
            }
        } catch (InterruptedException e) {
            throw new UncheckedInterruptedException(e);
        }
        return result;
    }

    @Override
    protected void closeIterator() {
        pendingFillUp.cancel(true);

        if (iterator != null) {
            Iter.close(iterator);
        }

        // Cancel any task - we no longer care about it.
        // super.closeIterator();
    }

    @Override
    protected boolean hasMore() { return true; }
}
