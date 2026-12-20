package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProjectEntity::class,
        CustomSwatchEntity::class,
        CustomFontEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CapEditDatabase : RoomDatabase() {
    abstract fun capEditDao(): CapEditDao

    companion object {
        @Volatile
        private var INSTANCE: CapEditDatabase? = null

        fun getInstance(context: Context): CapEditDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CapEditDatabase::class.java,
                    "capedit.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
