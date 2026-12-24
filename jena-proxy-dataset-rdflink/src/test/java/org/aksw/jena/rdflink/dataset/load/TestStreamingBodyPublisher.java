package org.aksw.jena.rdflink.dataset.load;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Flow.Subscriber;
import java.util.concurrent.Flow.Subscription;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class TestStreamingBodyPublisher {
    private static class Receiver implements Subscriber<ByteBuffer> {
        final List<ByteBuffer> buffers = new ArrayList<>();
        final CountDownLatch first = new CountDownLatch(1);
        Subscription subscription;
        Throwable error;
        boolean complete;

        @Override public void onSubscribe(Subscription s) { subscription = s; }
        @Override public void onError(Throwable t) { error = t; }
        @Override public void onComplete() { complete = true; }
        @Override public void onNext(ByteBuffer buffer) {
            buffers.add(buffer);
            first.countDown();
        }
    }

    @Test
    public void waitsForDemandAndRefusesReplay() throws Exception {
        var body = new StreamingBodyPublisher();
        var receiver = new Receiver();
        body.subscribe(receiver);
        receiver.subscription.request(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var written = executor.submit(() -> body.write(out -> {
                try {
                    out.write(1);
                    out.flush();
                    out.write(2);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }));
            try {
                assertTrue(receiver.first.await(2, TimeUnit.SECONDS));
                assertFalse(written.isDone());
                receiver.subscription.request(1);
                assertTrue(written.get(2, TimeUnit.SECONDS));
            } finally {
                body.cancel();
            }
        }
        assertTrue(receiver.complete);
        assertEquals(2, receiver.buffers.size());
        assertEquals(1, receiver.buffers.get(0).get());
        assertEquals(2, receiver.buffers.get(1).get());

        var retry = new Receiver();
        body.subscribe(retry);
        assertInstanceOf(IllegalStateException.class, retry.error);
        assertTrue(retry.buffers.isEmpty());
        assertFalse(retry.complete);
    }

    @Test
    public void sourceFailureIsNeverReportedAsEndOfBody() {
        var body = new StreamingBodyPublisher();
        var receiver = new Receiver();
        body.subscribe(receiver);
        receiver.subscription.request(Long.MAX_VALUE);
        var failure = new IllegalStateException("iterator failed");
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> body.write(out -> { throw failure; })));
        assertSame(failure, receiver.error);
        assertFalse(receiver.complete);
    }

    @Test
    public void interruptionBeforeSubscriptionRejectsLateSubscriber() {
        var body = new StreamingBodyPublisher();
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> body.write(out -> {
                throw new AssertionError("Unexpected source read");
            }));
        } finally {
            Thread.interrupted();
        }
        var receiver = new Receiver();
        body.subscribe(receiver);
        assertInstanceOf(IllegalStateException.class, receiver.error);
    }

    @Test
    public void cancellationWakesBlockedSource() throws Exception {
        var body = new StreamingBodyPublisher();
        var receiver = new Receiver();
        body.subscribe(receiver);
        receiver.subscription.request(1);
        var reading = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var written = executor.submit(() -> body.write(out -> {
                reading.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertTrue(reading.await(2, TimeUnit.SECONDS));
            receiver.subscription.cancel();
            assertFalse(written.get(2, TimeUnit.SECONDS));
            assertFalse(receiver.complete);
        }
    }
}
