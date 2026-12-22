package org.aksw.commons.collections;

import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;


public class IterableUtils {

    @Deprecated // Use guava Iterables.getOnlyElement(...)
    public static <T> T expectOneItem(Iterable<T> iterable) {
        return IteratorUtils.expectOneItem(iterable.iterator());
    }

    @Deprecated // Use guava Iterables.getOnlyElement(..., null)
    public static <T> T expectZeroOrOneItems(Iterable<T> iterable) {
        return IteratorUtils.expectZeroOrOneItems(iterable.iterator());
    }

}
