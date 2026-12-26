package com.mozkhan.shop.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Audit log line: [Rec.title] = what happened, [Rec.extra] = details, [Rec.party] = the phone. */
const val REC_LOG = "LOG"

/** Money paid to a supplier: [Rec.party] = supplier, [Rec.extra] = [FROM_TILL] when taken from the cash drawer. */
const val REC_SUPPLIER_PAY = "SUPPLIER_PAY"

/** An older debt to a supplier typed in by hand. */
const val REC_SUPPLIER_DEBT = "SUPPLIER_DEBT"

/** The owner's own money: positive = put into the drawer, negative = taken out. Never part of profit. */
const val REC_OWNER = "OWNER"

/** A monthly expense: [Rec.extra] = day of the Jalali month. */
const val REC_RECURRING = "RECURRING"

/** A dated note of the shop's calendar: [Rec.ts] = the day, [Rec.amount] optional. */
const val REC_EVENT = "EVENT"

/** A supplier entered by hand: [Rec.party] = name, [Rec.title] = phone. */
const val REC_SUPPLIER = "SUPPLIER"

const val FROM_TILL = "TILL"

/** The small synced ledgers that are neither goods nor invoices (see the REC_ types). */
@Entity(tableName = "records", indices = [Index("type"), Index("ts")])
data class Rec(
    @PrimaryKey val id: String,
    val type: String,
    val title: String = "",
    val party: String = "",
    val amount: Long = 0,
    val ts: Long = System.currentTimeMillis(),
    val extra: String = "",
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Dao
interface RecordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(r: Rec)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(list: List<Rec>)
    @Query("SELECT * FROM records WHERE deleted = 0 AND type IN (:types) ORDER BY ts DESC") fun observe(types: List<String>): Flow<List<Rec>>
    @Query("SELECT * FROM records WHERE type = 'LOG' ORDER BY ts DESC LIMIT :limit") fun observeLog(limit: Int): Flow<List<Rec>>
    @Query("SELECT * FROM records WHERE deleted = 0 AND type IN (:types) ORDER BY ts DESC") suspend fun list(types: List<String>): List<Rec>
    @Query("SELECT * FROM records") suspend fun all(): List<Rec>
    @Query("SELECT * FROM records WHERE id = :id") suspend fun get(id: String): Rec?
    @Query("SELECT * FROM records WHERE id IN (:ids)") suspend fun recordsIn(ids: List<String>): List<Rec>
}

/** v12 -> v13: audit log, supplier payments, owner's money and monthly expenses */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `records` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL, `party` TEXT NOT NULL, " +
                "`amount` INTEGER NOT NULL, `ts` INTEGER NOT NULL, `extra` TEXT NOT NULL, `deleted` INTEGER NOT NULL DEFAULT 0, " +
                "`updatedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_records_type` ON `records` (`type`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_records_ts` ON `records` (`ts`)")
    }
}
