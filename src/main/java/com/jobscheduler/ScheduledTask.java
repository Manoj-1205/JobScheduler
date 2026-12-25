package com.jobscheduler;

import java.time.Instant;
import java.time.LocalTime;
import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;


public class ScheduledTask implements Delayed {

    private final Task task;
    private final long runAtMillis;

    public ScheduledTask(Task task, Instant runAt) {
        this.task = task;
        this.runAtMillis = runAt.toEpochMilli();
    }

    @Override
    public long getDelay(TimeUnit unit) {
        long delayMillis = runAtMillis - System.currentTimeMillis();
        return unit.convert(delayMillis, TimeUnit.MILLISECONDS);
    }

    @Override
    public int compareTo(Delayed other) {
        ScheduledTask that = (ScheduledTask) other;
        return Long.compare(this.runAtMillis, that.runAtMillis);
    }

    public Task getTask(){
        return task;

    }

}
