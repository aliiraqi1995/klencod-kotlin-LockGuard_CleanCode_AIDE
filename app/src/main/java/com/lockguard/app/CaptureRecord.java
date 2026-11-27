package com.lockguard.app;

public class CaptureRecord {
    public final String filePath;
    public final String timestamp;
    public final int attemptNumber;

    public CaptureRecord(String filePath, String timestamp, int attemptNumber) {
        this.filePath = filePath;
        this.timestamp = timestamp;
        this.attemptNumber = attemptNumber;
    }
}
