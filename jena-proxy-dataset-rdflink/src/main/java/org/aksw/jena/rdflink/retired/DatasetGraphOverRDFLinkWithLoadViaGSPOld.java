package org.aksw.jena.rdflink.retired;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.aksw.jena.rdflink.dataset.DatasetGraphOverRDFLink;
import org.aksw.jena.rdflink.dataset.load.DatasetGraphOverIterator;
import org.aksw.jena.rdflink.dataset.load.IteratorBlockingQueue;
import org.aksw.jena.rdflink.dataset.load.QueryExecWrapperAsync;
import org.aksw.jena.sparql.core.remote.DsgSparqlExecutor;
import org.apache.jena.query.Query;
import org.apache.jena.query.ReadWrite;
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



//class SingleThreadFairDispatcher {
//    private final BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
//    private final Thread thread;
//
//    SingleThreadFairDispatcher() {
//        thread = new Thread(() -> {
//            while (!Thread.currentThread().isInterrupted()) {
//                try { queue.take().run(); }
//                catch (InterruptedException e) { break; }
//                catch (RuntimeException e) { /* log, keep serving */ }
//            }
//        });
//        thread.setDaemon(true);
//        thread.start();
//    }
//
//    void submit(Runnable r) { queue.add(r); }
//    boolean hasPending()    { return !queue.isEmpty(); }   // ← your fairness hook, no casts
//}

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
public abstract class DatasetGraphOverRDFLinkWithLoadViaGSPOld
    extends DatasetGraphOverRDFLink {

    protected DatasetGraphOverRDFLinkWithLoadViaGSPOld(DsgSparqlExecutor execution, boolean supportsTransactions,
            boolean supportsTransactionAbort) {
        super(execution, supportsTransactions, supportsTransactionAbort);

//        thread = new Thread(() -> {
//            while (!Thread.currentThread().isInterrupted()) {
//                try { taskQueue.take().run(); }
//                catch (InterruptedException e) { break; }
//                catch (RuntimeException e) { /* log, keep serving */ }
//            }
//        });
//        // thread.setDaemon(true); // Thread should complete; probably need our own shutdown hook that interrupts
//        thread.start();
    }

    //private final BlockingQueue<Runnable> taskQueue = new LinkedBlockingQueue<>();
    // BlockingQueue<Runnable> q = new LinkedBlockingQueue<>();
    private ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());

//    private final Thread thread;

//    public <T> Future<T> submit(Callable<T> task) {
//        CompletableFuture<T> f = new CompletableFuture<>();
//        taskQueue.add(() -> {
//            try   { f.complete(task.call()); }
//            catch (Throwable t) { f.completeExceptionally(t); }
//        });
//        return f;
//    }

//    void submit(Runnable r) {
//        taskQueue.add(r);
////        CompletableFuture<?> future = new CompletableFuture<>();
////        taskQueue.add(() -> {
////            try {
////                r.run();
////                future.complete(null);
////            } catch (Throwable t) {
////                future.completeExceptionally(t);
////            }
////        });
////        return future;
//    }
    //boolean hasPending()    { return !executor.getQueue().isEmpty(); }   // ← your fairness hook, no casts

//    private RDFLink link;
//
//
//    protected RDFLink getOrCreateLink() {
//        try {
//            return executor.submit(() -> newLink()).get();
//        } catch (InterruptedException | ExecutionException e) {
//            throw new RuntimeException(e);
//        }
//    }

