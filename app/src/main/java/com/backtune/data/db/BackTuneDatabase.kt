package com.backtune.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.backtune.data.model.DownloadEntity
import com.backtune.data.model.PlaylistEntity
import com.backtune.data.model.PlaylistTrackCrossRef
import com.backtune.data.model.TrackEntity
import com.backtune.data.model.FeedItemEntity
import com.backtune.data.model.SearchHistoryEntity
import com.backtune.data.model.SubscriptionEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        TrackEntity::class,
        DownloadEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        SubscriptionEntity::class,
        FeedItemEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class BackTuneDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun downloadDao(): DownloadDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun subscriptionDao(): SubscriptionDao
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `downloads` (
                `id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `author` TEXT NOT NULL,
                `thumbnailUrl` TEXT,
                `sourceUrl` TEXT NOT NULL,
                `isVideo` INTEGER NOT NULL,
                `qualityLabel` TEXT NOT NULL,
                `mimeType` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `progressPercent` INTEGER NOT NULL,
                `totalBytes` INTEGER NOT NULL,
                `downloadedBytes` INTEGER NOT NULL,
                `fileUri` TEXT,
                `errorMessage` TEXT,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
    }
}

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlists` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlist_tracks` (
                `playlistId` INTEGER NOT NULL,
                `trackId` TEXT NOT NULL,
                `position` INTEGER NOT NULL,
                `addedAt` INTEGER NOT NULL,
                PRIMARY KEY(`playlistId`, `trackId`),
                FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` ON `playlist_tracks` (`playlistId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackId` ON `playlist_tracks` (`trackId`)")
    }
}

private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `subscriptions` (
                `channelId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `avatarUrl` TEXT,
                `subscribedAt` INTEGER NOT NULL,
                `notify` INTEGER NOT NULL,
                PRIMARY KEY(`channelId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `feed_items` (
                `videoUrl` TEXT NOT NULL,
                `channelId` TEXT NOT NULL,
                `channelName` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `thumbnailUrl` TEXT,
                `publishedAt` INTEGER NOT NULL,
                `fetchedAt` INTEGER NOT NULL,
                PRIMARY KEY(`videoUrl`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_feed_items_channelId` ON `feed_items` (`channelId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_feed_items_publishedAt` ON `feed_items` (`publishedAt`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `search_history` (
                `query` TEXT NOT NULL,
                `searchedAt` INTEGER NOT NULL,
                PRIMARY KEY(`query`)
            )
            """.trimIndent()
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): BackTuneDatabase =
        Room.databaseBuilder(context, BackTuneDatabase::class.java, "backtune.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()

    @Provides
    fun provideTrackDao(db: BackTuneDatabase): TrackDao = db.trackDao()

    @Provides
    fun provideDownloadDao(db: BackTuneDatabase): DownloadDao = db.downloadDao()

    @Provides
    fun providePlaylistDao(db: BackTuneDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun provideSubscriptionDao(db: BackTuneDatabase): SubscriptionDao = db.subscriptionDao()
}
