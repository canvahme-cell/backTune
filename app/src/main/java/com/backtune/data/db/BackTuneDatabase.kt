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
import com.backtune.data.model.BookmarkEntity
import com.backtune.data.model.ListenEntity
import com.backtune.data.model.BlockedEntity
import com.backtune.data.model.ChannelSpeedEntity
import com.backtune.data.model.BatchDownloadEntity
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
        BookmarkEntity::class,
        ListenEntity::class,
        BlockedEntity::class,
        ChannelSpeedEntity::class,
        BatchDownloadEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class BackTuneDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun downloadDao(): DownloadDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun extrasDao(): ExtrasDao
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

private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `groupName` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `autoDownloadSince` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE TABLE IF NOT EXISTS `bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `author` TEXT NOT NULL, `thumbnailUrl` TEXT, `sourceUrl` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_trackId` ON `bookmarks` (`trackId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `listens` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `author` TEXT NOT NULL, `thumbnailUrl` TEXT, `sourceUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `startedAt` INTEGER NOT NULL, `listenedMs` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listens_startedAt` ON `listens` (`startedAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listens_trackId` ON `listens` (`trackId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `blocked` (`key` TEXT NOT NULL, `label` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`key`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `channel_speeds` (`channel` TEXT NOT NULL, `label` TEXT NOT NULL, `speed` REAL NOT NULL, PRIMARY KEY(`channel`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `batch_downloads` (`url` TEXT NOT NULL, `title` TEXT NOT NULL, `wifiOnly` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, PRIMARY KEY(`url`))")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): BackTuneDatabase =
        Room.databaseBuilder(context, BackTuneDatabase::class.java, "backtune.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
            .build()

    @Provides
    fun provideTrackDao(db: BackTuneDatabase): TrackDao = db.trackDao()

    @Provides
    fun provideDownloadDao(db: BackTuneDatabase): DownloadDao = db.downloadDao()

    @Provides
    fun providePlaylistDao(db: BackTuneDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun provideSubscriptionDao(db: BackTuneDatabase): SubscriptionDao = db.subscriptionDao()

    @Provides
    fun provideExtrasDao(db: BackTuneDatabase): ExtrasDao = db.extrasDao()
}
