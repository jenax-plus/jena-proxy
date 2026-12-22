/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 *   SPDX-License-Identifier: Apache-2.0
 */

package org.aksw.jena.rdflink.dataset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.apache.jena.fuseki.main.FusekiServer;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.Dataset;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.DatasetGraphMapLink;
import org.apache.jena.sparql.core.GraphView;
import org.apache.jena.sparql.util.ExprUtils;
import org.junit.jupiter.api.Test;

/** Structural pins for {@code dsg:GraphViewProfiled}: a README-shaped composite must assemble the declared views. */
public class TestGraphViewProfiled {
    private static final Node REMOTE_GRAPH = NodeFactory.createURI("urn:remote:graph");

    /** Remote backend served in-process — no network; mirrors the stock graph-view assembler test's bootstrap. */
    private static DatasetGraph backend() {
        DatasetGraph result = DatasetGraphFactory.create();
        RDFParser.fromString("""
            PREFIX : <urn:>
            :default :p 99 .
            <urn:remote:graph> { :a :p 1 ; :q :b . }
            """, Lang.TRIG).parse(result);
        return result;
    }

    private static final String PROFILED_VIEWS = """
        <urn:view1> a dsg:GraphViewProfiled ;
            ja:dataset <urn:remote> ;
            dsg:profile "LANG(?o) = 'de'" , "?o >= 10" .
        <urn:view2> a dsg:GraphViewProfiled ;
            ja:dataset <urn:remote> ;
            ja:graphName <urn:remote:graph> ;
            dsg:profile "strstarts(str(?s), 'urn:s')" .
        """;

    private static String description(int port, String viewDeclarations) {
        return """
            PREFIX ja: <http://jena.hpl.hp.com/2005/11/Assembler#>
            PREFIX dsg: <https://w3id.org/aksw/jena/dataset#>
            <urn:dataset> a dsg:DatasetProxy ;
                ja:namedGraph [ ja:graphName <urn:g1> ; ja:graph <urn:view1> ] ;
                ja:namedGraph [ ja:graphName <urn:g2> ; ja:graph <urn:view2> ] .
            %s
            <urn:remote> a dsg:DatasetHTTP ; dsg:destination "http://localhost:%s/data" .
            """.formatted(viewDeclarations, port);
    }

    private static DatasetGraph assemble(int port, String viewDeclarations) {
        var model = RDFParser.fromString(description(port, viewDeclarations), Lang.TURTLE).toModel();
        Dataset ds = DatasetFactory.assemble(model.getResource("urn:dataset"));
        return ds.asDatasetGraph();
    }

    private static Model modelFor(DatasetGraph dataset, String graphName) {
        Graph g = dataset.getGraph(NodeFactory.createURI(graphName));
        return ModelFactory.createModelForGraph(g);
    }

    @Test void compositeAssemblesTheDeclaredViews() {
        DatasetGraph backend = backend();
        FusekiServer server = FusekiServer.create().port(0).add("/data", backend).build();
        server.start();
        try {
            DatasetGraph dataset = assemble(server.getPort(), PROFILED_VIEWS);

            // A dsg:DatasetProxy assembles an ordinary map-link dataset (README "Union default graph options")…
            assertInstanceOf(DatasetGraphMapLink.class, dataset);

            // …whose named-graph slots hold exactly the declared views.
            Graph g1 = dataset.getGraph(NodeFactory.createURI("urn:g1"));
            Graph g2 = dataset.getGraph(NodeFactory.createURI("urn:g2"));
            assertInstanceOf(GraphViewProfiled.class, g1);
            assertInstanceOf(GraphViewProfiled.class, g2);

            GraphViewProfiled v1 = (GraphViewProfiled)g1;
            GraphViewProfiled v2 = (GraphViewProfiled)g2;

            // Viewed-graph selection follows the stock semantics: absent ja:graphName => remote default graph.
            assertNull(v1.getGraphName(), "view without ja:graphName views the remote default graph");
            assertEquals(REMOTE_GRAPH, v2.getGraphName());

            // Backing dataset is the assembled remote — routing's (DatasetGraphOverRDFLink) cast depends on it.
            // Per-view assembly matches stock ViewGraphAssembler behavior: two views over one ja:dataset get
            // separately-assembled remotes, which routing handles fine.
            assertInstanceOf(DatasetGraphOverRDFLink.class, v1.getDataset());
            assertInstanceOf(DatasetGraphOverRDFLink.class, v2.getDataset());

            // Profile expressions round-trip through assembly, in declaration order.
            assertEquals(List.of(ExprUtils.parse("LANG(?o) = 'de'"), ExprUtils.parse("?o >= 10")),
                    v1.getProfiles());
            assertEquals(List.of(ExprUtils.parse("strstarts(str(?s), 'urn:s')")), v2.getProfiles());

            // The views still read through to the remote: default graph and named graph contents arrive.
            assertEquals(1, modelFor(dataset, "urn:g1").size(), "default-graph view reads the remote default graph");
            assertEquals(2, modelFor(dataset, "urn:g2").size(), "named-graph view reads its viewed graph");
        } finally {
            server.stop();
        }
    }

    @Test void plainViewGraphSlotsAreUnaffected() {
        DatasetGraph backend = backend();
        FusekiServer server = FusekiServer.create().port(0).add("/data", backend).build();
        server.start();
        try {
            String mixed = """
                <urn:view1> a dsg:GraphViewProfiled ;
                    ja:dataset <urn:remote> ;
                    dsg:profile "?o >= 10" .
                <urn:view2> a ja:ViewGraph ;
                    ja:dataset <urn:remote> ;
                    ja:graphName <urn:remote:graph> .
                """;
            DatasetGraph dataset = assemble(server.getPort(), mixed);

            Graph g1 = dataset.getGraph(NodeFactory.createURI("urn:g1"));
            Graph g2 = dataset.getGraph(NodeFactory.createURI("urn:g2"));
            assertInstanceOf(GraphViewProfiled.class, g1);
            assertTrue(g2 instanceof GraphView && !(g2 instanceof GraphViewProfiled),
                    "stock ja:ViewGraph slots keep their stock type");

            // Both still behave as views of the remote.
            assertEquals(1, modelFor(dataset, "urn:g1").size(), "profiled default-graph view reads through");
            assertEquals(2, modelFor(dataset, "urn:g2").size(), "stock view reads its named graph from the remote");
        } finally {
            server.stop();
        }
    }

    @Test void malformedProfileFailsAtAssemblyTime() {
        DatasetGraph backend = backend();
        FusekiServer server = FusekiServer.create().port(0).add("/data", backend).build();
        server.start();
        try {
            String broken = """
                <urn:view1> a dsg:GraphViewProfiled ;
                    ja:dataset <urn:remote> ;
                    dsg:profile "LANG(" .
                <urn:view2> a dsg:GraphViewProfiled ;
                    ja:dataset <urn:remote> .
                """;
            Exception ex = assertThrows(Exception.class, () -> assemble(server.getPort(), broken));
            Throwable cause = ex;
            boolean messageFound = false;
            while (cause != null) {
                if (cause.getMessage() != null && cause.getMessage().contains("LANG(")) {
                    messageFound = true;
                    break;
                }
                cause = cause.getCause();
            }
            assertTrue(messageFound, "failure names the offending profile string: " + ex);
        } finally {
            server.stop();
        }
    }
}