package org.aksw.jena.rdflink.dataset.load;

import java.util.Iterator;

import org.aksw.jena.sparql.core.remote.DsgSparqlExecutorImpl;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdflink.RDFLink;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.sse.SSE;
import org.apache.jena.system.AutoTxn;
import org.apache.jena.system.Txn;

public class MainPlaygroundFastLoad {
    public static void main(String[] args) throws InterruptedException {
        DatasetGraph backend = DatasetGraphFactory.create();
        // DatasetGraph middleware = DatasetGraphOverRDFLink.create(() -> RDFLink.connect(backend));

        //DatasetGraph frontend = new DatasetGraphOverRDFLinkWithLoadViaGSP(() -> RDFLink.connect(backend));

        DatasetGraph frontend = new DatasetGraphOverRDFLinkWithLoadViaGSP(new DsgSparqlExecutorImpl(), false, false) {
            @Override
            public RDFLink newLink() {
                return RDFLink.connect(backend);
            }
        };

        try (AutoTxn txn = Txn.autoTxn(frontend, ReadWrite.WRITE)) {
            // So for each accessing frontend, a corresponding worker needs to be created.
            for (int i = 0; i < 10; ++i) {
                Quad q = Quad.create(NodeFactory.createURI("http://example/" + i), SSE.parseTriple("(:x :y :z)"));
                frontend.add(q);
            }

            Iterator<Quad> it = frontend.find();
            while (it.hasNext()) {
                Quad q = it.next();
                System.out.println(q);
            }

//            System.out.println("Waiting 1 sec");
//            Thread.sleep(1000);
//
//            System.out.println("Done - forcing exit");
            txn.commit();
        }

        try (AutoTxn txn = Txn.autoTxn(frontend, ReadWrite.READ)) {
            RDFDataMgr.write(System.out, frontend, RDFFormat.TRIG_PRETTY);
        }
        // System.exit(0);
    }
}
