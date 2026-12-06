package com.iiui.expiryguard.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.DashboardCounts
import com.iiui.expiryguard.model.ExpiryStatus
import com.iiui.expiryguard.model.Item
import com.iiui.expiryguard.model.ItemState
import com.iiui.expiryguard.model.Product
import com.iiui.expiryguard.model.SortOption
import com.iiui.expiryguard.model.StatsSummary
import com.iiui.expiryguard.model.User
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Single SQLiteOpenHelper subclass managing ExpiryGuard.db (Database Spec v1).
 *
 * Design notes for viva:
 * - Singleton instance via getInstance(context) avoids SQLite connection leaks.
 * - Uses rawQuery(sql, args) with ? placeholders to prevent SQL injection.
 * - Uses ContentValues for inserts/updates.
 * - Never calls SQL date('now') because SQLite's date('now') is UTC; instead Kotlin passes
 *   LocalDate.now() (T) and T.plusDays(N) (S) as ISO yyyy-MM-dd strings.
 */
class DatabaseHandler private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        // One execSQL per statement per DATABASE SPEC v1
        db.execSQL(
            """
            CREATE TABLE $TABLE_ITEMS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_NAME TEXT NOT NULL CHECK (length(trim($COL_NAME)) > 0),
                $COL_CATEGORY TEXT NOT NULL CHECK ($COL_CATEGORY IN ('GROCERY','MEDICINE','HOUSEHOLD')),
                $COL_QUANTITY INTEGER NOT NULL CHECK ($COL_QUANTITY > 0),
                $COL_EXPIRY_DATE TEXT NOT NULL CHECK ($COL_EXPIRY_DATE GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
                $COL_BARCODE TEXT,
                $COL_NOTES TEXT,
                $COL_STATE TEXT NOT NULL DEFAULT 'ACTIVE' CHECK ($COL_STATE IN ('ACTIVE','CONSUMED')),
                $COL_CONSUMED_AT INTEGER,
                $COL_CONSUMED_WHILE_SOON INTEGER NOT NULL DEFAULT 0 CHECK ($COL_CONSUMED_WHILE_SOON IN (0,1)),
                $COL_SNOOZED_UNTIL TEXT CHECK ($COL_SNOOZED_UNTIL IS NULL OR $COL_SNOOZED_UNTIL GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
                $COL_CREATED_AT INTEGER NOT NULL,
                CHECK (($COL_STATE='ACTIVE' AND $COL_CONSUMED_AT IS NULL) OR ($COL_STATE='CONSUMED' AND $COL_CONSUMED_AT IS NOT NULL))
            )
            """.trimIndent()
        )

        db.execSQL(
            "CREATE INDEX idx_items_state_expiry ON $TABLE_ITEMS($COL_STATE, $COL_EXPIRY_DATE)"
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_PRODUCTS (
                $COL_BARCODE TEXT PRIMARY KEY,
                $COL_NAME TEXT NOT NULL CHECK (length(trim($COL_NAME)) > 0),
                $COL_CATEGORY TEXT NOT NULL CHECK ($COL_CATEGORY IN ('GROCERY','MEDICINE','HOUSEHOLD'))
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_USERS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_EMAIL TEXT NOT NULL UNIQUE COLLATE NOCASE,
                $COL_PASSWORD_HASH TEXT NOT NULL,
                $COL_SALT TEXT NOT NULL,
                $COL_CREATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Use ALTER TABLE migrations only when schema version increments; never DROP TABLE.
    }

    // -------------------------------------------------------------------------
    // Items CRUD
    // -------------------------------------------------------------------------

    fun insertItem(item: Item): Long {
        val values = ContentValues().apply {
            put(COL_NAME, item.name.trim())
            put(COL_CATEGORY, item.category.dbValue)
            put(COL_QUANTITY, item.quantity)
            put(COL_EXPIRY_DATE, item.expiryDate.toString())
            if (item.barcode.isNullOrBlank()) putNull(COL_BARCODE) else put(COL_BARCODE, item.barcode.trim())
            if (item.notes.isNullOrBlank()) putNull(COL_NOTES) else put(COL_NOTES, item.notes.trim())
            put(COL_STATE, item.state.dbValue)
            if (item.consumedAt == null) putNull(COL_CONSUMED_AT) else put(COL_CONSUMED_AT, item.consumedAt)
            put(COL_CONSUMED_WHILE_SOON, if (item.consumedWhileSoon) 1 else 0)
            if (item.snoozedUntil == null) putNull(COL_SNOOZED_UNTIL) else put(COL_SNOOZED_UNTIL, item.snoozedUntil.toString())
            put(COL_CREATED_AT, item.createdAt)
        }
        return writableDatabase.insert(TABLE_ITEMS, null, values)
    }

    fun updateItem(item: Item): Int {
        val values = ContentValues().apply {
            put(COL_NAME, item.name.trim())
            put(COL_CATEGORY, item.category.dbValue)
            put(COL_QUANTITY, item.quantity)
            put(COL_EXPIRY_DATE, item.expiryDate.toString())
            if (item.barcode.isNullOrBlank()) putNull(COL_BARCODE) else put(COL_BARCODE, item.barcode.trim())
            if (item.notes.isNullOrBlank()) putNull(COL_NOTES) else put(COL_NOTES, item.notes.trim())
        }
        return writableDatabase.update(
            TABLE_ITEMS,
            values,
            "$COL_ID = ?",
            arrayOf(item.id.toString())
        )
    }

    fun deleteItem(itemId: Long): Int {
        return writableDatabase.delete(
            TABLE_ITEMS,
            "$COL_ID = ?",
            arrayOf(itemId.toString())
        )
    }

    fun getItemById(itemId: Long): Item? {
        val sql = "SELECT * FROM $TABLE_ITEMS WHERE $COL_ID = ? LIMIT 1"
        readableDatabase.rawQuery(sql, arrayOf(itemId.toString())).use { cursor ->
            return if (cursor.moveToFirst()) cursorToItem(cursor) else null
        }
    }

    // -------------------------------------------------------------------------
    // Dashboard Counts & Queries
    // -------------------------------------------------------------------------

    fun getDashboardCounts(
        today: LocalDate = LocalDate.now(),
        soonWindowDays: Int = 7
    ): DashboardCounts {
        val t = today.toString()
        val s = today.plusDays(soonWindowDays.toLong()).toString()
        val sql = """
            SELECT
                COALESCE(SUM(CASE WHEN $COL_EXPIRY_DATE < ? THEN 1 ELSE 0 END), 0) AS expired_cnt,
                COALESCE(SUM(CASE WHEN $COL_EXPIRY_DATE >= ? AND $COL_EXPIRY_DATE <= ? THEN 1 ELSE 0 END), 0) AS soon_cnt,
                COALESCE(SUM(CASE WHEN $COL_EXPIRY_DATE > ? THEN 1 ELSE 0 END), 0) AS safe_cnt
            FROM $TABLE_ITEMS
            WHERE $COL_STATE = 'ACTIVE'
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(t, t, s, s)).use { cursor ->
            if (cursor.moveToFirst()) {
                return DashboardCounts(
                    expired = cursor.getInt(cursor.getColumnIndexOrThrow("expired_cnt")),
                    soon = cursor.getInt(cursor.getColumnIndexOrThrow("soon_cnt")),
                    safe = cursor.getInt(cursor.getColumnIndexOrThrow("safe_cnt"))
                )
            }
        }
        return DashboardCounts()
    }

    fun getActiveItems(
        categoryFilter: Category? = null,
        statusFilter: ExpiryStatus? = null,
        sortOption: SortOption = SortOption.EXPIRY_SOONEST,
        today: LocalDate = LocalDate.now(),
        soonWindowDays: Int = 7
    ): List<Item> {
        val t = today.toString()
        val s = today.plusDays(soonWindowDays.toLong()).toString()
        val args = mutableListOf<String>()
        val where = StringBuilder("WHERE $COL_STATE = 'ACTIVE'")

        if (categoryFilter != null) {
            where.append(" AND $COL_CATEGORY = ?")
            args.add(categoryFilter.dbValue)
        }

        when (statusFilter) {
            ExpiryStatus.SAFE -> {
                where.append(" AND $COL_EXPIRY_DATE > ?")
                args.add(s)
            }
            ExpiryStatus.SOON -> {
                where.append(" AND $COL_EXPIRY_DATE >= ? AND $COL_EXPIRY_DATE <= ?")
                args.add(t)
                args.add(s)
            }
            ExpiryStatus.EXPIRED -> {
                where.append(" AND $COL_EXPIRY_DATE < ?")
                args.add(t)
            }
            null -> Unit
        }

        // Fixed ORDER BY clause comes strictly from the SortOption enum
        val sql = "SELECT * FROM $TABLE_ITEMS $where ORDER BY ${sortOption.orderByClause}"
        return queryItems(sql, args.toTypedArray())
    }

    fun searchActiveItems(
        query: String,
        statusFilter: ExpiryStatus? = null,
        today: LocalDate = LocalDate.now(),
        soonWindowDays: Int = 7
    ): List<Item> {
        val t = today.toString()
        val s = today.plusDays(soonWindowDays.toLong()).toString()
        val args = mutableListOf<String>()
        val where = StringBuilder("WHERE $COL_STATE = 'ACTIVE' AND $COL_NAME LIKE ?")
        args.add("%${query.trim()}%")

        when (statusFilter) {
            ExpiryStatus.SAFE -> {
                where.append(" AND $COL_EXPIRY_DATE > ?")
                args.add(s)
            }
            ExpiryStatus.SOON -> {
                where.append(" AND $COL_EXPIRY_DATE >= ? AND $COL_EXPIRY_DATE <= ?")
                args.add(t)
                args.add(s)
            }
            ExpiryStatus.EXPIRED -> {
                where.append(" AND $COL_EXPIRY_DATE < ?")
                args.add(t)
            }
            null -> Unit
        }

        val sql = "SELECT * FROM $TABLE_ITEMS $where ORDER BY $COL_EXPIRY_DATE ASC"
        return queryItems(sql, args.toTypedArray())
    }

    // -------------------------------------------------------------------------
    // Consume, Undo & Snooze Actions
    // -------------------------------------------------------------------------

    fun markItemConsumed(
        itemId: Long,
        nowMillis: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now(),
        soonWindowDays: Int = 7
    ) {
        val t = today.toString()
        val s = today.plusDays(soonWindowDays.toLong()).toString()
        val sql = """
            UPDATE $TABLE_ITEMS
            SET $COL_STATE = 'CONSUMED',
                $COL_CONSUMED_AT = ?,
                $COL_CONSUMED_WHILE_SOON = CASE
                    WHEN $COL_EXPIRY_DATE >= ? AND $COL_EXPIRY_DATE <= ? THEN 1
                    ELSE 0
                END
            WHERE $COL_ID = ? AND $COL_STATE = 'ACTIVE'
        """.trimIndent()
        writableDatabase.execSQL(sql, arrayOf<Any>(nowMillis, t, s, itemId))
    }

    fun undoConsumeItem(itemId: Long): Int {
        val values = ContentValues().apply {
            put(COL_STATE, ItemState.ACTIVE.dbValue)
            putNull(COL_CONSUMED_AT)
            put(COL_CONSUMED_WHILE_SOON, 0)
        }
        return writableDatabase.update(
            TABLE_ITEMS,
            values,
            "$COL_ID = ? AND $COL_STATE = 'CONSUMED'",
            arrayOf(itemId.toString())
        )
    }

    fun snoozeItemOneDay(itemId: Long, today: LocalDate = LocalDate.now()): Int {
        val values = ContentValues().apply {
            put(COL_SNOOZED_UNTIL, today.plusDays(1).toString())
        }
        return writableDatabase.update(
            TABLE_ITEMS,
            values,
            "$COL_ID = ? AND $COL_STATE = 'ACTIVE'",
            arrayOf(itemId.toString())
        )
    }

    // -------------------------------------------------------------------------
    // Stats & History
    // -------------------------------------------------------------------------

    fun getStatsSummary(today: LocalDate = LocalDate.now()): StatsSummary {
        val t = today.toString()
        val sql = """
            SELECT
                COALESCE(SUM(CASE WHEN $COL_STATE = 'CONSUMED' AND $COL_CONSUMED_WHILE_SOON = 1 THEN 1 ELSE 0 END), 0) AS saved_cnt,
                COALESCE(SUM(CASE WHEN $COL_STATE = 'CONSUMED' THEN 1 ELSE 0 END), 0) AS consumed_cnt,
                COALESCE(SUM(CASE WHEN $COL_STATE = 'ACTIVE' AND $COL_EXPIRY_DATE < ? THEN 1 ELSE 0 END), 0) AS expired_cnt
            FROM $TABLE_ITEMS
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(t)).use { cursor ->
            if (cursor.moveToFirst()) {
                return StatsSummary(
                    saved = cursor.getInt(cursor.getColumnIndexOrThrow("saved_cnt")),
                    consumed = cursor.getInt(cursor.getColumnIndexOrThrow("consumed_cnt")),
                    expired = cursor.getInt(cursor.getColumnIndexOrThrow("expired_cnt"))
                )
            }
        }
        return StatsSummary()
    }

    fun getConsumedCountsByLastFourMonths(today: LocalDate = LocalDate.now()): Map<YearMonth, Int> {
        val startMs = today.withDayOfMonth(1)
            .minusMonths(3)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        val sql = """
            SELECT strftime('%Y-%m', $COL_CONSUMED_AT / 1000, 'unixepoch', 'localtime') AS ym,
                   COUNT(*) AS cnt
            FROM $TABLE_ITEMS
            WHERE $COL_STATE = 'CONSUMED' AND $COL_CONSUMED_AT >= ?
            GROUP BY ym
        """.trimIndent()

        val map = mutableMapOf<YearMonth, Int>()
        readableDatabase.rawQuery(sql, arrayOf(startMs.toString())).use { cursor ->
            val ymIdx = cursor.getColumnIndexOrThrow("ym")
            val cntIdx = cursor.getColumnIndexOrThrow("cnt")
            while (cursor.moveToNext()) {
                val ymText = cursor.getString(ymIdx) ?: continue
                runCatching { YearMonth.parse(ymText) }.getOrNull()?.let { ym ->
                    map[ym] = cursor.getInt(cntIdx)
                }
            }
        }
        return map
    }

    fun getConsumedHistory(): List<Item> {
        val sql = "SELECT * FROM $TABLE_ITEMS WHERE $COL_STATE = 'CONSUMED' ORDER BY $COL_CONSUMED_AT DESC"
        return queryItems(sql, emptyArray())
    }

    fun getExpiredHistory(today: LocalDate = LocalDate.now()): List<Item> {
        val t = today.toString()
        val sql = """
            SELECT * FROM $TABLE_ITEMS
            WHERE $COL_STATE = 'ACTIVE' AND $COL_EXPIRY_DATE < ?
            ORDER BY $COL_EXPIRY_DATE DESC
        """.trimIndent()
        return queryItems(sql, arrayOf(t))
    }

    // -------------------------------------------------------------------------
    // Reminders
    // -------------------------------------------------------------------------

    fun getItemsDueForReminder(
        remindDays: Int,
        today: LocalDate = LocalDate.now()
    ): List<Item> {
        val t = today.toString()
        val target = today.plusDays(remindDays.toLong()).toString()
        val sql = """
            SELECT * FROM $TABLE_ITEMS
            WHERE $COL_STATE = 'ACTIVE'
              AND (
                (($COL_EXPIRY_DATE = ? OR $COL_EXPIRY_DATE = ?) AND ($COL_SNOOZED_UNTIL IS NULL OR $COL_SNOOZED_UNTIL <= ?))
                OR $COL_SNOOZED_UNTIL = ?
              )
            ORDER BY $COL_EXPIRY_DATE ASC
        """.trimIndent()
        return queryItems(sql, arrayOf(t, target, t, t))
    }

    // -------------------------------------------------------------------------
    // Learned Products (Barcode Lookup)
    // -------------------------------------------------------------------------

    fun findProductByBarcode(barcode: String): Product? {
        val clean = barcode.trim()
        if (clean.isEmpty()) return null
        val sql = "SELECT * FROM $TABLE_PRODUCTS WHERE $COL_BARCODE = ? LIMIT 1"
        readableDatabase.rawQuery(sql, arrayOf(clean)).use { cursor ->
            if (cursor.moveToFirst()) {
                return Product(
                    barcode = cursor.getString(cursor.getColumnIndexOrThrow(COL_BARCODE)),
                    name = cursor.getString(cursor.getColumnIndexOrThrow(COL_NAME)),
                    category = Category.fromDb(cursor.getString(cursor.getColumnIndexOrThrow(COL_CATEGORY)))
                )
            }
        }
        return null
    }

    fun saveProduct(product: Product): Long {
        val values = ContentValues().apply {
            put(COL_BARCODE, product.barcode.trim())
            put(COL_NAME, product.name.trim())
            put(COL_CATEGORY, product.category.dbValue)
        }
        return writableDatabase.insertWithOnConflict(
            TABLE_PRODUCTS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // -------------------------------------------------------------------------
    // Local User Accounts
    // -------------------------------------------------------------------------

    fun createUser(
        email: String,
        passwordHash: String,
        salt: String,
        createdAt: Long = System.currentTimeMillis()
    ): Long {
        val values = ContentValues().apply {
            put(COL_EMAIL, email.trim())
            put(COL_PASSWORD_HASH, passwordHash)
            put(COL_SALT, salt)
            put(COL_CREATED_AT, createdAt)
        }
        return writableDatabase.insert(TABLE_USERS, null, values)
    }

    fun findUserByEmail(email: String): User? {
        val sql = "SELECT * FROM $TABLE_USERS WHERE $COL_EMAIL = ? LIMIT 1"
        readableDatabase.rawQuery(sql, arrayOf(email.trim())).use { cursor ->
            return if (cursor.moveToFirst()) cursorToUser(cursor) else null
        }
    }

    fun findUserById(userId: Long): User? {
        val sql = "SELECT * FROM $TABLE_USERS WHERE $COL_ID = ? LIMIT 1"
        readableDatabase.rawQuery(sql, arrayOf(userId.toString())).use { cursor ->
            return if (cursor.moveToFirst()) cursorToUser(cursor) else null
        }
    }

    // -------------------------------------------------------------------------
    // Developer / Testing Utilities
    // -------------------------------------------------------------------------

    fun clearItemsAndProducts() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_ITEMS, null, null)
            db.delete(TABLE_PRODUCTS, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Seeds the exact Section 5 relative-date test dataset (for window N = 7, remind D = 3):
     * - 12 ACTIVE items: 4 Safe, 5 Soon (including today and +7; 1 snoozed to future date), 3 Expired,
     *   spanning all 3 categories (Grocery, Medicine, Household).
     * - 7 CONSUMED items: 6 in the last 4 months distributed 2, 1, 2, 1 (oldest -> newest), plus 1
     *   older than 4 months; 4 of the 7 marked consumedWhileSoon = true (Saved).
     * - Reminders query for D = 3 returns exactly Milk and Yogurt.
     */
    fun seedSampleData(today: LocalDate = LocalDate.now()) {
        val zone = ZoneId.systemDefault()
        val monthStart = today.withDayOfMonth(1)
        val nowMs = System.currentTimeMillis()

        val activeSeedItems = listOf(
            // Soon (5): +0 (Milk - due for reminder), +3 (Yogurt - due for reminder), +1, +5 (snoozed +2), +7
            Item(
                name = "Milk",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = today,
                barcode = "8964001000011",
                state = ItemState.ACTIVE,
                createdAt = nowMs - 600_000L
            ),
            Item(
                name = "Yogurt",
                category = Category.GROCERY,
                quantity = 2,
                expiryDate = today.plusDays(3),
                barcode = "8964001000028",
                state = ItemState.ACTIVE,
                createdAt = nowMs - 550_000L
            ),
            Item(
                name = "Bread",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = today.plusDays(1),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 500_000L
            ),
            Item(
                name = "Cough Syrup",
                category = Category.MEDICINE,
                quantity = 1,
                expiryDate = today.plusDays(5),
                snoozedUntil = today.plusDays(2),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 450_000L
            ),
            Item(
                name = "Dish Soap",
                category = Category.HOUSEHOLD,
                quantity = 1,
                expiryDate = today.plusDays(7),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 400_000L
            ),
            // Safe (4)
            Item(
                name = "Vitamin C",
                category = Category.MEDICINE,
                quantity = 1,
                expiryDate = today.plusDays(45),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 350_000L
            ),
            Item(
                name = "Laundry Pods",
                category = Category.HOUSEHOLD,
                quantity = 1,
                expiryDate = today.plusDays(60),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 300_000L
            ),
            Item(
                name = "Olive Oil",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = today.plusDays(90),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 250_000L
            ),
            Item(
                name = "Rice 5kg",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = today.plusDays(180),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 200_000L
            ),
            // Expired (3)
            Item(
                name = "Cheese",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = today.minusDays(1),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 150_000L
            ),
            Item(
                name = "Paracetamol",
                category = Category.MEDICINE,
                quantity = 1,
                expiryDate = today.minusDays(2),
                notes = "Keep in cool dry place",
                state = ItemState.ACTIVE,
                createdAt = nowMs - 100_000L
            ),
            Item(
                name = "Bleach",
                category = Category.HOUSEHOLD,
                quantity = 1,
                expiryDate = today.minusDays(5),
                state = ItemState.ACTIVE,
                createdAt = nowMs - 50_000L
            )
        )

        fun monthInstantMs(monthsAgo: Long, dayOffset: Long, plusMinutes: Long = 600L): Long {
            return monthStart.minusMonths(monthsAgo)
                .plusDays(dayOffset)
                .atStartOfDay(zone)
                .plusMinutes(plusMinutes)
                .toInstant()
                .toEpochMilli()
        }

        val consumedSeedItems = listOf(
            // Month -3 (2 items)
            Item(
                name = "Oats",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = monthStart.minusMonths(3).plusDays(5),
                state = ItemState.CONSUMED,
                consumedAt = monthInstantMs(3, 2),
                consumedWhileSoon = true,
                createdAt = monthInstantMs(3, 0)
            ),
            Item(
                name = "Eggs",
                category = Category.GROCERY,
                quantity = 6,
                expiryDate = monthStart.minusMonths(3).plusDays(20),
                state = ItemState.CONSUMED,
                consumedAt = monthInstantMs(3, 5),
                consumedWhileSoon = false,
                createdAt = monthInstantMs(3, 0)
            ),
            // Month -2 (1 item)
            Item(
                name = "Ibuprofen",
                category = Category.MEDICINE,
                quantity = 1,
                expiryDate = monthStart.minusMonths(2).plusDays(6),
                state = ItemState.CONSUMED,
                consumedAt = monthInstantMs(2, 3),
                consumedWhileSoon = true,
                createdAt = monthInstantMs(2, 0)
            ),
            // Month -1 (2 items)
            Item(
                name = "Butter",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = monthStart.minusMonths(1).plusDays(7),
                state = ItemState.CONSUMED,
                consumedAt = monthInstantMs(1, 4),
                consumedWhileSoon = true,
                createdAt = monthInstantMs(1, 0)
            ),
            Item(
                name = "Glass Cleaner",
                category = Category.HOUSEHOLD,
                quantity = 1,
                expiryDate = monthStart.minusMonths(1).plusDays(25),
                state = ItemState.CONSUMED,
                consumedAt = monthInstantMs(1, 8),
                consumedWhileSoon = false,
                createdAt = monthInstantMs(1, 0)
            ),
            // Current month (1 item; +10m from 1st of month guarantees >= startMs and <= now)
            Item(
                name = "Orange Juice",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = monthStart.plusDays(3),
                state = ItemState.CONSUMED,
                consumedAt = monthInstantMs(0, 0, plusMinutes = 10L),
                consumedWhileSoon = true,
                createdAt = monthInstantMs(1, 15)
            ),
            // Older than 4 months (1 item)
            Item(
                name = "Honey",
                category = Category.GROCERY,
                quantity = 1,
                expiryDate = monthStart.minusMonths(5).plusDays(20),
                state = ItemState.CONSUMED,
                consumedAt = monthInstantMs(5, 6),
                consumedWhileSoon = false,
                createdAt = monthInstantMs(5, 0)
            )
        )

        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_ITEMS, null, null)
            db.delete(TABLE_PRODUCTS, null, null)

            (activeSeedItems + consumedSeedItems).forEach { item ->
                insertItemWithDb(db, item)
            }

            saveProductWithDb(db, Product("8964001000011", "Milk", Category.GROCERY))
            saveProductWithDb(db, Product("8964001000028", "Yogurt", Category.GROCERY))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun insertItemWithDb(db: SQLiteDatabase, item: Item): Long {
        val values = ContentValues().apply {
            put(COL_NAME, item.name.trim())
            put(COL_CATEGORY, item.category.dbValue)
            put(COL_QUANTITY, item.quantity)
            put(COL_EXPIRY_DATE, item.expiryDate.toString())
            if (item.barcode.isNullOrBlank()) putNull(COL_BARCODE) else put(COL_BARCODE, item.barcode.trim())
            if (item.notes.isNullOrBlank()) putNull(COL_NOTES) else put(COL_NOTES, item.notes.trim())
            put(COL_STATE, item.state.dbValue)
            if (item.consumedAt == null) putNull(COL_CONSUMED_AT) else put(COL_CONSUMED_AT, item.consumedAt)
            put(COL_CONSUMED_WHILE_SOON, if (item.consumedWhileSoon) 1 else 0)
            if (item.snoozedUntil == null) putNull(COL_SNOOZED_UNTIL) else put(COL_SNOOZED_UNTIL, item.snoozedUntil.toString())
            put(COL_CREATED_AT, item.createdAt)
        }
        return db.insert(TABLE_ITEMS, null, values)
    }

    private fun saveProductWithDb(db: SQLiteDatabase, product: Product): Long {
        val values = ContentValues().apply {
            put(COL_BARCODE, product.barcode.trim())
            put(COL_NAME, product.name.trim())
            put(COL_CATEGORY, product.category.dbValue)
        }
        return db.insertWithOnConflict(
            TABLE_PRODUCTS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // -------------------------------------------------------------------------
    // Cursor Mappers
    // -------------------------------------------------------------------------

    private fun queryItems(sql: String, args: Array<String>): List<Item> {
        val list = mutableListOf<Item>()
        readableDatabase.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(cursorToItem(cursor))
            }
        }
        return list
    }

    private fun cursorToItem(cursor: Cursor): Item {
        val id = cursor.getLong(cursor.getColumnIndexOrThrow(COL_ID))
        val name = cursor.getString(cursor.getColumnIndexOrThrow(COL_NAME))
        val category = Category.fromDb(cursor.getString(cursor.getColumnIndexOrThrow(COL_CATEGORY)))
        val quantity = cursor.getInt(cursor.getColumnIndexOrThrow(COL_QUANTITY))
        val expiryDate = LocalDate.parse(cursor.getString(cursor.getColumnIndexOrThrow(COL_EXPIRY_DATE)))

        val barcodeIdx = cursor.getColumnIndexOrThrow(COL_BARCODE)
        val barcode = if (cursor.isNull(barcodeIdx)) null else cursor.getString(barcodeIdx)

        val notesIdx = cursor.getColumnIndexOrThrow(COL_NOTES)
        val notes = if (cursor.isNull(notesIdx)) null else cursor.getString(notesIdx)

        val state = ItemState.fromDb(cursor.getString(cursor.getColumnIndexOrThrow(COL_STATE)))

        val consumedAtIdx = cursor.getColumnIndexOrThrow(COL_CONSUMED_AT)
        val consumedAt = if (cursor.isNull(consumedAtIdx)) null else cursor.getLong(consumedAtIdx)

        val consumedWhileSoon = cursor.getInt(cursor.getColumnIndexOrThrow(COL_CONSUMED_WHILE_SOON)) == 1

        val snoozedIdx = cursor.getColumnIndexOrThrow(COL_SNOOZED_UNTIL)
        val snoozedUntil = if (cursor.isNull(snoozedIdx)) {
            null
        } else {
            LocalDate.parse(cursor.getString(snoozedIdx))
        }

        val createdAt = cursor.getLong(cursor.getColumnIndexOrThrow(COL_CREATED_AT))

        return Item(
            id = id,
            name = name,
            category = category,
            quantity = quantity,
            expiryDate = expiryDate,
            barcode = barcode,
            notes = notes,
            state = state,
            consumedAt = consumedAt,
            consumedWhileSoon = consumedWhileSoon,
            snoozedUntil = snoozedUntil,
            createdAt = createdAt
        )
    }

    private fun cursorToUser(cursor: Cursor): User {
        return User(
            id = cursor.getLong(cursor.getColumnIndexOrThrow(COL_ID)),
            email = cursor.getString(cursor.getColumnIndexOrThrow(COL_EMAIL)),
            passwordHash = cursor.getString(cursor.getColumnIndexOrThrow(COL_PASSWORD_HASH)),
            salt = cursor.getString(cursor.getColumnIndexOrThrow(COL_SALT)),
            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow(COL_CREATED_AT))
        )
    }

    companion object {
        const val DATABASE_NAME = "ExpiryGuard.db"
        const val DATABASE_VERSION = 1

        const val TABLE_ITEMS = "items"
        const val TABLE_PRODUCTS = "products"
        const val TABLE_USERS = "users"

        const val COL_ID = "_id"
        const val COL_NAME = "name"
        const val COL_CATEGORY = "category"
        const val COL_QUANTITY = "quantity"
        const val COL_EXPIRY_DATE = "expiry_date"
        const val COL_BARCODE = "barcode"
        const val COL_NOTES = "notes"
        const val COL_STATE = "state"
        const val COL_CONSUMED_AT = "consumed_at"
        const val COL_CONSUMED_WHILE_SOON = "consumed_while_soon"
        const val COL_SNOOZED_UNTIL = "snoozed_until"
        const val COL_CREATED_AT = "created_at"

        const val COL_EMAIL = "email"
        const val COL_PASSWORD_HASH = "password_hash"
        const val COL_SALT = "salt"

        @Volatile
        private var instance: DatabaseHandler? = null

        fun getInstance(context: Context): DatabaseHandler {
            return instance ?: synchronized(this) {
                instance ?: DatabaseHandler(context.applicationContext).also { instance = it }
            }
        }
    }
}
