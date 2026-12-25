package com.jobscheduler;

import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;

public class DelayTask implements Delayed {

    private final String taskName;
    private final long delayMillis;

    public DelayTask(String taskName, long delayMillis) {
        this.taskName = taskName;
        this.delayMillis = delayMillis;
    }

    @Override
    public long getDelay(TimeUnit unit) {
        return 0;
    }

    @Override
    public int compareTo(Delayed o) {
        return 0;
    }
}
