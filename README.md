# SpiceCraft — Restaurant Billing & Table Management System

> **Course:** Programming in Java (`25CSE0202`) — B.Tech CSE 3rd Semester (Continuous Evaluation 4)  
> **Team:** PixelForge (`Shiv Bhasin`, `Piyush`, `Gurnaaz Kaur`, `Bhavnoor Kaur`)  
> **Tech Stack:** Core Java 21 LTS · Apache Maven · Pure JDBC (`mysql-connector-j`) · MySQL 8.0+ · Console CLI (`Scanner`)

---

## 1. Project Overview

**SpiceCraft** is a modular, console-driven restaurant operations and billing system designed for Indian dining workflows. It manages the full dining lifecycle—from live table allocation on a `2 x 3` floor layout and VIP/FIFO waitlists to in-memory cart management, background kitchen dispatching, atomic MySQL checkout with **5% GST**, receipt archival, and daily sales analytics.

### Key Capabilities
- **Menu CRUD & Sorting:** Persistent MySQL menu catalog with natural sorting (`Comparable<MenuItem>`), price/category sorting (`Comparator`), and `TreeSet` / `LinkedHashSet` category summaries.
- **2D Floor Map & Table Allocation:** Live `2 x 3` dining floor grid (`[T1: FREE]` / `[T2: OCCUPIED]`) synchronized with an $O(1)$ `HashMap` table cache and dual waitlist (`PriorityQueue` for VIP guests + FIFO `Deque` for regular guests).
- **Safe Order Cart Operations:** `ArrayList<OrderItem>` backed by generic `CacheStore<Order>`, using explicit `Iterator.remove()` to prevent `ConcurrentModificationException`.
- **Atomic 5% GST Billing:** Calculates subtotal, 5% GST, and grand total; persists the bill and frees the table in one atomic JDBC transaction (`setAutoCommit(false)`, `commit()`, `rollback()`).
- **Multithreading & Producer-Consumer Kitchen Queue:** Background `TableTimerMonitor` daemon checks long-running tables (`synchronized` + `ConcurrentHashMap`), while `KitchenOrderDispatcher` uses `synchronized`, `wait()`, and `notifyAll()` with full `Thread.State` lifecycle tracking.
- **File I/O & Backups:** Exports formatted `.txt` bills, exports/imports CSVs using `BufferedWriter`, `BufferedReader`, and `StreamTokenizer`, and archives receipts via byte streams (`FileInputStream` / `FileOutputStream`).

---

## 2. 4-Layer Architecture & Package Structure

All source files live under `src/main/java/com/pixelforge/restaurant/` organized across 4 architectural layers and 7 modular packages:

```text
com.pixelforge.restaurant
├── ui/
│   └── MainApp.java                     # Console CLI, Scanner input validation, multi-catch, try-catch-finally
├── exception/
│   ├── TableNotAvailableException.java  # Checked exception for occupied/invalid tables
│   ├── ItemNotFoundException.java       # Checked exception for missing menu/order items
│   └── InvalidQuantityException.java    # Checked exception for qty <= 0
├── service/
│   ├── table/
│   │   └── TableAndOrderService.java    # 2D floor grid, HashMap cache, Deque + PriorityQueue, Comparator sorts
│   └── analytics/
│       └── BillingAndAnalyticsService.java # 5% GST, Streams, Optional, TreeMap bill history
├── dao/
│   ├── DBConnection.java                # Singleton JDBC Connection manager
│   ├── MenuDAO.java                     # PreparedStatement CRUD for menu_items
│   ├── TableDAO.java                    # Table queries & transactional status updates
│   └── BillDAO.java                     # Atomic bill insert + table free (commit / rollback)
├── model/
│   ├── MenuItem.java                    # Encapsulated POJO implementing Comparable<MenuItem>
│   ├── RestaurantTable.java             # Table entity with LocalDateTime occupancy tracking
│   ├── OrderItem.java                   # Composition (MenuItem + quantity)
│   ├── Order.java                       # Active cart using Iterator.remove()
│   └── Bill.java                        # Finalized bill with subtotal, 5% GST, grand total
├── thread/
│   ├── TableTimerMonitor.java           # Scheduled daemon thread with synchronized monitoring
│   └── KitchenOrderDispatcher.java      # Producer-Consumer Runnable daemon (wait/notifyAll, volatile, join)
└── util/
    ├── CacheStore.java                  # Generic CacheStore<T>, bounded <N extends Number>, ? extends MenuItem
    └── ReceiptExporter.java             # .txt receipts, CSV FileWriter/Reader, StreamTokenizer, ByteStream backup
```

