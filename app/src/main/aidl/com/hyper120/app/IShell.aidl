package com.hyper120.app;

interface IShell {
    void destroy() = 16777114;
    String run(String command) = 1;
    void setSystemRefreshRate(float minHz, float peakHz) = 2;
}
