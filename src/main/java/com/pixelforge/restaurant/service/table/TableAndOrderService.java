package com.pixelforge.restaurant.service.table;

import com.pixelforge.restaurant.dao.MenuDAO;
import com.pixelforge.restaurant.dao.TableDAO;
import com.pixelforge.restaurant.exception.InvalidQuantityException;
import com.pixelforge.restaurant.exception.ItemNotFoundException;
import com.pixelforge.restaurant.exception.TableNotAvailableException;
import com.pixelforge.restaurant.model.MenuItem;
import com.pixelforge.restaurant.model.Order;
import com.pixelforge.restaurant.model.OrderItem;
import com.pixelforge.restaurant.model.RestaurantTable;
import com.pixelforge.restaurant.thread.KitchenOrderDispatcher;
import com.pixelforge.restaurant.thread.TableTimerMonitor;
import com.pixelforge.restaurant.util.CacheStore;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * ============================================================
 * SERVICE CLASS: TableAndOrderService
 * ============================================================
 * This class is the BRAIN of table management and live ordering.
 * It coordinates between the data layer (DAOs), the in-memory
 * cache (CacheStore, HashMap), and business rules.
 *
 * DATA STRUCTURES USED — and WHY:
 * -----------------------------------------
 *
 * 1) HashMap<Integer, RestaurantTable> tableCache
 *    --------------------------------------------------
 *    WHY HashMap instead of ArrayList?
 *
 *    ArrayList lookup (by tableId):  O(n) — have to loop through
 *    every element until we find the right one. Slow for large lists.
 *
 *    HashMap lookup (by tableId):    O(1) — direct key-to-value
 *    mapping, like a dictionary. No matter how many tables there are,
 *    the lookup takes roughly the same amount of time.
 *
 *    Since we constantly check/update individual tables by their ID,
 *    HashMap gives us a significant performance advantage.
 *
 * 2) Queue<String> waitingQueue (backed by LinkedList)
 *    --------------------------------------------------
 *    A Queue is a FIFO (First In, First Out) data structure.
 *    When more customers arrive than available tables, they are
 *    added to the waitingQueue. The FIRST customer who joined
 *    the queue gets the FIRST available table — fair and orderly.
 *
 *    LinkedList is used as the underlying implementation because
 *    it supports efficient add-at-tail and remove-from-head.
 *
 * 3) CacheStore<Order> activeOrders
 *    --------------------------------------------------
 *    Our generic utility cache (backed by HashMap internally).
 *    Stores the live Order for each occupied table in memory.
 *    When a table is billed and cleared, its order is removed.
 *    This avoids hitting the DB for every item addition during
 *    an active dining session.
 *
 * DEPENDENCY INJECTION:
 * -----------------------------------------
 * Instead of creating TableDAO and MenuDAO inside this class,
 * we RECEIVE them via the constructor. This is called Dependency
 * Injection — it makes the class easier to test and configure.
 * ============================================================
 */
public class TableAndOrderService {

    // ----------------------------------------------------------------
    // FIELDS
    // ----------------------------------------------------------------

    /**
     * In-memory fast-lookup table store.
     * Key   = tableId (Integer)
     * Value = RestaurantTable object
     *
     * O(1) lookup — much faster than searching a List every time.
     */
    private Map<Integer, RestaurantTable> tableCache;

    private static final int FLOOR_ROWS = 2;
    private static final int FLOOR_COLS = 3;

    /**
     * 2D Array representing the physical dining floor layout:
     *   Row 0 -> Tables 1, 2, 3
     *   Row 1 -> Tables 4, 5, 6
     * Dynamically updated with "[T1: FREE]" or "[T2: OCCUPIED]".
     */
    private final String[][] floorGrid;

    /**
     * Customer waiting queue (FIFO Deque backed by LinkedList).
     * When all tables are occupied, regular customers are added here.
     */
    private Deque<String> waitingQueue;

