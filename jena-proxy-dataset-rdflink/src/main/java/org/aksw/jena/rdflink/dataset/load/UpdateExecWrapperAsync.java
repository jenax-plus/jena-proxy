package org.aksw.jena.rdflink.dataset.load;

import java.util.concurrent.Executor;

import org.apache.jena.sparql.exec.UpdateExec;

public class UpdateExecWrapperAsync extends UpdateExecWrapperBase<UpdateExec> {
    private final WorkerThreadBase worker;

    public UpdateExecWrapperAsync(UpdateExec delegate, Executor executor) {
        super(delegate);
        worker = new WorkerThreadBase(executor);
    }

    @Override
    public void execute() {
        worker.submitAndAwait(delegate::execute);
    }
}
