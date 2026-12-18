package com.example.ballsortbot;

import android.os.ParcelFileDescriptor;

interface IUserService {
    void destroy() = 16777114;
    int createDisplay(int width, int height, int dpi) = 1;
    void releaseDisplay() = 2;
    boolean hasDisplay() = 3;
    int displayId() = 4;
    boolean launchApp(String component, String pkg) = 5;
    boolean stopApp(String pkg) = 6;
    ParcelFileDescriptor screenshot() = 7;
    boolean tap(int x, int y, long durMs) = 8;
    String lastError() = 9;
    boolean hasFrame() = 10;
    boolean settle(long minMs, long maxMs) = 11;
}
