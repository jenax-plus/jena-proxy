package org.aksw.jena.rdflink.dataset.load;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

import org.apache.jena.sparql.core.Quad;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the contract {@link IteratorBlockingQueue} is expected to fulfill.
 *
 * RED-FIRST notes (audit of DatasetGraphOverRDFLinkWithLoadViaGSP):
 * - On poll timeout, the current implementation reports hasNext() == true and then
 *   next() returns null (the "WTF" println). Expected contract: an empty-queue poll
 *   timeout means "no item available", i.e. hasNext() must not claim a pending item,
 *   and next() must never return null.
 */
public class TestIteratorBlockingQueue {

    private static final String POISON = "__POISON__";

    private IteratorBlockingQueue<String> newIterator(BlockingQueue<String> queue) {
        // Short poll timeout so tests stay fast; the semantics under test do not depend on its value.
        return new IteratorBlockingQueue<>(queue, (String) POISON, 100, TimeUnit.MILLISECONDS);
    }

    /** GREEN guard: items flow through in order and the poison marker terminates iteration. */
    @Test
    public void itemsFlowUntilPoison() throws InterruptedException {
        BlockingQueue<String> queue = new ArrayBlockingQueue<>(8);
        queue.put("a");
        queue.put("b");
        queue.put(POISON);

        Iterator<String> it = newIterator(queue);

        List<String> collected = new ArrayList<>();
        while (it.hasNext()) {
            String item = it.next();
            assertNotNull(item, "next() must never return null");
            collected.add(item);
        }
        assertEquals(List.of("a", "b"), collected);
        assertFalse(it.hasNext());
        assertThrows(NoSuchElementException.class, it::next);
    }

    /** GREEN guard: poison as the only element terminates iteration immediately. */
    @Test
    public void poisonTerminatesImmediately() {
        BlockingQueue<String> queue = new ArrayBlockingQueue<>(8);
        // Poison already queued before iteration starts - no waiting involved.
        queue.add(POISON);

        Iterator<String> it = newIterator(queue);
        assertFalse(it.hasNext(), "poison marker must end the iteration");
        assertThrows(NoSuchElementException.class, it::next);
    }

    /**
     * RED: currently hasNext() returns true after a poll timeout (slot == null passes
     * the {@code slot == endMarker} check) and next() then yields null.
     */
    @Test
    public void timeoutOnEmptyQueueReportsNoItem() {
        BlockingQueue<String> queue = new ArrayBlockingQueue<>(8); // empty

        Iterator<String> it = newIterator(queue);
        assertFalse(it.hasNext(),
            "an empty-queue poll timeout must not report a pending item (currently returns true)");
    }

    /**
     * RED: currently the timeout path makes next() return null. Draining an iterator over
     * an empty queue must never produce a null element - consumers (e.g. RDFLink.loadDataset)
     * would receive a null quad.
     */
    @Test
    public void drainingNeverEmitsNullItems() {
        BlockingQueue<String> queue = new ArrayBlockingQueue<>(8); // empty

        Iterator<String> it = newIterator(queue);
        int iterations = 0;
        while (it.hasNext()) {
            if (++iterations > 10) {
                break; // safety valve: iterator must terminate, not spin forever
            }
            String item = it.next();
            assertNotNull(item, "next() returned null - the poll-timeout path emits a phantom item");
        }
    }

    /** GREEN guard: real quads work as markers too (mirrors StateLoad/StateDelete usage). */
    @Test
    public void worksWithQuadMarkers() throws InterruptedException {
        BlockingQueue<Quad> queue = new ArrayBlockingQueue<>(8);
        Quad poison = Quad.ANY; // mirrors the POISON constant used by the state classes
        queue.put(Quad.create(Quad.defaultGraphNodeGenerated,
            org.apache.jena.graph.Triple.create(
                org.apache.jena.graph.NodeFactory.createURI("http://example/s1"),
                org.apache.jena.graph.NodeFactory.createURI("http://example/p"),
                org.apache.jena.graph.NodeFactory.createURI("http://example/o1"))));
        queue.put(poison);

        Iterator<Quad> it = new IteratorBlockingQueue<>(queue, poison, 50, TimeUnit.MILLISECONDS);
        assertTrue(it.hasNext());
        Quad q = it.next();
        assertNotNull(q);
        assertFalse(it.hasNext(), "quad poison marker must end the iteration");
    }
}