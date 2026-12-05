package com.aicattalk.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CatProfileEntity::class, ConversationTurnEntity::class, FavoriteSoundEntity::class],
    version = 2,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class CatTalkDatabase : RoomDatabase() {
    abstract fun catProfileDao(): CatProfileDao
    abstract fun conversationDao(): ConversationDao
    abstract fun favoriteSoundDao(): FavoriteSoundDao

    companion object {
        const val NAME = "cattalk.db"

        /**
         * v1 → v2 adds full-text search support. Written as an explicit migration
         * (no destructive fallback in release) so users never lose history.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversation_turns ADD COLUMN search_text TEXT")
                db.execSQL("UPDATE conversation_turns SET search_text = COALESCE(user_text,'') || ' ' || COALESCE(interpretation,'')")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversation_turns_is_favorite ON conversation_turns(is_favorite)")
            }
        }

        fun build(context: Context): CatTalkDatabase =
            Room.databaseBuilder(context, CatTalkDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