//    private ExecutorService executor;
//
//    private BlockingQueue<Runnable> taskQueue = new ArrayBlockingQueue<Runnable>(32);

    private State state = null;
    // private Future<?> future = null;

    // The link has been created via the executor and is tied to its thread.
    // RDFLink link;

    sealed interface State extends Closeable, Runnable {
        @Override public default void close() {}
    }

    final class StateLoad implements State {
        protected static Quad POISON = Quad.ANY;
        protected BlockingQueue<Quad> queue = new ArrayBlockingQueue<Quad>(128);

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
                /** Fair play: If there are pending tasks and we spend more time than the poll interval then abort. */
                @Override
                protected boolean abortPrematurely() {
                    boolean abort = false;
                    boolean isEmptyQueue = executor.getQueue().isEmpty();
                    if (!isEmptyQueue) {
                        long nowMs = System.currentTimeMillis();
                        long elapsedMs = nowMs - startTimeMs;
                        abort = elapsedMs > pollTimeoutMs;
                        System.out.println("Additon iterator abort to timeout? " + abort);
                    }
                    return abort;
                }
            };
            DatasetGraph dsg = new DatasetGraphOverIterator(it);
            System.out.println("Passing dsg wrapper to loadDataset");
            try (AutoTxn txn = Txn.autoTxn(DatasetGraphOverRDFLinkWithLoadViaGSPOld.this, ReadWrite.WRITE)) {
                RDFLink link = activeLink().get();
                link.loadDataset(dsg);
            }

            System.out.println("Addition task terminated");


            // If queue is non empty then reschedule itself
            if (!queue.isEmpty()) {
                System.out.println("Data queue not empty - reschuduling");
                executor.submit(this);
            }

//            RDFLink link = newLink();
//            try {
//                link.loadDataset(dsg);
//            } finally {
//                link.close();
//            }
        }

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

    final record StateRunnable(Runnable runnable) implements State {
        @Override
        public void run() {
            runnable.run();
        }
    }

    final record StateIterate<T>(BlockingQueue<T> destination, T poison, Supplier<Iterator<T>> iteratorSupplier) implements State {
        @Override
        public void run() {
            Iterator<T> it = iteratorSupplier.get();
            try {
                it.forEachRemaining(item -> {
                    destination.add(item);
                });
            } finally {
                while (true) {
                    try {
                        destination.put(poison);
                        break;
                    } catch(InterruptedException e) {
                        destination.clear();
                    }
                }
            }
        }
    }

    // Future<T> currentAction();

//    void awaitFuture() {
//        try {
//            future.get();
//        } catch (InterruptedException | ExecutionException e) {
//            // Ignore
//        }
//    }

    @Override
    public void add(Quad quad) {
        StateLoad loadState = null;
        if (state instanceof StateLoad sl) {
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
        if (state instanceof StateDelete sl) {
            deleteState = sl;
        } else {
            deleteState = new StateDelete();
            submitState(deleteState);
        }
        deleteState.put(quad); // May block.
    }


    private void closeCurrentState() {
        if (state != null) {
            state.close();
            // awaitFuture(); // Wait for thread to complete.
        }
        state = null;
    }

    private void submitState(State newState) {
        closeCurrentState();
        state = newState;
        executor.submit(newState);
    }

    @Override
    protected QueryExec query(Query query) {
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
        throw new UnsupportedOperationException();
//        UpdateExec backend;
//        try {
//            backend = executor.submit(() -> super.update(updateRequest)).get();
//        } catch (InterruptedException | ExecutionException e) {
//            throw new RuntimeException(e);
//        }
//        return new QueryExecWrapperAsync(executor, backend);
    }

//    @Override
//    public RDFLink newLink() {
//        Executors.newSingleThreadExecutor();
//        return link;
//    }
}


