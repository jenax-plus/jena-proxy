package org.aksw.jena.rdflink.dataset.load;

import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

import org.apache.jena.sparql.exec.UpdateExec;

public class UpdateExecWrapperAsync
    extends UpdateExecWrapperBase<UpdateExec>
{
    private ExecutorService executor;

    public UpdateExecWrapperAsync(UpdateExec delegate, ExecutorService executor) {
        super(delegate);
        this.executor = Objects.requireNonNull(executor);;
    }

    @Override
    public void execute() {
        try {
            executor.submit(() -> delegate.execute()).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
    }
}
