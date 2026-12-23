package org.aksw.jena.rdflink.retired;

import java.util.Collection;
import java.util.Iterator;

import org.aksw.jena.rdflink.dataset.load.DatasetGraphOverIterator;
import org.apache.jena.riot.writer.c14n.DatasetGraphOrdered;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;

/**
 * A simple dataset implementation that preserves the order of quads.
 * {@link DatasetGraph#find()} will return in insertion order.
 *
 * TODO Actually Jena's {@link DatasetGraphOrdered} could be changed to accept an arbitrary collection.
 *      Would remove the need for this class.
 */
public class DatasetGraphOverCollection<C extends Collection<Quad>> extends DatasetGraphOverIterator {
    protected C quads;

    public DatasetGraphOverCollection(C quads) {
        super(null);
        this.quads = quads;
    }

    protected Iterator<Quad> iterator() {
        return quads.iterator();
    }

    @Override
    public void add(Quad quad) {
        quads.add(quad);
    }

    @Override
    public void delete(Quad quad) {
        quads.remove(quad);
    }
}