---

## 3. Team Contributions

| Team Member | Assigned Packages | Owned Files & Key Concepts |
|---|---|---|
| **Shiv Bhasin** *(Lead)* | `ui`, `exception` | `MainApp.java`, `TableNotAvailableException.java`, `ItemNotFoundException.java`, `InvalidQuantityException.java` — CLI menus, `Scanner` validation, `Integer.parseInt`/`Double.parseDouble` wrappers, multi-catch (`Ex1 \| Ex2 \| Ex3`), `try-catch-finally`, explicit `throw`/`throws`. |
| **Piyush** | `dao`, `model`, `util` | `DBConnection.java` (Singleton JDBC), `MenuDAO.java` (`PreparedStatement` CRUD), `MenuItem.java` (`Comparable<MenuItem>`), `Order.java` (`Iterator.remove()`), `OrderItem.java`, `CacheStore.java` (Generics, bounded types, wildcards), and `schema.sql`. |
| **Gurnaaz Kaur** | `service.analytics`, `dao`, `model`, `util` | `BillingAndAnalyticsService.java` (5% GST, Lambdas, Stream `reduce`, `Collectors.groupingBy`, `Optional`, `TreeMap` bill history), `Bill.java`, `BillDAO.java` (ACID transactions), and `ReceiptExporter.java` (`StringBuilder`, `BufferedWriter`/`Reader`, `StreamTokenizer`, byte-stream backup). |
| **Bhavnoor Kaur** | `service.table`, `dao`, `model`, `thread` | `TableAndOrderService.java` (`2 x 3` `floorGrid`, $O(1)$ `HashMap`, `PriorityQueue` + FIFO `Deque`, `TreeSet`/`LinkedHashSet`, `Comparator`), `RestaurantTable.java`, `TableDAO.java`, `TableTimerMonitor.java`, and `KitchenOrderDispatcher.java` (`synchronized`, `wait()`, `notifyAll()`, `Thread.State`). |

---

## 4. MySQL Relational Schema

Defined in [`src/main/resources/schema.sql`](src/main/resources/schema.sql) under database **`pixelforge_restaurant`**:

1. **`menu_items`**
   - `item_id` (`INT AUTO_INCREMENT PRIMARY KEY`)
   - `name` (`VARCHAR(100) NOT NULL`)
   - `category` (`VARCHAR(50)`)
   - `price` (`DECIMAL(10,2)`)
   - `created_at` (`TIMESTAMP DEFAULT CURRENT_TIMESTAMP`)
2. **`restaurant_tables`**
   - `table_id` (`INT PRIMARY KEY`) — 6 pre-seeded tables (capacities 2, 2, 4, 4, 6, 8)
   - `capacity` (`INT NOT NULL`)
   - `status` (`ENUM('AVAILABLE', 'OCCUPIED') DEFAULT 'AVAILABLE'`)
   - `occupied_since` (`TIMESTAMP NULL`)
3. **`bills`**
   - `bill_id` (`INT AUTO_INCREMENT PRIMARY KEY`)
   - `table_id` (`INT`, Foreign Key → `restaurant_tables.table_id`)
   - `bill_details` (`TEXT`)
   - `subtotal` (`DECIMAL(10,2)`)
   - `gst` (`DECIMAL(10,2)`)
   - `grand_total` (`DECIMAL(10,2)`)
   - `bill_time` (`TIMESTAMP DEFAULT CURRENT_TIMESTAMP`)

---

## 5. Local Setup & Run Instructions

