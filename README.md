# SpiceCraft — Restaurant Billing & Table Management System

> **Course:** Programming in Java (`25CSE0202`) — B.Tech CSE 3rd Semester (CA-4 Evaluation)  
> **Team PixelForge:** Shiv Bhasin (`2510991263`) · Piyush (`2510991258`) · Gurnaaz Kaur (`2510991293`) · Bhavnoor Kaur (`2510991295`)  
> **Tech Stack:** Core Java 21 LTS · Apache Maven · Pure JDBC (`mysql-connector-j`) · MySQL 8.0+ · Console CLI (`Scanner`)

---

## 1. Project Overview

**SpiceCraft** is a 100% pure console-based restaurant billing and table management application tailored for Indian hospitality workflows. It coordinates live table occupancy on a `2 x 3` floor layout, VIP priority & FIFO customer waitlists, active order carts, non-blocking background kitchen dispatching (KOT), atomic MySQL checkout with **5% GST**, dynamic UPI receipt deep-link generation, file archiving, and Stream-powered sales analytics.

### Key Capabilities
- **Menu CRUD & Sorting:** Persistent MySQL menu catalog with natural ordering (`Comparable<MenuItem>`), price/category sorting (`Comparator`), and `TreeSet` / `LinkedHashSet` category summaries.
- **2D Floor Map & Table Allocation:** Live `2 x 3` dining floor grid (`[T1: FREE]` / `[T2: OCCUPIED]`) backed by an $O(1)$ `HashMap` table cache and dual waitlist (`PriorityQueue` for VIP guests + FIFO `Deque` for standard guests).
- **Bidirectional & Safe Order Cart:** `ArrayList<OrderItem>` inside generic `CacheStore<Order>`, using forward `Iterator.remove()` to avoid `ConcurrentModificationException` and `ListIterator` (`hasPrevious()` / `previous()`) for reverse summaries.
- **Atomic 5% GST Billing & Dynamic UPI Link:** Computes subtotal, 5% GST, and grand total; saves the bill and marks the table `AVAILABLE` inside one atomic JDBC transaction (`setAutoCommit(false)`, `commit()`, `rollback()`), then prints an NPCI UPI deep-link (`upi://pay?pa=spicecraft@upi&pn=SpiceCraft&am=<grandTotal>&cu=INR`) on the `.txt` receipt.
- **Multithreading & KOT Display:** Background `TableTimerMonitor` daemon monitors occupied tables (`synchronized` + `ConcurrentHashMap`), while `KitchenOrderDispatcher` uses `synchronized`, `wait()`, and `notifyAll()` with full `Thread.State` lifecycle tracking displayed under the console **KOT Priority Display**.
- **File I/O & Backups:** Exports formatted `.txt` bills, exports/imports CSVs using `BufferedWriter`, `BufferedReader`, and `StreamTokenizer`, and archives receipts using byte streams (`FileInputStream` / `FileOutputStream`).

---

## 2. 4-Layer Console Architecture & Package Structure

All Java source files live under `src/main/java/com/pixelforge/restaurant/` organized across 4 architectural layers and 7 packages:

