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

package org.aksw.jena.rdflink.dataset.assembler;

import static org.apache.jena.sparql.core.assembler.DatasetAssemblerVocab.pDataset;
import static org.apache.jena.sparql.core.assembler.DatasetAssemblerVocab.pGraphName;
import static org.apache.jena.sparql.core.assembler.DatasetAssemblerVocab.pNamedGraph;
import static org.apache.jena.sparql.util.graph.GraphUtils.getAsStringValue;
import static org.apache.jena.sparql.util.graph.GraphUtils.getResourceValue;

import java.util.ArrayList;
import java.util.List;

import org.aksw.jena.rdflink.dataset.GraphViewProfiled;
import org.apache.jena.assembler.Assembler;
import org.apache.jena.assembler.Mode;
import org.apache.jena.assembler.assemblers.AssemblerBase;
import org.apache.jena.assembler.exceptions.AssemblerException;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.Dataset;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.query.QueryParseException;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.core.assembler.AssemblerUtils;
import org.apache.jena.sparql.expr.Expr;
import org.apache.jena.sparql.util.ExprUtils;
import org.apache.jena.sparql.util.graph.GraphUtils;

/**
 * Assembles a {@link GraphViewProfiled} — a copy of Jena's stock {@code ja:ViewGraph} assembler with one addition:
 * every {@code dsg:profile} string is parsed into an ARQ {@link Expr} at assembly time (fail-fast on bad syntax,
 * before any query runs), and the returned model wraps the profiled view rather than the remote's plain graph.
 * The wrapping matters: a general dataset assembler stores named-graph values by extracting the value model's
 * graph ({@code DatasetImpl.addNamedModel} keeps {@code model.getGraph()} identity), so the composite dataset ends
 * up holding this very view instance — and, since it is still a {@code GraphView}, existing routing detection sees
 * it unchanged.
 */
public class GraphViewProfiledAssembler extends AssemblerBase implements Assembler {

    private static boolean initialized;

    /** Create the assembler. */
    public GraphViewProfiledAssembler() {}

    /** Register with Jena's standard assembler group, mirroring how Jena registers {@code ja:ViewGraph}. */
    public static synchronized void init() {
        if (!initialized) {
            AssemblerUtils.registerModel(
                    VocabAssemblerProxy.tGraphViewProfiled, new GraphViewProfiledAssembler());
            initialized = true;
        }
    }

    @Override
    public Model open(Assembler a, Resource root, Mode mode) {
        // Same shape as the stock ViewGraphAssembler: ja:dataset required; an optional viewed graph name via
        // ja:namedGraph or ja:graphName (absent => the remote dataset's default graph).
        Resource dataset = getResourceValue(root, pDataset);
        if (dataset == null) {
            throw new AssemblerException(root, "Must give a dataset with ja:dataset");
        }

        String graphName = null;
        if (root.hasProperty(pNamedGraph)) {
            graphName = getAsStringValue(root, pNamedGraph);
        }
        if (root.hasProperty(pGraphName)) {
            graphName = getAsStringValue(root, pGraphName);
        }

        Dataset ds = DatasetFactory.assemble(dataset);
        DatasetGraph remote = ds.asDatasetGraph();
        Node viewNode = (graphName == null) ? Quad.defaultGraphNodeGenerated : NodeFactory.createURI(graphName);
        List<Expr> profiles = parseProfiles(root);

        GraphViewProfiled view = new GraphViewProfiled(remote, viewNode, profiles);
        return ModelFactory.createModelForGraph(view);
    }

    /** Parse every {@code dsg:profile} value eagerly; a malformed string fails the assembly, not a later query. */
    private static List<Expr> parseProfiles(Resource root) {
        List<Expr> result = new ArrayList<>();
        for (RDFNode n : GraphUtils.multiValue(root, VocabAssemblerProxy.pProfile)) {
            if (!n.isLiteral()) {
                throw new AssemblerException(root, "dsg:profile values must be string literals");
            }
            String s = n.asLiteral().getString();
            try {
                result.add(ExprUtils.parse(s));
            } catch (QueryParseException ex) {
                throw new AssemblerException(
                        root, "Invalid dsg:profile value \"" + s + "\" (" + ex.getMessage() + ")", ex);
            }
        }
        return List.copyOf(result);
    }
}