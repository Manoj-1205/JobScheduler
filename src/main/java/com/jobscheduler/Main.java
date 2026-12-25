package com.jobscheduler;

public class Main {

    public static void main(String[] args) {
        try (TaskScheduler scheduler = new InMemoryTaskScheduler()) {
            scheduler.submitTask(() -> log("Sending order confirmation"));
            scheduler.submitTask(task("invoice-1001", () -> log("Generating invoice for order 1001")));
            scheduler.submitTask(task("broken-task", () -> {
                throw new IllegalStateException("Email server unavailable");
            }));
            scheduler.submitTask(task("after-failure", () -> log("Worker still alive after a failed task")));

            System.out.println("Main finished submitting; caller was not blocked.");
        }
    }

    private static Task task(String id, Runnable work) {
        return new Task() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public void execute() {
                work.run();
            }
        };
    }

    private static void log(String message) {
        System.out.println("[" + Thread.currentThread().getName() + "] " + message);
    }
}
