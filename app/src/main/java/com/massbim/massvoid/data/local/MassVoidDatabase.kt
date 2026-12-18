package com.massbim.massvoid.data.local

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import com.massbim.massvoid.data.local.dao.BugDraftDao
import com.massbim.massvoid.data.local.dao.CleanupHistoryDao
import com.massbim.massvoid.data.local.dao.FileHashCacheDao
import com.massbim.massvoid.data.local.dao.VoidTrashDao
import com.massbim.massvoid.data.local.dao.WhitelistDao
import com.massbim.massvoid.data.local.entity.BugDraftEntity
import com.massbim.massvoid.data.local.entity.CleanupHistoryEntity
import com.massbim.massvoid.data.local.entity.FileHashCacheEntity
import com.massbim.massvoid.data.local.entity.VoidTrashEntity
import com.massbim.massvoid.data.local.entity.WhitelistEntity
import kotlinx.coroutines.Dispatchers

@Database(
    entities = [
        VoidTrashEntity::class,
        FileHashCacheEntity::class,
        WhitelistEntity::class,
        CleanupHistoryEntity::class,
        BugDraftEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class MassVoidDatabase : RoomDatabase() {
    abstract fun voidTrashDao(): VoidTrashDao
    abstract fun fileHashCacheDao(): FileHashCacheDao
    abstract fun whitelistDao(): WhitelistDao
    abstract fun cleanupHistoryDao(): CleanupHistoryDao
    abstract fun bugDraftDao(): BugDraftDao

    companion object {
        const val DATABASE_NAME: String = "massvoid.db"

        @Volatile
        private var instance: MassVoidDatabase? = null

        fun getInstance(context: Context): MassVoidDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext).also { instance = it }
            }
        }

        fun buildDatabase(context: Context): MassVoidDatabase {
            return Room.databaseBuilder<MassVoidDatabase>(
                context = context,
                name = DATABASE_NAME,
            )
                .setDriver(AndroidSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .addCallback(WalModeCallback)
                .build()
        }

        fun buildInMemoryForTest(context: Context): MassVoidDatabase {
            return Room.inMemoryDatabaseBuilder<MassVoidDatabase>(
                context = context,
            )
                .setDriver(AndroidSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .addCallback(WalModeCallback)
                .build()
        }

        private object WalModeCallback : Callback() {
            override suspend fun onOpen(connection: SQLiteConnection) {
                connection.execSQL("PRAGMA journal_mode=WAL;")
                connection.execSQL("PRAGMA foreign_keys=ON;")
            }
        }
    }
}
