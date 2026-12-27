package com.jobscheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

public class InMemoryTaskScheduler implements TaskScheduler {

    private static final Logger logger = Logger.getLogger(InMemoryTaskScheduler.class.getName());
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 5;

    private final ExecutorService executorService;
    private final Thread dispatcherThread;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private DelayQueue<ScheduledTask> delayQueue = new DelayQueue<>();

    /** Convenience constructor: one worker thread for Stage 1. */
    public InMemoryTaskScheduler() {
        this(Executors.newSingleThreadExecutor());
    }

    /** Constructor injection: lets tests supply their own ExecutorService. */
    public InMemoryTaskScheduler(ExecutorService executorService) {
        this.executorService = Objects.requireNonNull(executorService, "executorService must not be null");
        this.dispatcherThread = new Thread(() -> dispatchLoop(), "TaskScheduler-Dispatcher");
        this.dispatcherThread.start();
    }

    @Override
    public void submitTask(Task task) {
        Objects.requireNonNull(task, "task must not be null");

        if (closed.get()) {
            throw new IllegalStateException("TaskScheduler is closed. Cannot submit new tasks.");
        }

        try {
            // execute(), not submit(): submit() hides exceptions inside the returned Future.
            executorService.execute(() -> runSafely(task));
        } catch (RejectedExecutionException e) {
            // close() may have won the race between our check and this call.
            throw new IllegalStateException("TaskScheduler is closed. Cannot submit new tasks.", e);
        }
    }

    @Override
    public void scheduleTask(Task task, Instant runAt) {
        Objects.requireNonNull(task, "Task must not be null");
        Objects.requireNonNull(runAt, "runAt must not be null");

        if(closed.get()){
            throw new IllegalStateException("TaskScheduler is closed. Cannot schedule new tasks.");
        }

        delayQueue.offer(new ScheduledTask(task, runAt));


    }

    private void dispatchLoop(){
        try{
            while(!closed.get()){
                ScheduledTask scheduledTask = delayQueue.take();
                try{
                    executorService.execute(() -> runSafely(scheduledTask.getTask()));
                }catch (RejectedExecutionException ex){
                    if (closed.get()) {
                        logger.warning("Scheduler closed before task could run: " + scheduledTask.getTask().id());
                    } else {
                        throw ex;
                    }
                }
            }
        }catch (InterruptedException ex){
            Thread.currentThread().interrupt();
        }

    }

    @Override
    public void scheduleRecurringTask(Task task, Duration interval) {


    }

    /**
     * Boundary between task code and worker thread: translates a Task (which may
     * throw checked Exception) into a Runnable (which cannot). Stage 5/6/8 will
     * hook status updates, retries and attempt history in here.
     */
    private void runSafely(Task task) {
        try {
            task.execute();
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Task execution failed: " + task.id(), e);
        }
    }

    @Override
    public void close() {
        // compareAndSet makes close() idempotent even when called from multiple threads.
        if (closed.compareAndSet(false, true)) {
            dispatcherThread.interrupt();
            try{
                dispatcherThread.join(TimeUnit.MILLISECONDS.toMillis(1000));
            }catch(InterruptedException ex){
                Thread.currentThread().interrupt();
            }
            executorService.shutdown();
            try {
                if (!executorService.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    logger.warning("Tasks did not finish within "
                            + SHUTDOWN_TIMEOUT_SECONDS + " seconds; forcing shutdown");
                    executorService.shutdownNow();
                } else {
                    logger.info("TaskScheduler has been closed.");
                }
            } catch (InterruptedException e) {
                executorService.shutdownNow();
                Thread.currentThread().interrupt(); // restore interrupt status
                logger.warning("TaskScheduler shutdown interrupted.");
            }
        } else {
            logger.warning("TaskScheduler is already closed.");
        }
    }
}
