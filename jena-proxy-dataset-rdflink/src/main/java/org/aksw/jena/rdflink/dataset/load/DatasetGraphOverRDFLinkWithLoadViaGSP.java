package org.aksw.jena.rdflink.dataset.load;

import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.aksw.jena.rdflink.dataset.DatasetGraphOverRDFLink;
import org.aksw.jena.sparql.core.remote.DsgSparqlExecutor;
import org.apache.jena.query.Query;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.query.TxnType;
import org.apache.jena.rdflink.RDFLink;
import org.apache.jena.sparql.JenaTransactionException;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.core.Transactional;
import org.apache.jena.sparql.exec.QueryExec;
import org.apache.jena.sparql.exec.UpdateExec;
import org.apache.jena.update.UpdateRequest;

/**
 * Consecutive adds in a transaction feed a bounded RDFLink.loadDataset stream.
 * By default, switching between default and named graphs drains the stream.
 * Switching between two named graphs keeps it open. Other backend operations
 * and transaction completion drain it too. Idle time never commits a transaction.
 *
 * The client owns the session and its iterators. Only the session's worker
 * accesses the superclass's thread-local transaction link. Rollback depends
 * on the capabilities of that link.
 */
public abstract class DatasetGraphOverRDFLinkWithLoadViaGSP extends DatasetGraphOverRDFLink {
    private final boolean separateDefaultAndNamedGraphs;
    private final ThreadLocal<LoadSession> sessions = new ThreadLocal<>();
    private final Transactional backend = super.getTransactional();
    private final Transactional frontend = new TransactionalOverWorker();

    protected DatasetGraphOverRDFLinkWithLoadViaGSP(DsgSparqlExecutor execution, boolean supportsTransactions,
            boolean supportsTransactionAbort) {
        this(execution, supportsTransactions, supportsTransactionAbort, true);
    }

    /**
     * @param separateDefaultAndNamedGraphs keep the two graph categories in separate
     *     loads for writers such as Jena's default TriG writer. Set to false only
     *     if the link consumes all quads in one pass, e.g. with N-Quads.
     */
    protected DatasetGraphOverRDFLinkWithLoadViaGSP(DsgSparqlExecutor execution, boolean supportsTransactions,
            boolean supportsTransactionAbort, boolean separateDefaultAndNamedGraphs) {
        super(execution, supportsTransactions, supportsTransactionAbort);
        this.separateDefaultAndNamedGraphs = separateDefaultAndNamedGraphs;
    }

    public static ThreadPoolExecutor newExecutor() {
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());
    }

    @Override
    protected Transactional getTransactional() {
        return frontend;
    }

    @Override
    public void add(Quad quad) {
        if (!quad.isConcrete()) {
            throw new IllegalArgumentException("Concrete quad expected.");
        }
        LoadSession session = sessions.get();
        if (session == null) {
            // With no transaction there is no later boundary at which to flush.
            try (RDFLink link = newLink()) {
                link.loadDataset(DatasetGraphOverIterator.forLoad(List.of(quad).iterator(), LoadStream.Kind.of(quad)));
            }
        } else {
            if (session.mode != ReadWrite.WRITE && !promote()) {
                throw new JenaTransactionException("Cannot add in a read transaction");
            }
            session.add(quad, separateDefaultAndNamedGraphs ? LoadStream.Kind.of(quad) : LoadStream.Kind.MIXED);
        }
    }

    @Override
    protected QueryExec query(Query query) {
        LoadSession session = sessions.get();
        return session == null ? super.query(query)
                : session.track(session.call(() -> super.query(query)));
    }

    // Inherited delete(Quad) uses the regular synchronous SPARQL update path.
    @Override
    protected UpdateExec update(UpdateRequest request) {
        LoadSession session = sessions.get();
        return session == null ? super.update(request)
                : new UpdateExecWrapperAsync(session.call(() -> super.update(request)), session);
    }

    private LoadSession requireSession() {
        LoadSession session = sessions.get();
        if (session == null || session.mode == null) {
            throw new JenaTransactionException("Not in a transaction");
        }
        return session;
    }

    private final class TransactionalOverWorker implements Transactional {
        @Override
        public void begin(TxnType type) {
            if (sessions.get() != null) {
                throw new JenaTransactionException("Transactions cannot be nested");
            }
            LoadSession session = new LoadSession(newExecutor(), type,
                    data -> activeLink().orElseThrow().loadDataset(data));
            try {
                session.call(() -> {
                    backend.begin(type);
                    return null;
                });
                sessions.set(session);
            } catch (RuntimeException | Error failure) {
                try {
                    session.end(() -> activeLink().ifPresent(RDFLink::close));
                } catch (RuntimeException | Error cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        }

        @Override
        public boolean promote(Promote mode) {
            LoadSession session = requireSession();
            boolean promoted = session.call(() -> backend.promote(mode));
            if (promoted) {
                session.mode = ReadWrite.WRITE;
            }
            return promoted;
        }

        @Override
        public void commit() {
            requireSession().commit(backend::commit);
        }

        @Override
        public void abort() {
            if (isInTransaction()) {
                requireSession().cleanup(backend::abort);
            }
        }

        @Override
        public void end() {
            LoadSession session = sessions.get();
            if (session != null) {
                try {
                    session.end(() -> {
                        try (RDFLink link = activeLink().orElseThrow()) {
                            backend.end();
                        }
                    });
                } finally {
                    sessions.remove();
                }
            }
        }

        // AutoTxn checks these before commit/abort. Waiting on the worker
        // here would deadlock while it is consuming an open load stream.
        @Override
        public boolean isInTransaction() {
            return transactionMode() != null;
        }

        @Override
        public ReadWrite transactionMode() {
            LoadSession session = sessions.get();
            return session == null ? null : session.mode;
        }

        @Override
        public TxnType transactionType() {
            return isInTransaction() ? sessions.get().type : null;
        }
    }
}
