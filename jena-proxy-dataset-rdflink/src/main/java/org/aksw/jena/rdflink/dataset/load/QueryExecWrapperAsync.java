package org.aksw.jena.rdflink.dataset.load;

import java.util.Iterator;
import java.util.concurrent.ExecutorService;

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

    public QueryExecWrapperAsync(QueryExec delegate, ExecutorService executorService) {
        super(executorService);
        this.delegate = delegate;
    }

    public QueryExec getDelegate() {
        return delegate;
    }

    @Override
    public DatasetGraph getDataset() {
        return submitNonExec(() -> getDelegate().getDataset());
    }

    @Override
    public Context getContext() {
        return submitNonExec(() -> getDelegate().getContext());
    }

    @Override
    public Query getQuery() {
        return submitNonExec(() -> getDelegate().getQuery());
    }

    @Override
    public String getQueryString() {
        return submitNonExec(() -> getDelegate().getQueryString());
    }

    @Override
    public RowSet select() {
        return new AsyncRowSet(es, () -> getDelegate().select());
        // return submitAndAwait(() -> new RowSetDelegate(getDelegate().select(), es));
    }

    @Override
    public Graph construct(Graph graph) {
        return submitAndAwait(() -> getDelegate().construct(graph));
    }

    int batchSize = 128;
    int threshold = 64;
    JsonObject POISON = new JsonObject();


    @Override
    public Iterator<Triple> constructTriples() {
        return new AsyncPrefetchingIterator<>(es,
                () -> getDelegate().constructTriples(), Triple.ANY, batchSize, threshold);
    }

    @Override
    public Iterator<Quad> constructQuads() {
        return new AsyncPrefetchingIterator<>(es,
                () -> getDelegate().constructQuads(), Quad.ANY, batchSize, threshold);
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
                () -> getDelegate().describeTriples(), Triple.ANY, batchSize, threshold);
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
                () -> getDelegate().execJsonItems(), POISON, batchSize, threshold);
    }

    @Override
    public void abort() {
        getDelegate().abort();
    }

    @Override
    public void close() {
        submitAndAwait(() -> getDelegate().close());
    }

    @Override
    public boolean isClosed() {
        return submitNonExec(() -> getDelegate().isClosed());
        // return submit(() -> getDelegate().isClosed());
    }
}
