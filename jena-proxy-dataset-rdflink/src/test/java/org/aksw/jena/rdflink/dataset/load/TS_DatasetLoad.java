package org.aksw.jena.rdflink.dataset.load;

import org.junit.platform.suite.api.SelectClasses;
import org.junit.platform.suite.api.Suite;

@Suite
@SelectClasses({
    TestIteratorBlockingQueue.class
    , TestDatasetGraphOverRDFLinkWithLoadViaGSP.class
    , TestRDFLinkHTTPStreaming.class
    , TestStreamingBodyPublisher.class
})

public class TS_DatasetLoad {}