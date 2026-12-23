package org.aksw.jena.rdflink.dataset.load;

import java.util.Collections;
import java.util.Iterator;
import java.util.stream.Stream;

import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.query.TxnType;
import org.apache.jena.riot.system.PrefixMap;
import org.apache.jena.riot.system.PrefixMapFactory;
import org.apache.jena.riot.writer.c14n.DatasetGraphOrdered;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphQuads;
import org.apache.jena.sparql.core.GraphView;
import org.apache.jena.sparql.core.Match;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.core.Transactional;
import org.apache.jena.sparql.core.TransactionalLock;

/**
 * A simple dataset implementation that preserves the order of quads.
 * {@link DatasetGraph#find()} will return in insertion order.
 *
 * TODO Actually Jena's {@link DatasetGraphOrdered} could be changed to accept an arbitrary collection.
 *      Would remove the need for this class.
 */
public class DatasetGraphOverIterator extends DatasetGraphQuads {

    private Iterator<Quad> it;
    private PrefixMap prefixMap = PrefixMapFactory.create();

    public DatasetGraphOverIterator(Iterator<Quad> it) {
        super();
        this.it = it;
    }

    /**
     * TriG visits the default graph and named graphs separately. The inactive
     * view must be empty without advancing the shared, single-use iterator.
     * A link that calls find() directly sees the original quads in every mode.
     */
    static DatasetGraph forLoad(Iterator<Quad> quads, LoadStream.Kind kind) {
        return switch (kind) {
            case DEFAULT -> new DatasetGraphOverIterator(quads) {
                @Override
                public Iterator<Quad> findNG(Node g, Node s, Node p, Node o) {
                    return Collections.emptyIterator();
                }
            };
            case NAMED -> new DatasetGraphOverIterator(quads) {
                @Override
                public Graph getDefaultGraph() {
                    return Graph.emptyGraph;
                }
            };
            case MIXED -> new DatasetGraphOverIterator(quads) {
                // Refuse split scans instead of silently consuming the other graph category.
                @Override
                public Graph getDefaultGraph() {
                    throw new UnsupportedOperationException("Enable separateDefaultAndNamedGraphs for split scans");
                }

                @Override
                public Iterator<Quad> findNG(Node g, Node s, Node p, Node o) {
                    throw new UnsupportedOperationException("Enable separateDefaultAndNamedGraphs for split scans");
                }
            };
        };
    }

    @Override
    public PrefixMap prefixes() {
        return prefixMap;
    }

    @Override
    public Iterator<Quad> find() {
        return it;
    }

    protected Iterator<Quad> iterator() {
        return it;
    }

    @Override
    public Iterator<Quad> find(Node g, Node s, Node p, Node o) {
        return Iter.filter(iterator(), quad -> matches(quad, g, s, p, o));
    }

    @Override
    public Iterator<Quad> findNG(Node g, Node s, Node p, Node o) {
        return Iter.filter(iterator(), quad -> !quad.isDefaultGraph() && matches(quad, g, s, p, o));
    }

    @Override
    public Stream<Quad> stream(Node g, Node s, Node p, Node o) {
        return Iter.asStream(find(g, s, p, o));
    }

    @Override
    public Stream<Quad> stream() {
        return Iter.asStream(it);
    }

    @Override
    public void add(Quad quad) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void delete(Quad quad) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Graph getDefaultGraph() {
        return GraphView.createDefaultGraph(this);
    }

    @Override
    public Graph getGraph(Node graphNode) {
        return GraphView.createNamedGraph(this, graphNode);
    }

    private static boolean matches(Quad quadData, Node g, Node s, Node p, Node o) {
        // GraphView may request either Jena representation of the default graph.
        if (Quad.isDefaultGraph(g)) {
            return quadData.isDefaultGraph() && Match.match(quadData, Node.ANY, s, p, o);
        }
        return Match.match(quadData, g, s, p, o);
    }

    // ----
    private final Transactional txn = TransactionalLock.createMRSW();
    private final Transactional txn() {
        return txn;
    }

    @Override
    public void begin() {
        txn().begin();
    }

    @Override
    public void begin(TxnType txnType) {
        txn().begin(txnType);
    }

    @Override
    public void begin(ReadWrite mode) {
        txn().begin(mode);
    }

    @Override
    public boolean promote(Promote txnType) {
        return txn().promote(txnType);
    }

    @Override
    public void commit() {
        txn().commit();
    }

    @Override
    public void abort() {
        txn().abort();
    }

    @Override
    public boolean isInTransaction() {
        return txn().isInTransaction();
    }

    @Override
    public void end() {
        txn().end();
    }

    @Override
    public ReadWrite transactionMode() {
        return txn().transactionMode();
    }

    @Override
    public TxnType transactionType() {
        return txn().transactionType();
    }

    @Override
    public boolean supportsTransactions() {
        return true;
    }

    @Override
    public boolean supportsTransactionAbort() {
        return false;
    }
}