```text
com.pixelforge.restaurant
├── ui/
│   └── MainApp.java                     # Console CLI, Scanner validation, multi-catch, try-catch-finally, KOT display
├── exception/
│   ├── TableNotAvailableException.java  # Checked exception for occupied/invalid tables
│   ├── ItemNotFoundException.java       # Checked exception for missing menu/order items
│   └── InvalidQuantityException.java    # Checked exception for qty <= 0
├── service/
│   ├── table/
│   │   └── TableAndOrderService.java    # 2D floor grid, HashMap cache, Deque + PriorityQueue, Comparator sorts
│   └── analytics/
│       └── BillingAndAnalyticsService.java # 5% GST, Streams (distinct/sorted/limit/reduce/::), Optional, TreeMap
├── dao/
│   ├── DBConnection.java                # Singleton JDBC Connection manager
│   ├── MenuDAO.java                     # PreparedStatement CRUD for menu_items
│   ├── TableDAO.java                    # Table queries & transactional status updates
│   └── BillDAO.java                     # Atomic bill insert + table free (commit / rollback)
├── model/
│   ├── MenuItem.java                    # Encapsulated POJO implementing Comparable<MenuItem>
│   ├── RestaurantTable.java             # Table entity with LocalDateTime occupancy tracking
│   ├── OrderItem.java                   # Composition (MenuItem + quantity)
│   ├── Order.java                       # Active cart using Iterator.remove() + ListIterator reverse traversal
│   └── Bill.java                        # Finalized bill with subtotal, 5% GST, grand total
├── thread/
│   ├── TableTimerMonitor.java           # Scheduled daemon thread with synchronized monitoring
│   └── KitchenOrderDispatcher.java      # Producer-Consumer Runnable daemon (wait/notifyAll, volatile, join)
└── util/
    ├── CacheStore.java                  # Generic CacheStore<T>, bounded <N extends Number>, ? extends MenuItem
    └── ReceiptExporter.java             # .txt receipts + UPI deep-link, CSV FileWriter/Reader, StreamTokenizer, ByteStream backup
```

---

## 3. Team PixelForge — Member Contributions

| Team Member | Roll Number | Assigned Packages | Owned Files & Key Contributions |
|---|---|---|---|
| **Shiv Bhasin** *(Lead)* | `2510991263` | `ui`, `exception` | `MainApp.java`, `TableNotAvailableException.java`, `ItemNotFoundException.java`, `InvalidQuantityException.java` — Console CLI menus, `Scanner` validation, `Integer.parseInt`/`Double.parseDouble` wrappers, multi-catch (`Ex1 \| Ex2 \| Ex3`), `try-catch-finally`, explicit `throw`/`throws`, KOT console display. |
| **Piyush** | `2510991258` | `dao`, `model`, `util` | `DBConnection.java` (Singleton JDBC), `MenuDAO.java` (`PreparedStatement` CRUD), `MenuItem.java` (`Comparable<MenuItem>`), `Order.java` (`Iterator.remove()` + `ListIterator`), `OrderItem.java`, `CacheStore.java` (Generics, bounded types, wildcards), and `schema.sql`. |
| **Gurnaaz Kaur** | `2510991293` | `service.analytics`, `dao`, `model`, `util` | `BillingAndAnalyticsService.java` (5% GST, Lambdas, Stream `reduce`/`distinct`/`sorted`/`limit(3)`/method refs, `Collectors.groupingBy`, `Optional`, `TreeMap`), `Bill.java`, `BillDAO.java` (ACID transactions), and `ReceiptExporter.java` (`StringBuilder`, UPI deep-link, `BufferedWriter`/`Reader`, `StreamTokenizer`, byte-stream backup). |
| **Bhavnoor Kaur** | `2510991295` | `service.table`, `dao`, `model`, `thread` | `TableAndOrderService.java` (`2 x 3` `floorGrid`, $O(1)$ `HashMap`, `PriorityQueue` + FIFO `Deque`, `TreeSet`/`LinkedHashSet`, `Comparator`), `RestaurantTable.java`, `TableDAO.java`, `TableTimerMonitor.java`, and `KitchenOrderDispatcher.java` (`synchronized`, `wait()`, `notifyAll()`, `Thread.State`). |

---

## 4. 25CSE0202 Syllabus Mapping Table (Lectures 1–60)

