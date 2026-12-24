package com.jobscheduler;

@FunctionalInterface
public interface Task {

    void execute() throws Exception;

    /** Identity for logs and (later) status tracking and task history. */
    default String id() {
        return getClass().getSimpleName();
    }
}
