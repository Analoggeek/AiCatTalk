package com.aicattalk.core.database

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): CatTalkDatabase =
        Room.databaseBuilder(context, CatTalkDatabase::class.java, CatTalkDatabase.NAME)
            .addMigrations(CatTalkDatabase.MIGRATION_1_2)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()

    @Provides fun catProfileDao(db: CatTalkDatabase) = db.catProfileDao()
    @Provides fun conversationDao(db: CatTalkDatabase) = db.conversationDao()
    @Provides fun favoriteSoundDao(db: CatTalkDatabase) = db.favoriteSoundDao()
}