| Lectures | Core Syllabus Topic | Implementation in SpiceCraft |
|---|---|---|
| **L1–L10** | OOP Pillars, Encapsulation, Constructors, `toString()`, Wrappers (`Integer`, `Double`), Strings & `StringBuilder` | `MenuItem`, `RestaurantTable`, `OrderItem`, `Order`, `Bill` POJOs; `ReceiptExporter` & `MainApp` `StringBuilder` + `Integer.parseInt` / `Double.parseDouble` |
| **L11–L15** | Multi-Dimensional Arrays (`2D Array`), Control Flow & Modular Methods | `String[][] floorGrid` (`2 x 3`) in `TableAndOrderService.java` rendered in `MainApp.showTableManagement` |
| **L16–L19** | Custom Checked Exceptions, `throw`/`throws`, `try-catch-finally`, Multi-Catch, `try-with-resources` | `TableNotAvailableException`, `ItemNotFoundException`, `InvalidQuantityException`; `MainApp` multi-catch & `try-catch-finally` |
| **L20–L26** | Collections Framework (`ArrayList`, `LinkedList`, `Deque`, `PriorityQueue`, `HashMap`, `TreeSet`, `LinkedHashSet`, `TreeMap`), `Iterator`, `ListIterator`, `Comparable`, `Comparator` | `Order.java` (`Iterator.remove()` + `ListIterator` reverse traversal), `MenuItem` (`Comparable`), `TableAndOrderService` (`Comparator`, `TreeSet`, `LinkedHashSet`, `PriorityQueue`, `Deque`, `HashMap`), `BillingAndAnalyticsService` (`TreeMap`) |
| **L27–L32** | Generics, Diamond Operator `<>`, Bounded Types (`<N extends Number>`), Wildcards (`? extends T`) | `CacheStore<T>`, `CacheStore.sumAmounts(List<N>)`, `CacheStore.sumMenuPrices(List<? extends MenuItem>)` |
| **L33–L40** | Multithreading, `Runnable`, Daemon Threads, `Thread.State` Lifecycle, Priority, `volatile`, `synchronized`, `wait()` / `notifyAll()`, `interrupt()` & `join()` | `TableTimerMonitor.java` (`ScheduledExecutorService`, `ConcurrentHashMap`, `synchronized`) & `KitchenOrderDispatcher.java` (Producer-Consumer `wait`/`notifyAll`, `NEW` → `RUNNABLE` → `TIMED_WAITING` → `TERMINATED`) |
| **L41–L48** | Java 8 Lambdas, Functional Interfaces, Method References (`::`), Stream API (`filter`, `map`, `flatMap`, `distinct`, `sorted`, `limit`, `reduce`, `Collectors.groupingBy`), `Optional`, `java.time.LocalDateTime` | `BillingAndAnalyticsService.java` (`calculateSubtotal`, `getDailyRevenue`, `getCategoryWiseRevenue`, `getTopSellingItem`, `getTopDistinctOrderedDishes`, `printDailySalesReport`) |
| **L49–L54** | File I/O Streams: Character (`FileWriter`/`BufferedWriter`, `FileReader`/`BufferedReader`), `StreamTokenizer`, Byte (`FileInputStream`/`FileOutputStream`) | `ReceiptExporter.java` (`.txt` receipt + UPI deep-link, CSV export, `importMenuWithTokenizer`, `backupReceiptsWithByteStreams`) |
| **L55–L60** | Pure JDBC with MySQL 8+: Singleton `DriverManager`, `PreparedStatement`, `ResultSet`, Explicit ACID Transactions (`setAutoCommit(false)`, `commit()`, `rollback()`) | `DBConnection.java`, `MenuDAO.java`, `TableDAO.java`, `BillDAO.saveBillAndFreeTable()` |

---

## 5. MySQL Relational Schema

Defined in [`src/main/resources/schema.sql`](src/main/resources/schema.sql) under database **`pixelforge_restaurant`**:

1. **`menu_items`**: `item_id` (`INT AUTO_INCREMENT PK`), `name` (`VARCHAR(100) NOT NULL`), `category` (`VARCHAR(50)`), `price` (`DECIMAL(10,2)`), `created_at` (`TIMESTAMP`)
2. **`restaurant_tables`**: `table_id` (`INT PK` — 6 pre-seeded tables), `capacity` (`INT NOT NULL`), `status` (`ENUM('AVAILABLE', 'OCCUPIED')`), `occupied_since` (`TIMESTAMP NULL`)
3. **`bills`**: `bill_id` (`INT AUTO_INCREMENT PK`), `table_id` (`INT FK -> restaurant_tables.table_id`), `bill_details` (`TEXT`), `subtotal` (`DECIMAL(10,2)`), `gst` (`DECIMAL(10,2)`), `grand_total` (`DECIMAL(10,2)`), `bill_time` (`TIMESTAMP`)

