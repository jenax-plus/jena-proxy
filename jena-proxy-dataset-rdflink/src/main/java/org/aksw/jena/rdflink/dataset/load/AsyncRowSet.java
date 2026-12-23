package org.aksw.jena.rdflink.dataset.load;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

import org.apache.jena.graph.NodeFactory;
import org.apache.jena.sparql.core.Var;
import org.apache.jena.sparql.engine.binding.Binding;
import org.apache.jena.sparql.engine.binding.BindingFactory;
import org.apache.jena.sparql.exec.RowSet;

public class AsyncRowSet
    extends AsyncPrefetchingIterator<Binding, RowSet>
    implements RowSet
{
    protected RowSet delegate;

    private static final Binding POISON = Binding.builder().add(Var.alloc("POISON"), NodeFactory.createBlankNode("POISON")).build();

    public AsyncRowSet(ExecutorService es, Supplier<RowSet> rowSetCreator) {
        super(es, rowSetCreator, POISON, 128, 64);
    }

    @Override
    protected Binding detach(Binding item) {
        return BindingFactory.copy(item);
    }

    @Override
    public List<Var> getResultVars() {
        try {
            return getExecutor().submit(() -> getOrCreateBackend().getResultVars()).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
        // return helper.submit(() -> getDelegate().getResultVars());
    }

    @Override
    public long getRowNumber() {
        //return helper.submit(() -> getDelegate().getRowNumber());
        try {
            return getExecutor().submit(() -> getOrCreateBackend().getRowNumber()).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
    }
}
