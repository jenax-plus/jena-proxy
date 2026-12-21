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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;

import org.apache.jena.assembler.exceptions.AssemblerException;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.GraphView;
import org.apache.jena.sparql.engine.binding.Binding;
import org.apache.jena.sparql.engine.binding.BindingFactory;
import org.apache.jena.sparql.exec.QueryExec;
import org.apache.jena.update.UpdateExecutionFactory;
import org.apache.jena.update.UpdateFactory;
import org.junit.jupiter.api.Test;

/** Pins for {@code dsg:DatasetLocalLink}: a federation source whose RDFLink terminates in-process on another
 * assembled dataset. No server, no ports — the composite engine routes and executes exactly as it does over
 * HTTP (same {@link DatasetGraphOverRDFLink} type detection and dispatch), which makes local links the fast
 * fixture for profile-pruning suites and embedded deployments alike. */
public class TestDatasetLocalLink {

    private static final String PREFIXES = """
        PREFIX ja: <http://jena.hpl.hp.com/2005/11/Assembler#>
        PREFIX dsg: <https://w3id.org/aksw/jena/dataset#>
        """;

    /** The wrapper around an empty in-spec dataset — the minimal legal shape. */
    private static final String WRAPPER_SPEC = """
        <urn:f> a dsg:DatasetLocalLink ;
            ja:dataset <urn:backend> .
        <urn:backend> a ja:MemoryDataset .
        """;

    private static DatasetGraph assembleWrapper() {
        var model = RDFParser.fromString(PREFIXES + WRAPPER_SPEC, Lang.TURTLE).toModel();
        return DatasetFactory.assemble(model.getResource("urn:f")).asDatasetGraph();
    }

    @Test
    void wrapperAssemblesOverRdfLinkOnWrappedBackend() {
        // Detection and dispatch in QueryEngineFactoryProxyGraphs key on this concrete type, so the local
        // assembler must produce exactly it — with the wrapped dataset behind an RDFLink.connect(dsg).
        assertInstanceOf(DatasetGraphOverRDFLink.class, assembleWrapper());
    }

    @Test
    void writeThroughReachesTheWrappedBackend() {
        DatasetGraph wrapper = assembleWrapper();
        // An update through the standard Jena path lands in the wrapped dataset and reads back live:
        // local links are read- and write-through, not copies.
        try {
            UpdateExecutionFactory.create(UpdateFactory.create("INSERT DATA { <urn:x/9> <urn:p> 42 }"),
                    DatasetFactory.wrap(wrapper)).execute();
        } catch (RuntimeException e) {
            fail("update through the local-link wrapper failed: " + e);
        }
        List<Binding> rows = queryRows(wrapper, "SELECT ?o WHERE { ?s <urn:p> ?o }");
        assertEquals(1, rows.size(), "the inserted row must read back through the same link");
    }

    @Test
    void missingDatasetFailsAssembly() {
        // Fail-fast at assembly time, mirroring the stock and profiled-view assembler messages.
        String spec = """
            <urn:f> a dsg:DatasetLocalLink .
            """;
        var model = RDFParser.fromString(PREFIXES + spec, Lang.TURTLE).toModel();
        AssemblerException e = assertThrows(AssemblerException.class,
                () -> DatasetFactory.assemble(model.getResource("urn:f")));
        assertTrue(String.valueOf(e.getMessage()).contains("ja:dataset"),
                "the failure must name the missing property: " + e.getMessage());
    }

    @Test
    void compositeRoutesQueriesThroughLocalLinkSource() {
        // The end-to-end shape this assembler exists for: a map-link composite whose graph view sits on a
        // local link. Populate through the wrapper (reachable as the view's dataset), then query via the
        // composite engine — routing detection and PlanOverRDFLink dispatch must work unchanged.
        String spec = """
            <urn:dataset> a dsg:DatasetProxy ;
                ja:namedGraph [ ja:graphName <urn:gA> ; ja:graph <urn:viewA> ] .
            <urn:viewA> a dsg:GraphViewProfiled ; ja:dataset <urn:f> .
            <urn:f> a dsg:DatasetLocalLink ;
                ja:dataset <urn:backend> .
            <urn:backend> a ja:MemoryDataset .
            """;
        var model = RDFParser.fromString(PREFIXES + spec, Lang.TURTLE).toModel();
        DatasetGraph composite = DatasetFactory.assemble(model.getResource("urn:dataset")).asDatasetGraph();

        GraphView viewA = (GraphView) composite.getGraph(NodeFactory.createURI("urn:gA"));
        assertNotNull(viewA);
        UpdateExecutionFactory.create(UpdateFactory.create("INSERT DATA { <urn:x/9> <urn:p> 42 }"),
                DatasetFactory.wrap(viewA.getDataset())).execute();

        List<Binding> rows = queryRows(composite, "SELECT ?s WHERE { GRAPH <urn:gA> { ?s <urn:p> ?o } }");
        assertEquals(1, rows.size(), "the routed source must serve its row through the local link");
        // Binding values stringify bare-URI here, matching TestProfilePruning's row-set assertions.
        assertEquals("urn:x/9", String.valueOf(rows.get(0).get(org.apache.jena.sparql.core.Var.alloc("s"))));
    }

    private static List<Binding> queryRows(DatasetGraph dsg, String q) {
        List<Binding> result = new ArrayList<>();
        try (var exec = QueryExec.dataset(dsg).query(q).build()) {
            exec.select().forEachRemaining(b -> result.add(BindingFactory.copy(b)));
        }
        return result;
    }
}
