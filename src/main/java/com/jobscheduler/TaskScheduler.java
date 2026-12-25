package com.jobscheduler;

import java.time.Duration;
import java.time.Instant;

public interface TaskScheduler extends AutoCloseable {

    void submitTask(Task task);

    void scheduleTask(Task task, ScheduleTime runAt);

    void scheduleRecurringTask(Task task, Duration interval);

    @Override
    void close();
}
