package org.aksw.jena.rdflink.dataset.load;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import org.apache.jena.sparql.core.Var;
import org.apache.jena.sparql.engine.binding.Binding;
import org.apache.jena.sparql.engine.binding.BindingFactory;
import org.apache.jena.sparql.exec.RowSet;

public class AsyncRowSet extends AsyncPrefetchingIterator<Binding, RowSet> implements RowSet {
    public AsyncRowSet(Executor executor, Supplier<RowSet> rowSetCreator) {
        super(executor, rowSetCreator, 128, 64);
    }

    @Override
    protected Binding detach(Binding item) {
        return BindingFactory.copy(item);
    }

    @Override
    public List<Var> getResultVars() {
        return worker().submitAndAwait(() -> getOrCreateBackend().getResultVars());
    }

    @Override
    public long getRowNumber() {
        return position();
    }
}