    /**
     * VIP priority waiting queue (PriorityQueue ordered by priority level,
     * with arrival sequence tie-breaking for fairness among equal-priority VIPs).
     */
    private PriorityQueue<VipGuest> vipWaitlist;
    private long vipArrivalCounter = 1L;

    /**
     * Static inner class representing a VIP guest in the PriorityQueue.
     */
    public static class VipGuest implements Comparable<VipGuest> {
        private final String name;
        private final int priorityLevel; // 1 = Highest VIP tier, 2 = Standard VIP
        private final long arrivalOrder;

        public VipGuest(String name, int priorityLevel, long arrivalOrder) {
            this.name = name;
            this.priorityLevel = priorityLevel;
            this.arrivalOrder = arrivalOrder;
        }

        public String getName() {
            return name;
        }

        public int getPriorityLevel() {
            return priorityLevel;
        }

        @Override
        public int compareTo(VipGuest other) {
            int cmp = Integer.compare(this.priorityLevel, other.priorityLevel);
            return (cmp != 0) ? cmp : Long.compare(this.arrivalOrder, other.arrivalOrder);
        }

        @Override
        public String toString() {
            return "[VIP-P" + priorityLevel + "] " + name;
        }
    }

    /**
     * Active (in-progress) orders indexed by tableId.
     * CacheStore<Order> is our generic in-memory cache utility.
     * Orders live here from the moment a table is assigned until
     * the bill is generated and the table is freed.
     */
    private CacheStore<Order> activeOrders;

    /**
     * DAO for database operations on the restaurant_tables table.
     * Injected via constructor (Dependency Injection).
     */
    private TableDAO tableDAO;

    /**
     * DAO for database operations on the menu_items table.
     * Injected via constructor (Dependency Injection).
     */
    private MenuDAO menuDAO;

    // ----------------------------------------------------------------
    // CONSTRUCTOR — Dependency Injection
    // ----------------------------------------------------------------

    /**
     * Creates a TableAndOrderService with the required DAOs injected.
     * Initialises all in-memory data structures.
     *
     * @param tableDAO DAO for restaurant table DB operations
     * @param menuDAO  DAO for menu item DB operations
     */
    public TableAndOrderService(TableDAO tableDAO, MenuDAO menuDAO) {
        this.tableDAO     = tableDAO;
        this.menuDAO      = menuDAO;
        this.tableCache   = new HashMap<>();        // Fast O(1) table lookups
        this.waitingQueue = new LinkedList<>();     // FIFO Deque customer waitlist
        this.vipWaitlist  = new PriorityQueue<>();  // VIP priority seating queue
        this.activeOrders = new CacheStore<>();     // Generic in-memory order cache
        this.floorGrid    = new String[FLOOR_ROWS][FLOOR_COLS];
        refreshFloorGrid();
    }

    // ----------------------------------------------------------------
    // TABLE LOADING
    // ----------------------------------------------------------------

