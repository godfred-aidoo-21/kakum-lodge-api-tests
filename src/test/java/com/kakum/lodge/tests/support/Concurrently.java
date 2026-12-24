package com.kakum.lodge.tests.support;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs the same task on several threads that all start at the same moment, to see what the
 * API does with simultaneous requests.
 *
 * <p>Every thread first waits at a shared start gate. The gate opens only once all of them are
 * ready, so the requests really do arrive together instead of one after another. No
 * {@code Thread.sleep} is involved, and a task that hangs fails the test after a timeout
 * instead of blocking the run.
 */
public final class Concurrently {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private Concurrently() {
    }

    /**
     * Runs {@code task} on {@code threads} threads at once and returns every result, in no
     * particular order.
     *
     * @throws AssertionError if a task throws or the run takes longer than the timeout
     */
    public static <T> List<T> run(int threads, Callable<T> task) {
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }

            await(ready);
            start.countDown();
            return collect(futures);
        }
    }

    private static void await(CountDownLatch ready) {
        try {
            if (!ready.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                throw new AssertionError("Threads were not ready within " + TIMEOUT);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for threads to start", e);
        }
    }

    private static <T> List<T> collect(List<Future<T>> futures) {
        List<T> results = new ArrayList<>(futures.size());
        for (Future<T> future : futures) {
            try {
                results.add(future.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS));
            } catch (ExecutionException e) {
                throw new AssertionError("A concurrent request failed: " + e.getCause(), e.getCause());
            } catch (TimeoutException e) {
                throw new AssertionError("A concurrent request did not finish within " + TIMEOUT, e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for concurrent requests", e);
            }
        }
        return results;
    }
}
