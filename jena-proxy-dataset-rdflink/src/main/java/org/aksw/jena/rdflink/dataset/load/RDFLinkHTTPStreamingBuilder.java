package org.aksw.jena.rdflink.dataset.load;

import org.apache.jena.rdflink.RDFLinkHTTPBuilder;

/** Wrap the standard HTTP link after Jena has resolved its endpoints and RDF formats. */
public class RDFLinkHTTPStreamingBuilder extends RDFLinkHTTPBuilder {
    public RDFLinkHTTPStreamingBuilder() {
        creator(ignored -> new RDFLinkHTTPStreaming(super.buildConnection(), outputQuads));
    }
}
