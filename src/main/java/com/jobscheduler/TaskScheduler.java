package com.jobscheduler;

public interface TaskScheduler extends AutoCloseable {

    void submitTask(Task task);

    @Override
    void close();
}
