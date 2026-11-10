package fun.justs.speech;

import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.config.VoiceConfig;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class SpeechEngine implements AutoCloseable {
    public static final class QueueFullException extends RuntimeException {
        QueueFullException() { super("queue full", null, false, false); }
    }

    private final SpeechBackend backend;
    private final VoiceConfig config;
    private final ThreadPoolExecutor pool;

    private SpeechEngine(SpeechBackend backend, VoiceConfig config) {
        this.backend = backend;
        this.config = config;
        int threads = Math.max(1, Math.min(config.workerThreads, backend.maxConcurrency()));
        AtomicInteger n = new AtomicInteger();
        this.pool = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Math.max(1, config.maxQueuedUtterances)),
                r -> {
                    Thread t = new Thread(r, "scriptor-voice-" + n.incrementAndGet());
                    t.setDaemon(true);
                    t.setPriority(Thread.NORM_PRIORITY - 1);
                    return t;
                });
    }

    public static @Nullable SpeechEngine tryStart(VoiceConfig config) {
        SpeechBackend backend = SpeechBackends.create(config);
        return backend == null ? null : new SpeechEngine(backend, config);
    }

    public CompletableFuture<List<String>> recognizeAsFuture(short[] pcm16k) {
        CompletableFuture<List<String>> f = new CompletableFuture<>();
        try {
            pool.execute(() -> {
                try {
                    f.complete(backend.recognize(pcm16k, config.alternatives));
                } catch (Throwable e) {
                    f.completeExceptionally(e);
                }
            });
        } catch (RejectedExecutionException e) {
            f.completeExceptionally(new QueueFullException());
        }
        return f;
    }

    public int queued() { return pool.getQueue().size(); }

    public int running() { return pool.getActiveCount(); }

    @Override
    public void close() {
        pool.shutdownNow();
        boolean done = false;
        try {
            done = pool.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (done) backend.close();
        else ScriptorVoiceChatIntegration.LOGGER.warn("Recognition did not end up to 2 seconds, engine is not closed");
        // better to leak some memory than crash altogether (maybe try to find a fix later??)
    }
}
