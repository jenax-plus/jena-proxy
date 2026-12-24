package org.aksw.jena.rdflink.dataset.load;

import java.io.OutputStream;
import java.net.http.HttpRequest.BodyPublisher;
import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Flow.Subscriber;
import java.util.concurrent.Flow.Subscription;
import java.util.function.Consumer;

/**
 * One-shot request body. Start the HTTP request asynchronously, then call
 * {@link #write} on the thread that owns the data. Only that thread emits
 * bytes. HTTP callbacks signal demand or cancellation and never read the data.
 */
final class StreamingBodyPublisher implements BodyPublisher {
    private static final int BUFFER_SIZE = 16 * 1024;
    private Subscriber<? super ByteBuffer> subscriber;
    private long demand;
    private Thread writer;
    private boolean cancelled;
    private boolean finished;
    private IllegalArgumentException badRequest;

    @Override public long contentLength() { return -1; }

    @Override
    public synchronized void subscribe(Subscriber<? super ByteBuffer> target) {
        Objects.requireNonNull(target);
        if (subscriber != null || cancelled || finished) {
            target.onSubscribe(new Subscription() {
                @Override public void request(long n) {}
                @Override public void cancel() {}
            });
            target.onError(new IllegalStateException("Cannot replay a streaming request body"));
            return;
        }

        subscriber = target;
        target.onSubscribe(new Subscription() {
            @Override public void request(long n) { requestBuffers(n); }
            @Override public void cancel() { StreamingBodyPublisher.this.cancel(); }
        });
    }

    private synchronized void requestBuffers(long n) {
        if (cancelled || finished || badRequest != null) {
            return;
        }
        if (n <= 0) {
            badRequest = new IllegalArgumentException("Demand must be positive");
            interruptWriter();
        } else {
            demand = n > Long.MAX_VALUE - demand ? Long.MAX_VALUE : demand + n;
        }
        notifyAll();
    }

    /** Also called when the HTTP exchange ends before the body is requested. */
    synchronized void cancel() {
        if (!finished && !cancelled) {
            cancelled = true;
            interruptWriter();
            notifyAll();
        }
    }

    private void interruptWriter() {
        // The producer may be blocked in the source iterator, not in write().
        if (writer != null && writer != Thread.currentThread()) {
            writer.interrupt();
        }
    }

    private synchronized void awaitDemand() {
        while (demand == 0 && !cancelled && badRequest == null) {
            try {
                wait();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CancellationException("Interrupted waiting for HTTP demand");
            }
        }
        if (badRequest != null) {
            throw badRequest;
        }
        if (cancelled) {
            throw new CancellationException("Upload cancelled");
        }
    }

    private void emit(ByteBuffer bytes) {
        synchronized (this) {
            awaitDemand();
            --demand;
        }
        subscriber.onNext(bytes.flip());
    }

    /**
     * Wait for the first request before opening the source (Expect: 100-continue).
     * Return false on cancellation so the caller can report the HTTP error.
     */
    boolean write(Consumer<OutputStream> source) {
        synchronized (this) {
            if (writer != null || finished) {
                throw new IllegalStateException("Body already written");
            }
            writer = Thread.currentThread();
        }

        Throwable failure = null;
        try {
            awaitDemand();
            BodyOutput out = new BodyOutput();
            source.accept(out);
            out.flush();
        } catch (RuntimeException | Error e) {
            failure = e;
        } finally {
            synchronized (this) {
                finished = true;
                writer = null;
                if (cancelled || badRequest != null) {
                    Thread.interrupted(); // Clear the wakeup before awaiting the HTTP response.
                }
            }
        }
        if (cancelled) {
            if (failure instanceof Error error) throw error;
            return false;
        }
        if (badRequest != null) {
            failure = badRequest;
        }
        if (failure != null) {
            if (subscriber != null) {
                subscriber.onError(failure);
            }
            if (failure instanceof Error error) throw error;
            throw (RuntimeException)failure;
        }
        subscriber.onComplete();
        return true;
    }

    private final class BodyOutput extends OutputStream {
        private ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE);

        @Override
        public void write(int b) {
            buffer.put((byte)b);
            if (!buffer.hasRemaining()) flush();
        }

        @Override
        public void write(byte[] bytes, int off, int len) {
            Objects.checkFromIndexSize(off, len, bytes.length);
            while (len > 0) {
                int count = Math.min(len, buffer.remaining());
                buffer.put(bytes, off, count);
                off += count;
                len -= count;
                if (!buffer.hasRemaining()) flush();
            }
        }

        @Override
        public void flush() {
            if (buffer.position() > 0) {
                // Ownership transfers to the HTTP client. Never reuse emitted buffers.
                emit(buffer);
                buffer = ByteBuffer.allocate(BUFFER_SIZE);
            }
        }
    }
}
