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
import static org.apache.jena.sparql.util.graph.GraphUtils.getResourceValue;

import org.aksw.jena.rdflink.dataset.DatasetGraphOverRDFLink;
import org.apache.jena.assembler.Assembler;
import org.apache.jena.assembler.exceptions.AssemblerException;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdflink.RDFLink;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.assembler.AssemblerUtils;
import org.apache.jena.sparql.core.assembler.DatasetAssembler;

/**
 * Assembles {@code dsg:DatasetLocalLink}: a federation source whose RDF link terminates in-process on another
 * assembled dataset. The shape mirrors the HTTP assembler — {@code ja:dataset} required, everything else comes
 * from the referenced resource — but the produced {@link DatasetGraphOverRDFLink} is created over
 * {@code RDFLink.connect(wrappedDataset)} instead of an endpoint. Local links are live views: queries read the
 * wrapped dataset's current state and updates write through to it.
 *
 * <p>Because detection and dispatch in the composite engine key on the concrete
 * {@link DatasetGraphOverRDFLink} type, a local-link source routes exactly like an HTTP one — no engine change
 * is involved. Use cases: serverless test fixtures for federation behavior and embedded deployments that want
 * service-style routing over datasets they already hold.</p>
 */
public class DatasetAssemblerLocalLink extends DatasetAssembler {

    private static boolean initialized;

    /** Create the assembler. */
    public DatasetAssemblerLocalLink() {}

    /** Register with Jena's standard assembler group, mirroring {@code DatasetAssemblerHTTP}/{@code DatasetAssemblerProxy}. */
    public static synchronized void init() {
        if (!initialized) {
            AssemblerUtils.registerAssembler(
                    Assembler.general(), VocabAssemblerProxy.tDatasetLocalLink, new DatasetAssemblerLocalLink());
            initialized = true;
        }
    }

    @Override
    public DatasetGraph createDataset(Assembler assembler, Resource root) {
        // Same contract as the stock dataset assembler: ja:dataset required.
        Resource datasetResource = getResourceValue(root, pDataset);
        if (datasetResource == null) {
            throw new AssemblerException(root, "Must give a dataset with ja:dataset");
        }
        DatasetGraph wrapped = DatasetFactory.assemble(datasetResource).asDatasetGraph();
        // A fresh local link per operation mirrors the HTTP builder's Creator contract; connect(dsg) is cheap
        // and in-process, so each query/update sees the wrapped dataset live.
        return DatasetGraphOverRDFLink.create(() -> RDFLink.connect(wrapped));
    }
}
