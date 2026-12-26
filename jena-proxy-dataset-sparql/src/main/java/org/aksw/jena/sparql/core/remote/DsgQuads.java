package org.aksw.jena.sparql.core.remote;

import org.apache.jena.sparql.core.Quad;

/**
 * Quad preconditions shared by the SPARQL dataset graph and its executor.
 */
public final class DsgQuads {

    private DsgQuads() {
    }

    /**
     * Require the given quad to be concrete, see {@link Quad#isConcrete()}.
     *
     * <p>In the style of {@link java.util.Objects#requireNonNull}, the quad is
     * returned so callers can use it directly.
     *
     * @param quad the quad to check
     * @return the quad, if it is concrete
     * @throws IllegalArgumentException if the quad is not concrete
     */
    public static Quad requireConcreteQuad(Quad quad) {
        if (!quad.isConcrete()) {
            throw new IllegalArgumentException("Concrete quad expected.");
        }
        return quad;
    }
}