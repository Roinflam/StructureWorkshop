package pers.roinflam.structworkshop.service;

/** 长任务（定位、估算、传输）的取消标记，可以从任意线程取消。 */
public final class CancelToken {
    private volatile boolean cancelled;

    public void cancel() {
        cancelled = true;
    }

    public boolean cancelled() {
        return cancelled;
    }
}