### Prerequisites
- **Java Development Kit:** JDK 21 LTS
- **Build Tool:** Apache Maven 3.8+ (or IntelliJ IDEA bundled Maven)
- **Database:** MySQL Server 8.0+ running on `localhost:3306`

### Step 1: Initialize the MySQL Database
Run the schema script in MySQL Workbench or from terminal:
```bash
mysql -u root -p < src/main/resources/schema.sql
```
This creates `pixelforge_restaurant`, builds all 3 tables, and seeds 6 tables + 10 Indian dishes.

### Step 2: Configure Local Database Credentials (Do Not Commit Passwords)
`DBConnection.java` reads credentials from Java system properties (`db.user`, `db.password`) or environment variables (`DB_USER`, `DB_PASSWORD`), defaulting to `root` and an empty password for local XAMPP/WAMP setups.

To supply your local MySQL password safely **without modifying or committing credentials into Git**:

- **Option A — Environment Variable (PowerShell):**
  ```powershell
  $env:DB_USER = "root"
  $env:DB_PASSWORD = "your_mysql_password"
  ```
- **Option B — Maven JVM System Property:**
  ```powershell
  mvn exec:java "-Dexec.mainClass=com.pixelforge.restaurant.ui.MainApp" "-Ddb.password=your_mysql_password"
  ```
- **Option C — Local IntelliJ Run Configuration:** Add `-Ddb.password=your_mysql_password` under VM options (never commit `.idea/` or hardcoded passwords in `DBConnection.java`).

### Step 3: Build & Run
```bash
mvn clean compile
mvn exec:java -Dexec.mainClass="com.pixelforge.restaurant.ui.MainApp"
```

---

## 6. Test Cases & Expected Output

| TC ID | Scenario | Input / Action | Expected Output / System Behavior |
|---|---|---|---|
| **TC-01** | **Valid Table Booking** | Main Menu → `2` (Table Management) → `2` (Assign Table) → Table ID `1`, Customer `"Aarav"` | Table `#1` updated to `OCCUPIED` in MySQL & `tableCache`; `2 x 3` floor grid displays `[T1: OCCUPIED]`; `TableTimerMonitor` tracks dining start time. |
| **TC-02** | **Double-Booking Exception** | Main Menu → `2` → `2` → Table ID `1` (already occupied), Customer `"Riya"` | Throws and catches `TableNotAvailableException`: displays `"Table #1 is currently OCCUPIED..."` and prompts to add guest to waiting queue instead of crashing. |
| **TC-03** | **Invalid Menu Item ID** | Main Menu → `3` (Order Management) → `1` → Table `1`, Item ID `999`, Qty `2` | `MenuDAO.getMenuItemById(999)` throws `ItemNotFoundException`, caught by multi-catch in `MainApp`, displaying friendly error `"Menu item with ID 999 was not found in the database."` |
| **TC-04** | **Zero / Negative Quantity** | Main Menu → `3` → `1` → Table `1`, Item ID `1`, Qty `0` | `TableAndOrderService.addItemToOrder` throws `InvalidQuantityException`: displays `"Quantity must be greater than zero. Received: 0"` without mutating the order. |
| **TC-05** | **FIFO Waitlist Seating** | Add `"Riya"` then `"Kabir"` to waiting queue; free a table and select `4` (Seat Next from Queue) | Waiting queue lists `1. Riya`, `2. Kabir` (or `[VIP-P1]` first if VIPs exist). Seating polls `"Riya"` first (FIFO), assigns table, and leaves `"Kabir"` at head. |
| **TC-06** | **Atomic 5% GST Checkout** | Order 2 × Paneer Tikka (₹280 each) on Table `1` → Main Menu → `4` (Billing) → `1` → Table `1` | Prints Subtotal `₹560.00`, GST (5%) `₹28.00`, Grand Total `₹588.00`; executes atomic JDBC transaction (`INSERT bills` + `UPDATE restaurant_tables` to `AVAILABLE`), exports `.txt` receipt, updates 2D grid to `[T1: FREE]`. |