    /**
     * Loads ALL restaurant tables from the database into the in-memory
     * tableCache HashMap.
     *
     * Call this method ONCE at application startup. After that, all
     * table reads happen from RAM (the HashMap), which is much faster
     * than querying the DB for every single table lookup.
     *
     * We write-through to the DB on updates (e.g., assignTable) to
     * keep the DB in sync, but reads always come from cache.
     */
    public void loadTables() {
        try {
            // 1. Fetch all tables from the database
            List<RestaurantTable> allTables = tableDAO.getAllTables();

            // 2. Clear any existing cache entries (safe re-load)
            tableCache.clear();

            // 3. Populate the HashMap — key = tableId, value = table object
            for (RestaurantTable table : allTables) {
                tableCache.put(table.getTableId(), table);
            }

            // 4. Synchronize 2D dining floor array
            refreshFloorGrid();

            System.out.println("[TableAndOrderService] Loaded " + tableCache.size()
                + " tables into cache.");

        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] ERROR loading tables: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Rebuilds the 2 x 3 2D array (floorGrid) from the live tableCache.
     * Row 0 represents Tables 1–3; Row 1 represents Tables 4–6.
     */
    public void refreshFloorGrid() {
        for (int row = 0; row < FLOOR_ROWS; row++) {
            for (int col = 0; col < FLOOR_COLS; col++) {
                int tableId = row * FLOOR_COLS + col + 1;
                RestaurantTable table = tableCache.get(tableId);
                if (table == null) {
                    floorGrid[row][col] = "[T" + tableId + ": N/A]";
                } else if ("OCCUPIED".equals(table.getStatus())) {
                    floorGrid[row][col] = "[T" + tableId + ": OCCUPIED]";
                } else {
                    floorGrid[row][col] = "[T" + tableId + ": FREE]";
                }
            }
        }
    }

    /**
     * Returns a defensive copy of the 2 x 3 physical dining floor grid.
     *
     * @return 2D String array of "[T1: FREE]" / "[T2: OCCUPIED]" cells
     */
    public String[][] getFloorGrid() {
        refreshFloorGrid();
        String[][] copy = new String[FLOOR_ROWS][FLOOR_COLS];
        for (int r = 0; r < FLOOR_ROWS; r++) {
            System.arraycopy(floorGrid[r], 0, copy[r], 0, FLOOR_COLS);
        }
        return copy;
    }

    /**
     * Marks a table as AVAILABLE in the in-memory cache and updates the 2D floor grid
     * immediately after an atomic bill checkout completes.
     *
     * @param tableId The table ID that was just freed
     */
    public void markTableAvailableInCache(int tableId) {
        RestaurantTable table = tableCache.get(tableId);
        if (table != null) {
            table.setStatus("AVAILABLE");
            table.setOccupiedSince(null);
            tableCache.put(tableId, table);
        }
        refreshFloorGrid();
    }

    // ----------------------------------------------------------------
    // TABLE RETRIEVAL
    // ----------------------------------------------------------------

    /**
     * Returns a sorted list of ALL tables (sorted by tableId ascending).
     *
     * We pull from the in-memory tableCache (fast HashMap read),
     * then sort the resulting list by tableId for consistent display.
     *
     * Comparator.comparingInt(RestaurantTable::getTableId):
     *   This is a method reference — shorthand for:
     *   (t1, t2) -> Integer.compare(t1.getTableId(), t2.getTableId())
     *
     * @return Sorted list of all RestaurantTable objects
     */
    public List<RestaurantTable> getAllTables() {
        // Convert HashMap values to a List
        List<RestaurantTable> tables = new ArrayList<>(tableCache.values());

        // Sort by tableId so the UI always displays tables in order (1, 2, 3...)
        tables.sort(Comparator.comparingInt(RestaurantTable::getTableId));

        return tables;
    }

    /**
     * Returns all OCCUPIED tables (status == "OCCUPIED").
     *
     * We use stream().filter() to select only the occupied ones,
     * then collect the results back into a new ArrayList.
     *
     * @return List of currently occupied RestaurantTable objects
     */
    public List<RestaurantTable> getOccupiedTables() {
        return tableCache.values().stream()
            // filter: keep only tables where status is "OCCUPIED"
            .filter(table -> "OCCUPIED".equals(table.getStatus()))
            // collect the matching tables into a new List
            .collect(Collectors.toList());
    }

    /**
     * Returns all AVAILABLE tables (status == "AVAILABLE").
     *
     * @return List of currently available RestaurantTable objects
     */
    public List<RestaurantTable> getAvailableTables() {
        return tableCache.values().stream()
            .filter(table -> "AVAILABLE".equals(table.getStatus()))
            .collect(Collectors.toList());
    }

    // ----------------------------------------------------------------
    // MENU RETRIEVAL (Comparable, Comparator & Sets)
    // ----------------------------------------------------------------

    /**
     * Returns the full menu in NATURAL ORDER (sorted by itemId via Comparable<MenuItem>).
     * Calls Collections.sort(menu) without a Comparator to invoke MenuItem.compareTo().
     *
     * @return Natural-order list of MenuItems
     */
    public List<MenuItem> getMenuNaturalOrder() {
        try {
            List<MenuItem> menu = menuDAO.getAllMenuItems();
            Collections.sort(menu);
            return menu;
        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] ERROR fetching menu: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    /**
     * Returns the full menu sorted by PRICE (ascending, cheapest first).
     * Uses Collections.sort with a Comparator.
     *
     * @return Price-sorted (low-to-high) list of all MenuItems
     */
    public List<MenuItem> getMenuSortedByPrice() {
        try {
            List<MenuItem> menu = menuDAO.getAllMenuItems();
            Collections.sort(menu, Comparator.comparingDouble(MenuItem::getPrice));
            return menu;
        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] ERROR fetching menu: " + e.getMessage());
            return new ArrayList<>(); // Return empty list on failure (safe fallback)
        }
    }

    /**
     * Returns the full menu sorted by PRICE (descending, most expensive first).
     *
     * @return Price-sorted (high-to-low) list of all MenuItems
     */
    public List<MenuItem> getMenuSortedByPriceDescending() {
        try {
            List<MenuItem> menu = menuDAO.getAllMenuItems();
            Collections.sort(menu, Comparator.comparingDouble(MenuItem::getPrice).reversed());
            return menu;
        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] ERROR fetching menu: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    /**
     * Returns the full menu sorted by CATEGORY (alphabetical), then item name.
     *
     * @return Category-sorted list of all MenuItems
     */
    public List<MenuItem> getMenuSortedByCategory() {
        try {
            List<MenuItem> menu = menuDAO.getAllMenuItems();
            Collections.sort(menu,
                    Comparator.comparing(MenuItem::getCategory, String.CASE_INSENSITIVE_ORDER)
                              .thenComparing(MenuItem::getName, String.CASE_INSENSITIVE_ORDER));
            return menu;
        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] ERROR fetching menu: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    /**
     * Returns unique menu categories sorted alphabetically using a TreeSet<String>.
     *
     * @return Sorted Set of unique category names
     */
    public Set<String> getUniqueSortedCategories() {
        Set<String> categories = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try {
            for (MenuItem item : menuDAO.getAllMenuItems()) {
                if (item.getCategory() != null && !item.getCategory().isBlank()) {
                    categories.add(item.getCategory().trim());
                }
            }
        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] ERROR loading categories: " + e.getMessage());
        }
        return categories;
    }

    /**
     * Returns unique menu categories preserving insertion order using LinkedHashSet<String>.
     *
     * @return Insertion-ordered Set of unique category names
     */
    public Set<String> getUniqueCategoriesInOrder() {
        Set<String> categories = new LinkedHashSet<>();
        try {
            for (MenuItem item : menuDAO.getAllMenuItems()) {
                if (item.getCategory() != null && !item.getCategory().isBlank()) {
                    categories.add(item.getCategory().trim());
                }
            }
        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] ERROR loading categories: " + e.getMessage());
        }
        return categories;
    }

    // ----------------------------------------------------------------
    // TABLE ASSIGNMENT
    // ----------------------------------------------------------------

    /**
     * Assigns a table to a customer — the central "seat a customer" operation.
     *
     * PROCESS:
     *   1. Look up the table in the in-memory tableCache (O(1) HashMap lookup).
     *   2. If the table is OCCUPIED, throw TableNotAvailableException.
     *   3. Otherwise:
     *      a. Update the table status to "OCCUPIED" in the DATABASE.
     *      b. Update the in-memory tableCache to reflect the new status.
     *      c. Start a TableTimerMonitor thread to track how long this table is occupied.
     *   4. Return true to indicate success.
     *
     * EXCEPTION HANDLING:
     *   We use a custom checked exception (TableNotAvailableException) so the
     *   caller (UI layer) is FORCED to handle the case where the table is busy.
     *   This is better than returning a boolean false and hoping the caller checks it.
     *
     * @param tableId      The ID of the table to assign
     * @param customerName The name of the customer being seated
     * @return             true if the table was successfully assigned
     * @throws TableNotAvailableException if the table is already occupied
     */
    public boolean assignTable(int tableId, String customerName)
            throws TableNotAvailableException {

        // Step 1: O(1) HashMap lookup — no looping needed!
        RestaurantTable table = tableCache.get(tableId);

        // Step 2: Table doesn't exist in cache (invalid ID)
        if (table == null) {
            throw new TableNotAvailableException(
                "Table #" + tableId + " does not exist."
            );
        }

        // Step 3: Table is already occupied — throw exception
        if ("OCCUPIED".equals(table.getStatus())) {
            throw new TableNotAvailableException(
                "Table #" + tableId + " is currently OCCUPIED. Cannot assign to "
                + customerName + "."
            );
        }

        try {
            // Step 4a: Persist the status change to the database
            // We pass a connection here so the DAO can update the DB record
            tableDAO.updateTableStatusOccupied(tableId, com.pixelforge.restaurant.dao.DBConnection.getConnection());

            // Step 4b: Update the in-memory cache and 2D floor grid
            table.setStatus("OCCUPIED");
            table.setOccupiedSince(java.time.LocalDateTime.now());
            tableCache.put(tableId, table);
            refreshFloorGrid();

            // Step 4c: Register the table with TableTimerMonitor (daemon background tracking)
            TableTimerMonitor.tableOccupied(tableId);

            System.out.println("[TableAndOrderService] Table #" + tableId
                + " assigned to customer: " + customerName);

            // Step 5: Return true to indicate success
            return true;

        } catch (SQLException e) {
            System.err.println("[TableAndOrderService] DB error assigning table #"
                + tableId + ": " + e.getMessage());
            e.printStackTrace();
            return false; // DB update failed; don't update cache
        }
    }

    // ----------------------------------------------------------------
    // WAITING QUEUE MANAGEMENT
    // ----------------------------------------------------------------

    /**
     * Adds a customer to the FIFO waiting queue when no table is available.
     *
     * Queue FIFO behaviour:
     *   - offer() / add() → adds to the TAIL of the queue
     *   - poll()          → removes from the HEAD of the queue
     *
     * The first customer to call addToWaitingQueue() will be the first
     * one returned by nextInQueue() when a table opens up.
     *
     * @param customerName The name of the customer to add to the waitlist
     */
    public void addToWaitingQueue(String customerName) {
        waitingQueue.offer(customerName); // offer() appends to tail of FIFO Deque
        System.out.println("[TableAndOrderService] Customer '" + customerName
            + "' added to waiting queue. Queue size: " + waitingQueue.size());
        System.out.println("  Estimated position: #" + (vipWaitlist.size() + waitingQueue.size()));
    }

    /**
     * Adds a VIP guest to the PriorityQueue waitlist so they receive priority
     * seating ahead of standard FIFO guests (1 = highest priority).
     *
     * @param customerName  VIP guest name
     * @param priorityLevel Priority tier (1 = Platinum, 2 = Gold)
     */
    public void addToVipWaitingQueue(String customerName, int priorityLevel) {
        int clampedPriority = Math.max(1, priorityLevel);
        VipGuest vip = new VipGuest(customerName, clampedPriority, vipArrivalCounter++);
        vipWaitlist.offer(vip);
        System.out.println("[TableAndOrderService] " + vip + " added to VIP PriorityQueue.");
    }

    /**
     * Returns and removes the NEXT customer from the waitlist:
     * VIP guests in PriorityQueue are seated first, then standard FIFO Deque guests.
     *
     * @return The name of the next waiting customer, or null if both queues are empty
     */
    public String nextInQueue() {
        String nextCustomer = null;
        if (!vipWaitlist.isEmpty()) {
            nextCustomer = vipWaitlist.poll().toString();
        } else {
            nextCustomer = waitingQueue.poll();
        }

        if (nextCustomer != null) {
            System.out.println("[TableAndOrderService] Next in queue: " + nextCustomer);
        } else {
            System.out.println("[TableAndOrderService] Waiting queue is empty.");
        }

        return nextCustomer;
    }

    /**
     * Returns a snapshot of the combined waitlist (VIP PriorityQueue order first,
     * followed by standard FIFO Deque order).
     *
     * @return Ordered List of waiting customer display names
     */
    public List<String> getWaitingQueue() {
        List<String> combined = new ArrayList<>();
        List<VipGuest> sortedVips = new ArrayList<>(vipWaitlist);
        Collections.sort(sortedVips);
        for (VipGuest vip : sortedVips) {
            combined.add(vip.toString());
        }
        combined.addAll(waitingQueue);
        return combined;
    }

    /**
     * Inspects the next customer to be seated (VIP priority first, else FIFO head)
     * without removing them.
     *
     * @return Display name of next customer, or null if empty
     */
    public String peekNextInQueue() {
        if (!vipWaitlist.isEmpty()) {
            return vipWaitlist.peek().toString();
        }
        return waitingQueue.peek();
    }

    /**
     * Assigns the next customer waiting in the queue (VIP priority or FIFO)
     * to the specified table. Removes from the queue only after successful assignment.
     *
     * @param tableId The ID of the table to assign
     * @throws TableNotAvailableException if the table is occupied or invalid
     */
    public void seatNextFromQueue(int tableId) throws TableNotAvailableException {
        boolean isVip = !vipWaitlist.isEmpty();
        String customer = isVip ? vipWaitlist.peek().getName() : waitingQueue.peek();
        if (customer == null) {
            System.out.println("[TableAndOrderService] Queue is empty, no customer to seat.");
            return;
        }

        boolean assigned = assignTable(tableId, customer);
        if (assigned) {
            if (isVip) {
                vipWaitlist.poll();
            } else {
                waitingQueue.poll();
            }
        }
    }

    // ----------------------------------------------------------------
    // ORDER MANAGEMENT (using CacheStore)
    // ----------------------------------------------------------------

    /**
     * Adds an item to the active order for a given table by looking up
     * the MenuItem from MenuDAO.
     *
     * @param tableId The table placing the order
     * @param itemId  The ID of the MenuItem to add
     * @param qty     The quantity to order (> 0)
     * @throws ItemNotFoundException if the item doesn't exist
     * @throws InvalidQuantityException if qty <= 0
     */
    public void addItemToOrder(int tableId, int itemId, int qty)
            throws TableNotAvailableException, ItemNotFoundException, InvalidQuantityException {
        if (!tableCache.isEmpty() && tableCache.get(tableId) == null) {
            throw new TableNotAvailableException("Table #" + tableId + " does not exist.");
        }
        if (qty <= 0) {
            throw new InvalidQuantityException("Quantity must be greater than zero. Received: " + qty);
        }

        try {
            MenuItem item = menuDAO.getMenuItemById(itemId);
            if (item == null) {
                throw new ItemNotFoundException("Menu item ID " + itemId + " not found.");
            }
            OrderItem orderItem = new OrderItem(item, qty);
            placeOrder(tableId, orderItem);
        } catch (SQLException e) {
            throw new ItemNotFoundException("Database error finding menu item ID " + itemId + ": " + e.getMessage());
        }
    }

    /**
     * Returns the list of OrderItems in the active order for a given table.
     *
     * @param tableId The table ID
     * @return List of OrderItems, or empty list if no order exists
     */
    public List<OrderItem> getOrderForTable(int tableId) {
        Order order = activeOrders.get(tableId);
        return (order != null) ? order.getItems() : new ArrayList<>();
    }

    /**
     * Updates the quantity of a specific item in the table's active order.
     *
     * @param tableId The table ID
     * @param itemId  The menu item ID
     * @param newQty  The new quantity (> 0)
     * @throws ItemNotFoundException if order or item does not exist
     * @throws InvalidQuantityException if newQty <= 0
     */
    public void updateItemQuantity(int tableId, int itemId, int newQty)
            throws ItemNotFoundException, InvalidQuantityException {
        if (newQty <= 0) {
            throw new InvalidQuantityException("Quantity must be greater than zero. Received: " + newQty);
        }

        Order order = activeOrders.get(tableId);
        if (order == null || order.getItems().isEmpty()) {
            throw new ItemNotFoundException("No active order found for table " + tableId);
        }

        boolean found = false;
        for (OrderItem oi : order.getItems()) {
            if (oi.getMenuItem().getItemId() == itemId) {
                found = true;
                break;
            }
        }

        if (!found) {
            throw new ItemNotFoundException("Item ID " + itemId + " is not in the order for table " + tableId);
        }

        order.updateQuantity(itemId, newQty);
    }

    /**
     * Removes an item from the active order for a given table.
     *
     * @param tableId The table ID
     * @param itemId  The menu item ID to remove
     * @throws ItemNotFoundException if order or item does not exist
     */
    public void removeItemFromOrder(int tableId, int itemId) throws ItemNotFoundException {
        Order order = activeOrders.get(tableId);
        if (order == null || order.getItems().isEmpty()) {
            throw new ItemNotFoundException("No active order found for table " + tableId);
        }

        boolean found = false;
        for (OrderItem oi : order.getItems()) {
            if (oi.getMenuItem().getItemId() == itemId) {
                found = true;
                break;
            }
        }

        if (!found) {
            throw new ItemNotFoundException("Item ID " + itemId + " is not in the order for table " + tableId);
        }

        order.removeItem(itemId);
    }

    /**
     * Adds an item to the active order for a given table.
     *
     * If no order exists yet for this table, a new Order is created first.
     * Orders are stored in the CacheStore<Order> (backed by HashMap internally).
     *
     * @param tableId The table placing the order
     * @param item    The OrderItem to add to the order
     */
    public void placeOrder(int tableId, OrderItem item) {
        // Check if an order already exists for this table in the cache
        Order order = activeOrders.get(tableId);

        if (order == null) {
            // No existing order — create a new one for this table
            order = new Order(tableId);
            activeOrders.put(tableId, order);
            System.out.println("[TableAndOrderService] New order started for Table #" + tableId);
        }

        // Add the item to the order (Order.addItem handles duplicate items gracefully)
        order.addItem(item);
        // Notify the Producer-Consumer kitchen dispatcher daemon thread (non-blocking)
        KitchenOrderDispatcher.dispatchOrder(tableId, item.getMenuItem().getName(), item.getQuantity());
        System.out.println("[TableAndOrderService] Added to Table #" + tableId + ": " + item);
    }

    /**
     * Returns the current active Order for a given table.
     * Returns null if no order has been placed for this table yet.
     *
     * @param tableId The table whose order to retrieve
     * @return        The active Order, or null if none exists
     */
    public Order getOrder(int tableId) {
        return activeOrders.get(tableId); // O(1) HashMap lookup via CacheStore
    }

    /**
     * Clears (removes) the active order for a given table.
     * This is called after a bill has been generated and the table is freed.
     *
     * @param tableId The table whose order to clear from the cache
     */
    public void clearOrder(int tableId) {
        activeOrders.remove(tableId);
        System.out.println("[TableAndOrderService] Order cleared for Table #" + tableId);
    }
}
