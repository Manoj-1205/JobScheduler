package com.jobscheduler;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryTaskSchedulerTest {

    @Test
    void submittedTaskRunsOnBackgroundThread() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Thread> workerThread = new AtomicReference<>();

        try (TaskScheduler scheduler = new InMemoryTaskScheduler()) {
            scheduler.submitTask(() -> {
                workerThread.set(Thread.currentThread());
                done.countDown();
            });

            assertTrue(done.await(2, TimeUnit.SECONDS), "task did not execute in time");
            assertNotEquals(Thread.currentThread(), workerThread.get(),
                    "task should run on a worker thread, not the caller's thread");
        }
    }

    @Test
    void closeWaitsForRunningTaskToFinish() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch closeStarted = new CountDownLatch(1);
        AtomicBoolean finished = new AtomicBoolean(false);

        TaskScheduler scheduler = new InMemoryTaskScheduler();
        scheduler.submitTask(() -> {
            started.countDown();
            release.await();
            finished.set(true);
        });
        assertTrue(started.await(2, TimeUnit.SECONDS));

        CompletableFuture<Void> closing = CompletableFuture.runAsync(() -> {
            closeStarted.countDown();
            scheduler.close();
        });
        assertTrue(closeStarted.await(2, TimeUnit.SECONDS));
        assertFalse(closing.isDone(), "close() should wait for the running task");

        release.countDown();
        closing.get(2, TimeUnit.SECONDS);
        assertTrue(finished.get(), "task should have completed before close() returned");
    }

    @Test
    void submitAfterCloseThrowsIllegalStateException() {
        TaskScheduler scheduler = new InMemoryTaskScheduler();
        scheduler.close();

        assertThrows(IllegalStateException.class, () -> scheduler.submitTask(() -> {}));
    }

    @Test
    void failedTaskDoesNotKillWorker() throws Exception {
        CountDownLatch secondRan = new CountDownLatch(1);

        try (TaskScheduler scheduler = new InMemoryTaskScheduler()) {
            scheduler.submitTask(() -> {
                throw new IllegalStateException("boom");
            });
            scheduler.submitTask(secondRan::countDown);

            assertTrue(secondRan.await(2, TimeUnit.SECONDS),
                    "worker should survive a failing task and run the next one");
        }
    }

    @Test
    void nullTaskIsRejectedImmediately() {
        try (TaskScheduler scheduler = new InMemoryTaskScheduler()) {
            assertThrows(NullPointerException.class, () -> scheduler.submitTask(null));
        }
    }

    @Test
    void scheduledTaskRunsAfterDelay() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        try(TaskScheduler scheduler = new InMemoryTaskScheduler()){
            scheduler.scheduleTask(() -> {
                System.out.println("Task 1");
                latch.countDown();
            }, Instant.now().plusMillis(1000));

            assertTrue(latch.await(2,TimeUnit.SECONDS));
        }
    }

    @Test
    void closeIsIdempotent() {
        TaskScheduler scheduler = new InMemoryTaskScheduler();
        assertDoesNotThrow(scheduler::close);
        assertDoesNotThrow(scheduler::close);
    }
}
