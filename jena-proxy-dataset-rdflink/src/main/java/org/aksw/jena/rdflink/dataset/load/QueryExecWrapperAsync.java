package org.aksw.jena.rdflink.dataset.load;

import java.util.Iterator;
import java.util.concurrent.Executor;

import org.apache.jena.atlas.json.JsonArray;
import org.apache.jena.atlas.json.JsonObject;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.Query;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.exec.QueryExec;
import org.apache.jena.sparql.exec.RowSet;
import org.apache.jena.sparql.util.Context;

public class QueryExecWrapperAsync
    extends WorkerThreadBase
    implements QueryExec
{
    protected QueryExec delegate;

    public QueryExecWrapperAsync(QueryExec delegate, Executor executorService) {
        super(executorService);
        this.delegate = delegate;
    }

    public QueryExec getDelegate() {
        return delegate;
    }

    @Override
    public DatasetGraph getDataset() {
        return submitAndAwait(() -> getDelegate().getDataset());
    }

    @Override
    public Context getContext() {
        return submitAndAwait(() -> getDelegate().getContext());
    }

    @Override
    public Query getQuery() {
        return submitAndAwait(() -> getDelegate().getQuery());
    }

    @Override
    public String getQueryString() {
        return submitAndAwait(() -> getDelegate().getQueryString());
    }

    @Override
    public RowSet select() {
        return new AsyncRowSet(es, () -> getDelegate().select());
    }

    @Override
    public Graph construct(Graph graph) {
        return submitAndAwait(() -> getDelegate().construct(graph));
    }

    private static final int BATCH_SIZE = 128;
    private static final int THRESHOLD = 64;

    @Override
    public Iterator<Triple> constructTriples() {
        return new AsyncPrefetchingIterator<>(es,
                () -> getDelegate().constructTriples(), BATCH_SIZE, THRESHOLD);
    }

    @Override
    public Iterator<Quad> constructQuads() {
        return new AsyncPrefetchingIterator<>(es,
                () -> getDelegate().constructQuads(), BATCH_SIZE, THRESHOLD);
    }

    @Override
    public DatasetGraph constructDataset(DatasetGraph dataset) {
        return submitAndAwait(() -> getDelegate().constructDataset(dataset));
    }

    @Override
    public Graph describe(Graph graph) {
        return submitAndAwait(() -> getDelegate().describe(graph));
    }

    @Override
    public Iterator<Triple> describeTriples() {
        return new AsyncPrefetchingIterator<>(es,
                () -> getDelegate().describeTriples(), BATCH_SIZE, THRESHOLD);
    }

    @Override
    public boolean ask() {
        return submitAndAwait(() -> getDelegate().ask());
    }

    @Override
    public JsonArray execJson() {
        return submitAndAwait(() -> getDelegate().execJson());
    }

    @Override
    public Iterator<JsonObject> execJsonItems() {
        return new AsyncPrefetchingIterator<>(es,
                () -> getDelegate().execJsonItems(), BATCH_SIZE, THRESHOLD);
    }

    @Override
    public void abort() {
        // Cancellation must be able to interrupt a running query.
        getDelegate().abort();
    }

    @Override
    public void close() {
        submitAndAwait(() -> getDelegate().close());
    }

    @Override
    public boolean isClosed() {
        return submitAndAwait(() -> getDelegate().isClosed());
    }
}
