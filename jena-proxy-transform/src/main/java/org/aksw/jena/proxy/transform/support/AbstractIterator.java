package org.aksw.jena.proxy.transform.support;

import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Minimal stand-in for guava's {@code AbstractIterator}, preserving the semantics the copied code
 * relies on: subclass implements {@link #computeNext()} and signals exhaustion via {@link #endOfData()}.
 */
public abstract class AbstractIterator<T> implements Iterator<T> {

	private T next;
	private boolean pendingNext;
	private boolean finished;

	protected abstract T computeNext();

	/** Call from {@link #computeNext()} to signal that no further elements exist. */
	protected final T endOfData() {
		finished = true;
		return null;
	}

	private void tryComputeNext() {
		if (finished) {
			pendingNext = false;
			return;
		}
		next = computeNext();
		if (next == null) {
			finished = true;
			pendingNext = false;
		} else {
			pendingNext = true;
		}
	}

	@Override
	public boolean hasNext() {
		if (!pendingNext) {
			tryComputeNext();
		}
		return pendingNext;
	}

	@Override
	public T next() {
		if (!pendingNext) {
			tryComputeNext();
		}
		if (finished) {
			throw new NoSuchElementException();
		}
		T result = next;
		next = null;
		pendingNext = false;
		return result;
	}
}