---

## 6. Local Setup & Run Instructions

### Prerequisites
- **JDK:** Java 21 LTS
- **Build Tool:** Apache Maven 3.8+ (or IntelliJ IDEA bundled Maven)
- **Database:** MySQL Server 8.0+ on `localhost:3306`

### Step 1: Load the MySQL Schema
```bash
mysql -u root -p < src/main/resources/schema.sql
```
Creates `pixelforge_restaurant`, all 3 tables, 6 pre-seeded tables, and 10 Indian cuisine menu items.

### Step 2: Configure Local MySQL Credentials Safely
`DBConnection.java` reads credentials from `-Ddb.user` / `-Ddb.password` or environment variables `DB_USER` / `DB_PASSWORD` (defaulting to `root` with an empty password). Never hardcode or commit personal credentials in `DBConnection.java`.

```powershell
# PowerShell example using JVM system property:
mvn exec:java "-Dexec.mainClass=com.pixelforge.restaurant.ui.MainApp" "-Ddb.password=your_mysql_password"
```

### Step 3: Build & Run
```bash
mvn clean compile
mvn exec:java -Dexec.mainClass="com.pixelforge.restaurant.ui.MainApp"
```

---

## 7. Test Cases & Expected Output

| TC ID | Scenario | Input / Action | Expected Output / System Behavior |
|---|---|---|---|
| **TC-01** | **Valid Table Booking** | Main Menu → `2` (Table Management) → `2` (Assign Table) → Table ID `1`, Customer `"Aarav"` | Table `#1` updated to `OCCUPIED` in MySQL & `tableCache`; `2 x 3` floor grid displays `[T1: OCCUPIED]`; `TableTimerMonitor` tracks dining start time. |
| **TC-02** | **Double-Booking Exception** | Main Menu → `2` → `2` → Table ID `1` (already occupied), Customer `"Riya"` | Throws and catches `TableNotAvailableException`: displays `"Table #1 is currently OCCUPIED..."` and prompts to add guest to waiting queue instead of crashing. |
| **TC-03** | **Invalid Menu Item ID** | Main Menu → `3` (Order Management) → `1` → Table `1`, Item ID `999`, Qty `2` | `MenuDAO.getMenuItemById(999)` throws `ItemNotFoundException`, caught by multi-catch in `MainApp`, displaying `"Menu item with ID 999 was not found in the database."` |
| **TC-04** | **Zero / Negative Quantity** | Main Menu → `3` → `1` → Table `1`, Item ID `1`, Qty `0` | `TableAndOrderService.addItemToOrder` throws `InvalidQuantityException`: displays `"Quantity must be greater than zero. Received: 0"` without mutating the order. |
| **TC-05** | **FIFO Waitlist Seating** | Add `"Riya"` then `"Kabir"` to waiting queue; free a table and select `4` (Seat Next from Queue) | Waiting queue lists `1. Riya`, `2. Kabir` (`[VIP-P1]` first if VIPs exist). Seating polls `"Riya"` first (FIFO), assigns table, and leaves `"Kabir"` at head. |
| **TC-06** | **Atomic 5% GST Checkout & UPI Receipt** | Order 2 × Paneer Tikka (₹280 each) on Table `1` → Main Menu → `4` → `1` → Table `1` | Prints Subtotal `₹560.00`, GST (5%) `₹28.00`, Grand Total `₹588.00`; executes atomic JDBC transaction (`INSERT bills` + `UPDATE restaurant_tables` to `AVAILABLE`), exports `.txt` receipt with `upi://pay?pa=spicecraft@upi&pn=SpiceCraft&am=588.00&cu=INR`, and updates 2D grid to `[T1: FREE]`. |