//public class DatasetGraphTxnMaster
//    extends DatasetGraphBase
//{
//    private ThreadLocal<DatasetGraph> delegates = ThreadLocal.withInitial(() -> null);
//
//    public DatasetGraph getDelegate() {
//        DatasetGraph delegate = delegates.get();
//        if (delegate == null) {
//            //
//
//        }
//
//        delegates.remove();
//    }
//
//
//}
//
//
//public class DatasetGraphWrapperTxnSlave
//    extends DatasetGraphWrapper
//{
//    private ThreadLocal<DatasetGraph> delegates;
//
//
//    public DatasetGraphWrapperLoad(DatasetGraph dsg) {
//        super(dsg);
//    }
//
//    @Override
//    public void add(Quad quad) {
//        super.add(quad);
//    }
//}
//
//abstract class TransactionalWrapperWithWorkerThread<T extends Transactional>
//    extends WorkerThreadBase
//    implements Transactional
//{
//    public abstract T getDelegate();
//
//    private Transactional baseTransactional = TransactionalLock.createMRSW();
//
//    // Begin could create a fresh thread
//    @Override
//    public void begin(TxnType type) {
//        submit(() -> getDelegate().begin(type));
//    }
//
//    @Override
//    public void begin(ReadWrite readWrite) {
//        submit(() -> getDelegate().begin(readWrite));
//    }
//
//    @Override
//    public boolean promote(Promote mode) {
//        return submit(() -> getDelegate().promote(mode));
//    }
//
//    @Override
//    public void commit() {
//        submit(() -> getDelegate().commit());
//    }
//
//    @Override
//    public void abort() {
//        submit(() -> getDelegate().abort());
//    }
//
//    @Override
//    public void end() {
//        submit(() -> getDelegate().end());
//    }
//
//    @Override
//    public ReadWrite transactionMode() {
//        return submit(() -> getDelegate().transactionMode());
//    }
//
//    @Override
//    public TxnType transactionType() {
//        return submit(() -> getDelegate().transactionType());
//    }
//
//    @Override
//    public boolean isInTransaction() {
//        return submit(() -> getDelegate().isInTransaction());
//    }
//}
//
//class DatasetGraphDelegateWithWorkerThread
//    extends TransactionalWrapperWithWorkerThread<DatasetGraph>
//    implements DatasetGraph
//{
//    protected DatasetGraph delegate;
//
//    public DatasetGraphDelegateWithWorkerThread(DatasetGraph delegate) {
//        super();
//        this.delegate = delegate;
//    }
//
//    public static DatasetGraph wrap(DatasetGraph delegate) {
//        return new DatasetGraphDelegateWithWorkerThread(delegate);
//    }
//
//    @Override
//    public DatasetGraph getDelegate() {
//        return delegate;
//    }
//
//    @Override
//    public Graph getDefaultGraph() {
//        return submit(() -> getDelegate().getDefaultGraph());
//    }
//
//    @Override
//    public Graph getGraph(Node graphNode) {
//        return submit(() -> getDelegate().getGraph(graphNode));
//    }
//
//    @Override
//    public Graph getUnionGraph() {
//        return submit(() -> getDelegate().getUnionGraph());
//    }
//
//    @Override
//    public boolean containsGraph(Node graphNode) {
//        return submit(() -> getDelegate().containsGraph(graphNode));
//    }
//
//    //@Override
//    //public void setDefaultGraph(Graph g) {
//    //    submit(() -> getDelegate().setDefaultGraph(g));
//    //}
//
//    @Override
//    public void addGraph(Node graphName, Graph graph) {
//        submit(() -> getDelegate().addGraph(graphName, graph));
//    }
//
//    @Override
//    public void removeGraph(Node graphName) {
//        submit(() -> getDelegate().removeGraph(graphName));
//    }
//
//    @Override
//    public Iterator<Node> listGraphNodes() {
//        return submit(() -> new IteratorDelegateWithWorkerThread<>(getDelegate().listGraphNodes(), es));
//    }
//
//    @Override
//    public void add(Quad quad) {
//        submit(() -> getDelegate().add(quad));
//    }
//
//    @Override
//    public void delete(Quad quad) {
//        submit(() -> getDelegate().delete(quad));
//    }
//
//    @Override
//    public void add(Node g, Node s, Node p, Node o) {
//        submit(() -> getDelegate().add(g, s, p, o));
//    }
//
//    @Override
//    public void delete(Node g, Node s, Node p, Node o) {
//        submit(() -> getDelegate().delete(g, s, p, o));
//    }
//
//    @Override
//    public void deleteAny(Node g, Node s, Node p, Node o) {
//        submit(() -> getDelegate().deleteAny(g, s, p, o));
//    }
//
//    @Override
//    public Iterator<Quad> find(Quad quad) {
//        return submit(() -> new IteratorDelegateWithWorkerThread<>(getDelegate().find(quad), es));
//    }
//
//    @Override
//    public Iterator<Quad> find(Node g, Node s, Node p, Node o) {
//        return submit(() -> new IteratorDelegateWithWorkerThread<>(getDelegate().find(g, s, p, o), es));
//    }
//
//    @Override
//    public Iterator<Quad> findNG(Node g, Node s, Node p, Node o) {
//        return submit(() -> new IteratorDelegateWithWorkerThread<>(getDelegate().findNG(g, s, p, o), es));
//    }
//
//    @Override
//    public boolean contains(Node g, Node s, Node p, Node o) {
//        return submit(() -> getDelegate().contains(g, s, p, o));
//    }
//
//    @Override
//    public boolean contains(Quad quad) {
//        return submit(() -> getDelegate().contains(quad));
//    }
//
//    @Override
//    public void clear() {
//        submit(() -> getDelegate().clear());
//    }
//
//    @Override
//    public boolean isEmpty() {
//        return submit(() -> getDelegate().isEmpty());
//    }
//
//    @Override
//    public Lock getLock() {
//        return submit(() -> getDelegate().getLock());
//    }
//
//    @Override
//    public Context getContext() {
//        return submit(() -> getDelegate().getContext());
//    }
//
//    @Override
//    public long size() {
//        return submit(() -> getDelegate().size());
//    }
//
//    @Override
//    public synchronized void close() {
//        if (es == null || !es.isShutdown()) {
//            submit(() -> getDelegate().close());
//            es.shutdownNow();
//        }
//    }
//
//    @Override
//    public PrefixMap prefixes() {
//        return submit(() -> getDelegate().prefixes());
//    }
//
//    @Override
//    public boolean supportsTransactions() {
//        return submit(() -> getDelegate().supportsTransactions());
//    }
//
//}
//
//public class IteratorDelegateWithWorkerThread<T, I extends Iterator<T>>
//    extends PrefetchIterator<T>
//    implements IteratorCloseable<T>
//{
//    protected WorkerThreadBase helper;
//
//    /** Number of items to transfer in batch from the worker thread to the calling thread */
//    protected int batchSize;
//    protected I delegate;
//
//    public IteratorDelegateWithWorkerThread(I delegate, ExecutorService es) {
//        this(delegate, es, 128);
//    }
//
//    public IteratorDelegateWithWorkerThread(I delegate, ExecutorService es, int batchSize) {
//        super();
//        this.helper = new WorkerThreadBase(es);
//        this.delegate = delegate;
//        this.batchSize = batchSize;
//    }
//
//    public I getDelegate() {
//        return delegate;
//    }
//
//    /** Certain objects such as TDB2 Bindings must be copied in order to detach them from
//     * resources that are free'd when the iterator is closed.
//     */
//    protected T copy(T item) {
//        return item;
//    }
//
//    @Override
//    protected Iterator<T> prefetch() throws Exception {
//        List<T> batch = helper.submit(() -> {
//            I d = getDelegate();
//            List<T> r = new ArrayList<>();
//            for (int i = 0; i < batchSize && d.hasNext(); ++i) {
//                T rawItem = d.next();
//                T item = copy(rawItem);
//                r.add(item);
//            }
//            return r;
//        });
//        return batch.isEmpty() ? null : batch.iterator();
//    }
//
//    // Note: The worker is blocked while retrieving so in that case any close signal won't get through
//    @Override
//    public void close() {
//        helper.submit(() -> Iter.close(getDelegate()));
//    }
//}
