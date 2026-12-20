package com.msc.ytdownloader.job;

public enum JobStatus {
    QUEUED, DOWNLOADING, PROCESSING, DONE, FAILED, CANCELLED;

    public boolean finished() {
        return this == DONE || this == FAILED || this == CANCELLED;
    }
}
