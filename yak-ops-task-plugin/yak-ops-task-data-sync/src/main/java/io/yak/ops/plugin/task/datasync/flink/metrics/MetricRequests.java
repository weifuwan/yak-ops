package io.yak.ops.plugin.task.datasync.flink.metrics;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** One collection round shares a deadline and a bounded pool across all Flink endpoints. */
final class MetricRequests implements AutoCloseable {

    // Leave room for the HTTP method and protocol on servers with a 4 KiB request line.
    static final int MAX_URL_BYTES = 3500;
    static final int MAX_IDS = 64;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final long deadline;

    MetricRequests(Duration budget) {
        deadline = System.nanoTime() + budget.toNanos();
    }

    Duration remaining() throws IOException {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) {
            throw new IOException("Flink metrics collection deadline exceeded");
        }
        return Duration.ofNanos(nanos);
    }

    static List<String> urls(String endpoint, List<String> ids) throws IOException {
        String prefix = URI.create(endpoint).toASCIIString() + "?get=";
        List<String> result = new ArrayList<>();
        StringBuilder url = new StringBuilder(prefix);
        int count = 0;
        for (String id : ids) {
            String encoded = URLEncoder.encode(id, StandardCharsets.UTF_8);
            if (prefix.length() + encoded.length() > MAX_URL_BYTES) {
                throw new IOException("Single Flink metric exceeds URL budget at " + endpoint);
            }
            if (count > 0 && (count == MAX_IDS || url.length() + 1 + encoded.length() > MAX_URL_BYTES)) {
                result.add(url.toString());
                url.setLength(prefix.length());
                count = 0;
            }
            if (count++ > 0) {
                url.append(',');
            }
            url.append(encoded);
        }
        if (count > 0) {
            result.add(url.toString());
        }
        return result;
    }

    <T> List<T> fetch(List<String> urls, Reader<T> reader) throws IOException, InterruptedException {
        if (urls.size() == 1) {
            return List.of(reader.read(urls.get(0), remaining()));
        }
        List<Callable<T>> tasks = new ArrayList<>();
        for (String url : urls) {
            tasks.add(() -> reader.read(url, remaining()));
        }
        List<Future<T>> futures = workers.invokeAll(tasks, remaining().toNanos(), TimeUnit.NANOSECONDS);
        List<T> results = new ArrayList<>();
        for (Future<T> future : futures) {
            if (future.isCancelled()) {
                throw new IOException("Flink metrics collection deadline exceeded");
            }
            try {
                results.add(future.get());
            } catch (ExecutionException failure) {
                throw new IOException("Flink metric batch failed: " + failure.getCause().getMessage(),
                        failure.getCause());
            }
        }
        return results;
    }

    @FunctionalInterface
    interface Reader<T> {
        T read(String url, Duration timeout) throws IOException, InterruptedException;
    }

    @Override
    public void close() {
        workers.shutdownNow();
    }
}
