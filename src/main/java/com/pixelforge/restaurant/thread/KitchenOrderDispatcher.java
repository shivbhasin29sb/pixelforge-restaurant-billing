package com.pixelforge.restaurant.thread;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

/**
 * =============================================================================
 * KitchenOrderDispatcher.java - Producer-Consumer Daemon Thread Helper
 * =============================================================================
 *
 * Demonstrates Core Java Multithreading & Thread Lifecycle concepts:
 *   1. Runnable interface implementation and Thread priority configuration
 *   2. Daemon thread setup (setDaemon(true))
 *   3. Thread.State lifecycle tracing: NEW -> RUNNABLE -> TIMED_WAITING -> TERMINATED
 *   4. volatile running flag for safe cross-thread visibility
 *   5. Producer-Consumer guarded block using synchronized, wait(timeout), and notifyAll()
 *   6. Graceful shutdown on exit using interrupt() and join()
 *
 * HOW PRODUCER-CONSUMER WORKS HERE:
 * ----------------------------------
 *   - PRODUCER (Main CLI Thread via TableAndOrderService.placeOrder):
 *     Adds a new kitchen ticket to pendingKitchenTickets inside synchronized(QUEUE_LOCK)
 *     and calls QUEUE_LOCK.notifyAll() to wake up the dispatcher immediately.
 *
 *   - CONSUMER (KitchenOrderDispatcher Daemon Thread):
 *     Waits in a guarded while-loop using QUEUE_LOCK.wait(5000) (entering
 *     TIMED_WAITING without burning CPU). When notified, it polls and dispatches
 *     the ticket without blocking the interactive CLI prompt.
 * =============================================================================
 */

/**
 * Daemon Producer-Consumer kitchen order dispatcher that processes incoming
 * dining table tickets concurrently using synchronized monitor locks,
 * wait/notifyAll signaling, and Thread.State lifecycle tracking.
 *
 * @author Bhavnoor Kaur (2510991295)
 * * Synchronizes kitchen dispatch queues and monitors daemon thread states.
 */
public class KitchenOrderDispatcher implements Runnable {

    private static final Object QUEUE_LOCK = new Object();
    private static final Queue<String> pendingKitchenTickets = new LinkedList<>();
    private static final List<String> dispatchedLog = Collections.synchronizedList(new ArrayList<>());
    private static final List<String> lifecycleTrace = Collections.synchronizedList(new ArrayList<>());
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** volatile guarantees immediate visibility of shutdown flag across CPU caches/threads */
    private static volatile boolean running = false;
    private static Thread dispatcherThread;

    /**
     * Starts the KitchenOrderDispatcher daemon thread and records initial states.
     * Safe to call multiple times; skips if already active.
     */
    public static void startDispatcher() {
        if (dispatcherThread != null && dispatcherThread.isAlive()) {
            return;
        }

        lifecycleTrace.clear();
        dispatcherThread = new Thread(new KitchenOrderDispatcher(), "KitchenOrderDispatcher-Thread");
        dispatcherThread.setDaemon(true);
        dispatcherThread.setPriority(Thread.NORM_PRIORITY - 1); // Lower than interactive CLI thread

        // State 1: NEW (Thread object created, start() not called yet)
        recordLifecycleState(dispatcherThread.getState());

        running = true;
        dispatcherThread.start();

        // State 2: RUNNABLE (scheduled for execution by JVM)
        recordLifecycleState(dispatcherThread.getState());

        System.out.println("[KitchenOrderDispatcher] Daemon started (Priority: "
                + dispatcherThread.getPriority() + ", Initial State: NEW -> RUNNABLE).");
    }

