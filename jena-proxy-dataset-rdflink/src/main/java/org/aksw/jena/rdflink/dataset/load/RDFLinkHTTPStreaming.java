package org.aksw.jena.rdflink.dataset.load;

import java.io.OutputStream;
import java.net.http.HttpRequest;
import java.util.Iterator;
import java.util.Objects;

import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.http.AsyncHttpRDF;
import org.apache.jena.http.HttpLib;
import org.apache.jena.rdflink.RDFLinkHTTP;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.riot.RDFLanguages;
import org.apache.jena.riot.system.StreamRDF;
import org.apache.jena.riot.system.StreamRDFOps;
import org.apache.jena.riot.system.StreamRDFWriter;
import org.apache.jena.sparql.ARQException;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;

/**
 * Streams dataset POSTs without materializing the HTTP body. The source may
 * be consumed only once. Authentication retries before subscription are safe,
 * but the client cannot resend an upload once it has subscribed.
 */
public class RDFLinkHTTPStreaming extends RDFLinkWrapperBase {
    private final RDFFormat format;

    public RDFLinkHTTPStreaming(RDFLinkHTTP link, RDFFormat format) {
        super(link);
        if (!RDFLanguages.isQuads(Objects.requireNonNull(format).getLang())) {
            throw new IllegalArgumentException("Expected a dataset format, got " + format);
        }
        // A language name such as "trig" may resolve to a non-streaming pretty printer.
        this.format = StreamRDFWriter.registered(format)
                ? format : StreamRDFWriter.defaultSerialization(format.getLang());
        if (this.format == null) {
            throw new IllegalArgumentException("No streaming writer for " + format);
        }
    }

    @Override
    public RDFLinkHTTP getDelegate() {
        return (RDFLinkHTTP)super.getDelegate();
    }

    @Override
    public void loadDataset(DatasetGraph dataset) {
        RDFLinkHTTP link = getDelegate();
        if (link.isClosed()) {
            throw new ARQException("Connection closed");
        }
        String endpoint = link.getGraphStoreEndpoint();
        if (endpoint == null) {
            throw new ARQException("No graph store endpoint configured");
        }

        StreamingBodyPublisher body = new StreamingBodyPublisher();
        HttpRequest request = HttpLib.requestBuilderFor(endpoint)
                .uri(HttpLib.toRequestURI(endpoint))
                .expectContinue(true)
                .header("Content-Type", format.getLang().getHeaderString())
                .POST(body)
                .build();

        // Keep RIOT and the source iterator on the transaction owner. The HTTP
        // client can reject the request before it subscribes or during a load.
        var response = HttpLib.executeAsync(link.getHttpClient(), request);
        response.whenComplete((result, error) -> body.cancel());
        boolean complete;
        try {
            complete = body.write(out -> serialize(dataset, out));
        } catch (RuntimeException | Error failure) {
            // The caller can be interrupted while still waiting for 100 Continue.
            if (!response.cancel(true)) {
                response.thenAccept(HttpLib::finishResponse);
            }
            throw failure;
        }
        HttpLib.handleResponseNoBody(AsyncHttpRDF.getOrElseThrow(response, request));
        if (!complete) {
            throw new ARQException("HTTP exchange ended before the upload finished");
        }
    }

    private void serialize(DatasetGraph dataset, OutputStream out) {
        StreamRDF sink = StreamRDFWriter.getWriterStream(out, format);
        sink.start();
        StreamRDFOps.sendPrefixesToStream(dataset.prefixes(), sink);
        Iterator<Quad> quads = dataset.find();
        try {
            quads.forEachRemaining(q -> {
                if (q.isDefaultGraph()) {
                    sink.triple(q.asTriple());
                } else {
                    sink.quad(q);
                }
            });
        } finally {
            Iter.close(quads);
        }
        sink.finish();
    }
}
