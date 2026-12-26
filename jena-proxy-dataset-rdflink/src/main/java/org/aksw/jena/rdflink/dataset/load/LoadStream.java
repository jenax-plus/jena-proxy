package org.aksw.jena.rdflink.dataset.load;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.apache.commons.lang3.exception.UncheckedInterruptedException;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;

/** One continuous loadDataset call. Only the producer sends the end marker. */
final class LoadStream {
    enum Kind {
        DEFAULT, NAMED, MIXED;

        static Kind of(Quad quad) {
            return quad.isDefaultGraph() ? DEFAULT : NAMED;
        }
    }

    static final int CAPACITY = 128;

    final Kind kind;
    private final BlockingQueue<Quad> queue = new ArrayBlockingQueue<>(CAPACITY);
    private final FutureTask<Void> pending;

    LoadStream(ExecutorService worker, Consumer<DatasetGraph> load, Kind kind) {
        this.kind = kind;
        pending = new FutureTask<>(() -> consume(load), null);
        worker.execute(pending);
    }

    private void consume(Consumer<DatasetGraph> load) {
        var it = new IteratorBlockingQueue<>(queue, Quad.ANY) {
            @Override
            public boolean hasNext() {
                // A link may have consumed the interrupt. Never report normal EOF
                // on abort, or an HTTP writer could finish its POST.
                if (pending.isCancelled()) {
                    throw new CancellationException("Load aborted");
                }
                return super.hasNext();
            }
        };
        load.accept(DatasetGraphOverIterator.forLoad(it, kind));
        if (!it.isFinished()) {
            throw new IllegalStateException("RDFLink returned before consuming the load stream");
        }
    }

    void add(Quad quad) {
        try {
            offer(quad);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UncheckedInterruptedException(e);
        }
    }

    // A failed consumer cannot free space. Check its future periodically while
    // under backpressure. This timeout never terminates an idle load.
    private void offer(Quad quad) throws InterruptedException {
        while (!pending.isDone()) {
            if (queue.offer(quad, 50, TimeUnit.MILLISECONDS)) {
                return;
            }
        }
        WorkerThreadBase.await(pending);
    }

    /** Interrupt the consumer even if it is waiting for input or HTTP demand. */
    boolean cancel() {
        return pending.cancel(true);
    }

    void finish() {
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    offer(Quad.ANY);
                    break;
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            WorkerThreadBase.await(pending);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
