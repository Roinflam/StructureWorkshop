package pers.roinflam.structworkshop.worldgen;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 世界生成模块自己的两个后台线程池：
 * <ul>
 *   <li>io：单线程，写 fixed.json、撤销快照（先写 .tmp 再原子移动）；</li>
 *   <li>search：两条低优先级线程，跑定位、估算这类可取消的长计算，不和区块生成抢 CPU。</li>
 * </ul>
 * 都是守护线程，懒创建，进程退出时不用等。
 * <p>
 * search 的线程跟进程同寿，单人游戏退出世界后还在；候选、判定的线程内缓存会抓着上一个世界的 ServerLevel，
 * 所以每个任务跑完就把这条线程上的缓存清掉。
 */
public final class WgExecutors {
    private static volatile ExecutorService io;
    private static volatile ExecutorService search;

    private WgExecutors() {
    }

    public static ExecutorService io() {
        ExecutorService e = io;
        if (e == null) {
            synchronized (WgExecutors.class) {
                if (io == null) {
                    io = Executors.newSingleThreadExecutor(factory("structworkshop-wg-io", Thread.NORM_PRIORITY));
                }
                e = io;
            }
        }
        return e;
    }

    public static ExecutorService search() {
        ExecutorService e = search;
        if (e == null) {
            synchronized (WgExecutors.class) {
                if (search == null) {
                    search = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(),
                            factory("structworkshop-search", Thread.MIN_PRIORITY)) {
                        @Override
                        protected void afterExecute(Runnable r, Throwable t) {
                            CandidateResolver.dropThreadCache();
                            WorldgenServiceImpl.dropThreadCache();
                        }
                    };
                }
                e = search;
            }
        }
        return e;
    }

    /** 关服时等 io 线程把已经排进去的写盘做完（撤销快照、fixed.json），最多等 timeoutMs。 */
    public static void drainIo(long timeoutMs) {
        ExecutorService e = io;
        if (e == null) {
            return;
        }
        try {
            e.submit(() -> {
            }).get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            // 超时或执行器已关：不再等
        }
    }

    private static ThreadFactory factory(String name, int priority) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, name + "-" + n.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(priority);
            return t;
        };
    }
}
