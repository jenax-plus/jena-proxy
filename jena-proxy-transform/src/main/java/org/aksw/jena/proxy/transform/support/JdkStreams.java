package org.aksw.jena.proxy.transform.support;

import java.util.Iterator;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/** JDK-only stand-ins for the few guava collect helpers the copied code uses. */
public final class JdkStreams {

	private JdkStreams() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static <T> Stream<T> stream(Iterable<? extends T> iterable) {
		return (Stream) streamRaw(iterable.iterator());
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static <T> Stream<T> stream(java.util.Iterator<T> iterator) {
		return (Stream) streamRaw(iterator);
	}

	private static Stream<?> streamRaw(java.util.Iterator<?> iterator) {
		Spliterator<?> spliterator = Spliterators.spliteratorUnknownSize(iterator, Spliterator.ORDERED | Spliterator.IMMUTABLE);
		return StreamSupport.stream(spliterator, false);
	}

	public static long size(Iterable<?> iterable) {
		long count = 0;
		for (Iterator<?> it = iterable.iterator(); it.hasNext();) {
			it.next();
			count++;
		}
		return count;
	}

	public static <T> T getFirst(Iterable<T> iterable, T defaultValue) {
		Iterator<T> it = iterable.iterator();
		return it.hasNext() ? it.next() : defaultValue;
	}
}