    /**
     * PRODUCER METHOD: Enqueues a food order ticket and notifies the kitchen consumer thread.
     *
     * @param tableId  Table number placing the order
     * @param itemName Name of the ordered menu item
     * @param quantity Quantity ordered
     */
    public static void dispatchOrder(int tableId, String itemName, int quantity) {
        String timestamp = LocalTime.now().format(TIME_FMT);
        String ticket = "[" + timestamp + "] Table #" + tableId + " -> " + itemName + " x" + quantity;

        synchronized (QUEUE_LOCK) {
            pendingKitchenTickets.offer(ticket);
            // Wake up consumer thread waiting in QUEUE_LOCK.wait(...)
            QUEUE_LOCK.notifyAll();
        }
    }

    /**
     * CONSUMER LOOP: Waits for incoming kitchen tickets inside a guarded synchronized block.
     */
    @Override
    public void run() {
        recordLifecycleState(Thread.currentThread().getState());

        while (running && !Thread.currentThread().isInterrupted()) {
            String nextTicket = null;

            synchronized (QUEUE_LOCK) {
                while (pendingKitchenTickets.isEmpty() && running) {
                    try {
                        // Timed wait puts thread into TIMED_WAITING so we also act cleanly
                        // as a periodic guard without spinning CPU cycles.
                        recordStateLabel("TIMED_WAITING");
                        QUEUE_LOCK.wait(5000);
                    } catch (InterruptedException e) {
                        // Restore interrupt flag and exit cleanly if shutdown was requested
                        Thread.currentThread().interrupt();
                        break;
                    }
                }

                if (!running || Thread.currentThread().isInterrupted()) {
                    break;
                }

                nextTicket = pendingKitchenTickets.poll();
            }

            if (nextTicket != null) {
                recordLifecycleState(Thread.currentThread().getState());
                dispatchedLog.add(nextTicket);
                System.out.println("  [KitchenThread] Prepared & Dispatched: " + nextTicket);
            }
        }
    }

    /**
     * Gracefully shuts down the daemon dispatcher using volatile flag,
     * notifyAll(), interrupt(), and join(), then logs TERMINATED state.
     */
    public static void shutdown() {
        running = false;

        synchronized (QUEUE_LOCK) {
            QUEUE_LOCK.notifyAll();
        }

        if (dispatcherThread != null) {
            if (dispatcherThread.isAlive()) {
                dispatcherThread.interrupt();
                try {
                    dispatcherThread.join(2000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            // State 4: TERMINATED
            recordLifecycleState(dispatcherThread.getState());
            System.out.println("[KitchenOrderDispatcher] Shutdown complete. Lifecycle trace: "
                    + String.join(" -> ", lifecycleTrace));
        }
    }

    /**
     * Returns the current Thread.State of the kitchen dispatcher thread.
     */
    public static Thread.State getCurrentState() {
        return (dispatcherThread != null) ? dispatcherThread.getState() : Thread.State.NEW;
    }

    /**
     * Returns a formatted summary of live thread status and recent dispatched tickets.
     */
    public static String getDispatcherSummary() {
        String state = (dispatcherThread != null) ? dispatcherThread.getState().name() : "NOT_STARTED";
        int priority = (dispatcherThread != null) ? dispatcherThread.getPriority() : Thread.NORM_PRIORITY;
        return "KitchenDispatcher[state=" + state
                + ", priority=" + priority
                + ", dispatchedCount=" + dispatchedLog.size()
                + ", trace=" + String.join(" -> ", lifecycleTrace) + "]";
    }

    /** Returns an unmodifiable snapshot of dispatched kitchen tickets for UI inspection. */
    public static List<String> getDispatchedLog() {
        synchronized (dispatchedLog) {
            return new ArrayList<>(dispatchedLog);
        }
    }

    private static void recordLifecycleState(Thread.State state) {
        if (state != null) {
            recordStateLabel(state.name());
        }
    }

    private static void recordStateLabel(String label) {
        synchronized (lifecycleTrace) {
            if (lifecycleTrace.isEmpty() || !lifecycleTrace.get(lifecycleTrace.size() - 1).equals(label)) {
                lifecycleTrace.add(label);
            }
        }
    }
}
