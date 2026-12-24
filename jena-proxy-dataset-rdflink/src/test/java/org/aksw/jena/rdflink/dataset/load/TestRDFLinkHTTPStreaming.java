package org.aksw.jena.rdflink.dataset.load;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.aksw.jena.rdflink.dataset.DatasetGraphOverRDFLink;
import org.aksw.jena.rdflink.dataset.assembler.DatasetAssemblerHTTP;
import org.apache.jena.assembler.Assembler;
import org.apache.jena.assembler.exceptions.AssemblerException;
import org.apache.jena.atlas.iterator.Iter;
import org.apache.jena.atlas.web.HttpException;
import org.apache.jena.fuseki.main.FusekiServer;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdflink.RDFLinkHTTP;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.DatasetGraphWrapper;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.system.AutoTxn;
import org.apache.jena.system.Txn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class TestRDFLinkHTTPStreaming {
    private static Resource config(String properties) {
        String ttl = """
                PREFIX jds: <https://w3id.org/aksw/jena/dataset#>
                <urn:root> a jds:DatasetHTTP ; %s .
                """.formatted(properties);
        return RDFParser.fromString(ttl, Lang.TURTLE).toModel().getResource("urn:root");
    }

    private static Quad quad(int i) {
        return Quad.create(i % 2 == 0 ? Quad.defaultGraphNodeGenerated : NodeFactory.createURI("urn:g"),
                NodeFactory.createURI("urn:subject:" + i), NodeFactory.createURI("urn:p"),
                NodeFactory.createLiteralString("value " + i));
    }

    @Test
    public void assemblerRequiresOptInAndUploadEndpoint() {
        for (String flag : new String[] { "", "; jds:loadViaGSP false" }) {
            var root = config("jds:destination <http://localhost/data> " + flag);
            var dataset = DatasetAssemblerHTTP.make(Assembler.general(), root);
            assertFalse(dataset instanceof DatasetGraphOverRDFLinkWithLoadViaGSP);
            try (var link = ((DatasetGraphOverRDFLink)dataset).newLink()) {
                assertInstanceOf(RDFLinkHTTP.class, link);
            }
        }
        var missing = config("jds:queryEndpoint <http://localhost/query> ; jds:loadViaGSP true");
        assertThrows(AssemblerException.class, () -> DatasetAssemblerHTTP.make(Assembler.general(), missing));
    }

    private static void assertCapabilities(String options, boolean transactions, boolean abort) {
        var root = config("jds:destination <http://localhost/data> " + options);
        var dataset = DatasetFactory.assemble(root).asDatasetGraph();
        assertEquals(transactions, dataset.supportsTransactions(), options);
        assertEquals(abort, dataset.supportsTransactionAbort(), options);
    }

    @Test
    public void transactionDefaultsFollowLoadViaGSP() {
        assertCapabilities("", false, false);
        assertCapabilities("; jds:loadViaGSP false", false, false);
        assertCapabilities("; jds:loadViaGSP true", true, false);
    }

    @Test
    public void explicitTransactionCapabilitiesOverrideDefaults() {
        assertCapabilities("; jds:supportsTransactions true", true, false);
        assertCapabilities("; jds:supportsTransactions true ; jds:supportsTransactionAbort true", true, true);
        assertCapabilities("; jds:loadViaGSP true ; jds:supportsTransactions false", false, false);
        assertCapabilities("; jds:loadViaGSP true ; jds:supportsTransactionAbort true", true, true);
    }

    @Test
    public void serverReadsBodyBeforeProducerFinishes() throws Exception {
        var prefix = new CompletableFuture<String>();
        var received = new CompletableFuture<Integer>();
        var requests = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/upload", exchange -> {
            try (exchange) {
                requests.incrementAndGet();
                assertEquals("POST", exchange.getRequestMethod());
                var headers = exchange.getRequestHeaders();
                assertTrue("100-continue".equalsIgnoreCase(headers.getFirst("Expect")), headers::toString);
                assertEquals("application/n-quads", headers.getFirst("Content-Type").split(";")[0]);
                assertNull(headers.getFirst("Content-Length"));
                var in = new BufferedReader(new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8));
                String first = in.readLine();
                prefix.complete(first);
                int count = 1;
                String last = first;
                for (String line; (line = in.readLine()) != null; ++count) {
                    last = line;
                }
                assertTrue(last.contains("<urn:subject:4096>"));
                exchange.sendResponseHeaders(204, -1);
                received.complete(count);
            } catch (Throwable failure) {
                prefix.completeExceptionally(failure);
                received.completeExceptionally(failure);
            }
        });
        server.start();
        try {
            var root = config("""
                    jds:destination <http://127.0.0.1:%1$d/data> ;
                    jds:gspEndpoint <http://127.0.0.1:%1$d/upload> ;
                    jds:quadsFormat "N-Quads" ;
                    jds:loadViaGSP true
                    """.formatted(server.getAddress().getPort()));
            DatasetGraph frontend = DatasetFactory.assemble(root).asDatasetGraph();
            try (AutoTxn txn = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
                for (int i = 0; i < 4096; ++i) {
                    frontend.add(quad(i));
                }
                // Do not finish the producer until real bytes have crossed the socket.
                // A buffered POST cannot pass this barrier, even if it sent headers.
                assertTrue(prefix.get(5, TimeUnit.SECONDS).contains("<urn:subject:0>"));
                assertFalse(received.isDone());
                frontend.add(quad(4096));
                txn.commit();
            }
            assertEquals(4097, received.get(5, TimeUnit.SECONDS));
            assertEquals(1, requests.get());
        } catch (Exception failure) {
            if (received.isCompletedExceptionally()) {
                received.join();
            }
            throw failure;
        } finally {
            server.stop(0);
        }
    }

    // HttpServer automatically sends 100 Continue. These tests need to decide
    // whether to challenge, reject or accept a POST based on its headers alone.
    private static BufferedReader requestReader(Socket socket) throws IOException {
        socket.setSoTimeout(5000);
        return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
    }

    private static Headers readHeaders(BufferedReader in) throws IOException {
        assertEquals("POST /data HTTP/1.1", in.readLine());
        var headers = new Headers();
        while (true) {
            String line = in.readLine();
            assertNotNull(line, "Connection closed before the end of the headers");
            if (line.isEmpty()) break;
            int colon = line.indexOf(':');
            headers.add(line.substring(0, colon), line.substring(colon + 1).trim());
        }
        assertTrue("100-continue".equalsIgnoreCase(headers.getFirst("Expect")));
        return headers;
    }

    private static DatasetGraph countedSource(AtomicInteger reads) {
        return new DatasetGraphOverIterator(List.of(quad(1)).iterator()) {
            @Override public Iterator<Quad> find() {
                reads.incrementAndGet();
                return super.find();
            }
        };
    }

    @Test
    public void rejectionBeforeContinueLeavesOneShotSourceUntouched() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor();
                var server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            var rejection = executor.submit(() -> {
                try (var socket = server.accept()) {
                    readHeaders(requestReader(socket));
                    String response = "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                    socket.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
                    return null;
                }
            });
            var reads = new AtomicInteger();
            try (var link = new RDFLinkHTTPStreamingBuilder()
                    .destination("http://127.0.0.1:" + server.getLocalPort() + "/data").build()) {
                assertTrue(link.isRemote());
                var error = assertThrows(HttpException.class, () -> link.loadDataset(countedSource(reads)));
                assertEquals(403, error.getStatusCode());
                rejection.get(5, TimeUnit.SECONDS);
                assertEquals(0, reads.get());
            }
        }
    }

    @Test
    public void basicAuthChallengeBeforeContinueNeedsNoReplay() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor();
                var server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            var root = config("""
                    jds:destination <http://127.0.0.1:%d/data> ;
                    jds:auth [ jds:user "alice" ; jds:pass "test" ] ;
                    jds:quadsFormat "N-Quads" ;
                    jds:loadViaGSP true
                    """.formatted(server.getLocalPort()));
            var frontend = (DatasetGraphOverRDFLink)DatasetAssemblerHTTP.make(Assembler.general(), root);
            var reads = new AtomicInteger();
            var upload = executor.submit(() -> {
                try (var link = frontend.newLink()) {
                    link.loadDataset(countedSource(reads));
                }
            });

            try (var socket = server.accept()) {
                var headers = readHeaders(requestReader(socket));
                assertNull(headers.getFirst("Authorization"));
                assertEquals(0, reads.get());
                String challenge = "HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"upload\"\r\n"
                        + "Content-Length: 0\r\nConnection: close\r\n\r\n";
                socket.getOutputStream().write(challenge.getBytes(StandardCharsets.US_ASCII));
            }
            try (var socket = server.accept()) {
                var in = requestReader(socket);
                var headers = readHeaders(in);
                String credentials = Base64.getEncoder().encodeToString("alice:test".getBytes(StandardCharsets.US_ASCII));
                assertEquals("Basic " + credentials, headers.getFirst("Authorization"));
                assertEquals(0, reads.get(), "Source opened before 100 Continue");
                var out = socket.getOutputStream();
                out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));

                assertTrue("chunked".equalsIgnoreCase(headers.getFirst("Transfer-Encoding")));
                // The fixture uses only ASCII, so one character is one wire byte.
                var body = new StringBuilder();
                for (int n; (n = Integer.parseInt(in.readLine(), 16)) != 0;) {
                    for (int i = 0; i < n; ++i) {
                        int ch = in.read();
                        assertTrue(ch >= 0, "Incomplete chunk");
                        body.append((char)ch);
                    }
                    assertEquals("", in.readLine());
                }
                assertEquals("", in.readLine());
                assertEquals(1, body.toString().lines().count());
                var data = RDFParser.fromString(body.toString(), Lang.NQUADS).toDatasetGraph();
                assertEquals(List.of(quad(1)), Iter.toList(data.find()));
                out.write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            }
            upload.get(5, TimeUnit.SECONDS);
            assertEquals(1, reads.get());
        }
    }

    // Leave a partial output buffer so draining can be distinguished from cancellation.
    private static final int VALID_QUADS = 4000;

    private record RemoteLoad(boolean aborted, int writes, long retained) {}

    @Test
    public void malformedUploadThroughFusekiRollsBackTruncatedStatement() throws Exception {
        var result = malformedUploadThroughFuseki(false);
        assertTrue(result.aborted(), result::toString);
        assertEquals(0, result.retained());
    }

    @Test
    public void malformedUploadThroughFusekiStopsForwardingAtStatementBoundary(TestReporter reporter) throws Exception {
        // Jena 6.4 can interpret a disconnect between statements as EOF and
        // commit the valid prefix. Servers that detect incomplete HTTP may abort.
        var result = malformedUploadThroughFuseki(true);
        reporter.publishEntry("Remote transaction at statement boundary", result.toString());
        assertEquals(result.aborted() ? 0 : result.writes(), result.retained());
    }

    private static RemoteLoad malformedUploadThroughFuseki(boolean aligned) throws Exception {
        var store = DatasetGraphFactory.createTxnMem();
        Txn.executeWrite(store, () -> store.add(quad(0)));
        var firstWrite = new CountDownLatch(1);
        var aborted = new CompletableFuture<Boolean>();
        var writes = new AtomicInteger();
        var observed = new DatasetGraphWrapper(store) {
            @Override public void add(Quad q) {
                super.add(q);
                writes.incrementAndGet();
                firstWrite.countDown();
            }
            @Override public void abort() {
                super.abort();
                aborted.complete(true);
            }
            @Override public void commit() {
                super.commit();
                aborted.complete(false);
            }
        };

        var remote = FusekiServer.create().loopback(true).port(0).add("/db", observed).build();
        remote.start();
        try {
            var root = config("""
                    jds:destination <http://localhost:%d/db/data> ;
                    jds:loadViaGSP true ;
                    jds:quadsFormat "N-Quads" ;
                    jds:supportsTransactionAbort true
                    """.formatted(remote.getPort()));
            var proxy = DatasetFactory.assemble(root).asDatasetGraph();
            var front = FusekiServer.create().loopback(true).port(0).add("/proxy", proxy).build();
            front.start();
            try {
                var endpoint = URI.create("http://localhost:" + front.getPort() + "/proxy/data");
                postMalformedFile(endpoint, firstWrite, aligned);
                // The remote request can outlive the front server's error response.
                boolean rolledBack = aborted.get(5, TimeUnit.SECONDS);
                assertTrue(writes.get() < VALID_QUADS, "Abort drained the entire upload");
                return Txn.calculateRead(store, () -> {
                    assertTrue(store.contains(quad(0)), "Pre-existing data must survive rollback");
                    return new RemoteLoad(rolledBack, writes.get(), Iter.count(store.find()) - 1);
                });
            } finally {
                front.stop();
            }
        } finally {
            remote.stop();
        }
    }

    private static void postMalformedFile(URI endpoint, CountDownLatch firstWrite, boolean aligned) throws Exception {
        var request = (HttpURLConnection)endpoint.toURL().openConnection();
        request.setRequestMethod("POST");
        request.setDoOutput(true);
        request.setChunkedStreamingMode(8192);
        request.setReadTimeout(5000);
        request.setRequestProperty("Content-Type", "multipart/form-data; boundary=part42");
        try {
            try (var out = request.getOutputStream()) {
                String header = "--part42\r\nContent-Disposition: form-data; name=\"file\"; filename=\"data.nq\"\r\n"
                        + "Content-Type: application/n-quads\r\n\r\n";
                out.write(header.getBytes(StandardCharsets.US_ASCII));
                // Each N-Quads line is 64 bytes, dividing the publisher's 16 KiB
                // buffers exactly. Extend just the first literal to shift all cuts
                // into a term for the rollback case.
                for (int i = 0; i < VALID_QUADS; ++i) {
                    String value = !aligned && i == 0 ? "x".repeat(37) : "x".repeat(13);
                    String line = "<http://ex/s" + (1000 + i) + "> <http://ex/p> \"" + value + "\" <http://ex/g> .\n";
                    out.write(line.getBytes(StandardCharsets.US_ASCII));
                }
                out.flush();
                // Force the parser error to occur after real writes in the remote transaction.
                assertTrue(firstWrite.await(5, TimeUnit.SECONDS), "No remote write before the malformed line");
                out.write("invalid RDF\r\n--part42--\r\n".getBytes(StandardCharsets.US_ASCII));
            }
            assertEquals(400, request.getResponseCode());
        } finally {
            request.disconnect();
        }
    }

    @Test
    public void defaultTriGStreamsMixedGraphsThroughFuseki() {
        var backend = DatasetGraphFactory.createTxnMem();
        var server = FusekiServer.create().loopback(true).port(0).add("/data", backend).build();
        server.start();
        try {
            var root = config("jds:destination <http://localhost:" + server.getPort() + "/data> ; jds:loadViaGSP true");
            var frontend = DatasetFactory.assemble(root).asDatasetGraph();
            Txn.executeWrite(frontend, () -> {
                for (int i = 0; i < 300; ++i) {
                    frontend.add(quad(i));
                }
                assertTrue(frontend.contains(quad(1)));
                frontend.add(quad(300));
            });
            Txn.executeRead(backend, () -> {
                assertEquals(301, Iter.count(backend.find()));
                for (int i = 0; i <= 300; ++i) {
                    assertTrue(backend.contains(quad(i)), "Missing quad " + i);
                }
            });
        } finally {
            server.stop();
        }
    }
}
