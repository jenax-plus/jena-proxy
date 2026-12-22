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

import java.util.List;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.GraphView;
import org.apache.jena.sparql.expr.Expr;

/**
 * A graph view of a remote dataset that additionally declares what the remote can supply: a list of profile
 * expressions, parsed from the {@code dsg:profile} assembler property (see
 * {@link org.aksw.jena.rdflink.dataset.assembler.GraphViewProfiledAssembler}). Expressions are kept verbatim as
 * ARQ {@link Expr}; interpreting them for query pruning is a later step.
 *
 * <p>Everything else behaves exactly like the views Jena's own {@code ja:ViewGraph} assembler produces — including
 * still being an {@code GraphView} over its backing dataset, so composite-dataset routing detection is unchanged.
 * One nuance versus the anonymous view subclasses in {@code DatasetGraphSparql}: size reporting goes through the base
 * {@link GraphView}'s find()-based counting rather than a remote COUNT query; row content is unaffected.</p>
 */
public class GraphViewProfiled extends GraphView {

    private final List<Expr> profiles;

    /**
     * @param dsg       the backing dataset graph of this view — normally the remote (RDFLink-backed) dataset
     * @param graphName the viewed graph node, or {@code Quad.defaultGraphNodeGenerated} for the default graph
     *                  (matching what {@code DatasetGraphSparql}'s own view getters pass)
     * @param profiles  profile expressions in declaration order; empty when none are declared
     */
    public GraphViewProfiled(DatasetGraph dsg, Node graphName, List<Expr> profiles) {
        super(dsg, graphName);
        this.profiles = List.copyOf(profiles);
    }

    /** The declared profile expressions in declaration order; never null. Empty when none are declared. */
    public List<Expr> getProfiles() {
        return profiles;
    }
}