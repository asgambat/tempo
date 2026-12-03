package com.cappielloantonio.tempo.wear.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Coda persistita del watch.
 *
 * La forma replica `Queue` del telefono (ordine + stato di riproduzione) ma non contiene URL: le
 * credenziali Subsonic si ricostruiscono al momento, non finiscono mai su disco in chiaro dentro
 * una riga di coda.
 */
@Entity(tableName = "queue_item")
data class QueueItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "media_id") val mediaId: String,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "album") val album: String?,
    @ColumnInfo(name = "cover_art_id") val coverArtId: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    /** Percorso della copia locale (Fase 3b): se valorizzato il brano si riproduce da `file://`. */
    @ColumnInfo(name = "local_path") val localPath: String? = null,
    @ColumnInfo(name = "local_artwork_path") val localArtworkPath: String? = null,
)

/** Riga unica (`id = 1`) con indice, posizione, shuffle e repeat della coda salvata. */
@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "media_id") val mediaId: String?,
    @ColumnInfo(name = "item_index") val itemIndex: Int,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "shuffle") val shuffle: Boolean,
    @ColumnInfo(name = "repeat_mode") val repeatMode: Int,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

/**
 * "Ascoltati di recente" locali: al massimo [RECENT_LIMIT] righe, aggiornate a ogni cambio brano.
 * Funzionano anche offline, a differenza dello scrobble che richiede il server.
 */
@Entity(tableName = "recent_play")
data class RecentPlayEntity(
    @PrimaryKey @ColumnInfo(name = "media_id") val mediaId: String,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "album") val album: String?,
    @ColumnInfo(name = "cover_art_id") val coverArtId: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "played_at") val playedAt: Long,
) {
    companion object {
        const val RECENT_LIMIT = 50
    }
}

/**
 * File audio importati sul watch (Fase 3b).
 *
 * `localId` è stabile (`local:` + SHA-256 dei primi 64 KiB e della dimensione): un re-import dello
 * stesso contenuto non rompe coda, preferiti e playlist locali. `path` punta a una **copia** in
 * `filesDir/local`, mai al file originale dell'utente.
 */
@Entity(
    tableName = "local_file",
    indices = [Index("fingerprint"), Index(value = ["artist", "album"])],
)
data class LocalFileEntity(
    @PrimaryKey @ColumnInfo(name = "local_id") val localId: String,
    @ColumnInfo(name = "path") val path: String,
    @ColumnInfo(name = "original_path") val originalPath: String?,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "fingerprint") val fingerprint: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "album_artist") val albumArtist: String,
    @ColumnInfo(name = "track") val track: Int,
    @ColumnInfo(name = "disc") val disc: Int,
    @ColumnInfo(name = "year") val year: Int,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "artwork_path") val artworkPath: String?,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
    @ColumnInfo(name = "last_seen_at") val lastSeenAt: Long,
)

/**
 * Cache della libreria remota: artisti dell'indice, righe delle liste album, dettaglio album.
 *
 * Serve a **sfogliare senza server**. Ogni risposta di `MusicRepository` la aggiorna; quando la
 * chiamata fallisce per rete/TLS si legge da qui. Non contiene URL né credenziali: solo id e
 * metadati, che senza una sessione valgono zero. Al logout viene svuotata.
 */
@Entity(tableName = "cached_artist")
data class CachedArtistEntity(
    @PrimaryKey @ColumnInfo(name = "artist_id") val artistId: String,
    @ColumnInfo(name = "name") val name: String?,
    @ColumnInfo(name = "group_name") val groupName: String?,
    @ColumnInfo(name = "position") val position: Int,
)

/** Riga di una lista album: `sort` + `position` conservano l'ordine restituito dal server. */
@Entity(
    tableName = "cached_album_entry",
    primaryKeys = ["sort", "album_id"],
    indices = [Index("artist_id")],
)
data class CachedAlbumEntryEntity(
    @ColumnInfo(name = "sort") val sort: String,
    @ColumnInfo(name = "album_id") val albumId: String,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "name") val name: String?,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "artist_id") val artistId: String?,
    @ColumnInfo(name = "year") val year: Int,
    @ColumnInfo(name = "cover_art_id") val coverArtId: String?,
    @ColumnInfo(name = "song_count") val songCount: Int?,
    @ColumnInfo(name = "cached_at") val cachedAt: Long,
)

/** Dettaglio album: senza queste righe il dettaglio offline non ha nemmeno i brani. */
@Entity(tableName = "cached_album")
data class CachedAlbumEntity(
    @PrimaryKey @ColumnInfo(name = "album_id") val albumId: String,
    @ColumnInfo(name = "name") val name: String?,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "artist_id") val artistId: String?,
    @ColumnInfo(name = "year") val year: Int,
    @ColumnInfo(name = "cover_art_id") val coverArtId: String?,
    @ColumnInfo(name = "song_count") val songCount: Int?,
    @ColumnInfo(name = "duration") val duration: Int?,
    @ColumnInfo(name = "cached_at") val cachedAt: Long,
)

@Entity(
    tableName = "cached_album_track",
    primaryKeys = ["album_id", "track_id"],
    indices = [Index("album_id")],
)
data class CachedAlbumTrackEntity(
    @ColumnInfo(name = "album_id") val albumId: String,
    @ColumnInfo(name = "track_id") val trackId: String,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "album") val album: String?,
    @ColumnInfo(name = "cover_art_id") val coverArtId: String?,
    @ColumnInfo(name = "duration") val duration: Int?,
    @ColumnInfo(name = "track") val track: Int?,
    @ColumnInfo(name = "disc") val disc: Int?,
)

@Dao
interface LocalFileDao {

    @Query("SELECT * FROM local_file ORDER BY album_artist COLLATE NOCASE, album COLLATE NOCASE, disc, track")
    suspend fun all(): List<LocalFileEntity>

    @Query("SELECT * FROM local_file WHERE local_id = :localId")
    suspend fun byId(localId: String): LocalFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(file: LocalFileEntity)

    @Query("DELETE FROM local_file WHERE local_id = :localId")
    suspend fun delete(localId: String)

    @Query("DELETE FROM local_file")
    suspend fun deleteAll()
}

@Dao
abstract class QueueDao {

    @Query("SELECT * FROM queue_item ORDER BY position")
    abstract suspend fun items(): List<QueueItemEntity>

    @Insert
    abstract suspend fun insertAll(items: List<QueueItemEntity>)

    @Query("DELETE FROM queue_item")
    abstract suspend fun clear()

    @Transaction
    open suspend fun replace(items: List<QueueItemEntity>) {
        clear()
        insertAll(items)
    }
}

@Dao
interface PlaybackStateDao {

    @Query("SELECT * FROM playback_state WHERE id = 1")
    suspend fun state(): PlaybackStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: PlaybackStateEntity)
}

@Dao
interface RecentPlayDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(item: RecentPlayEntity)

    @Query("SELECT * FROM recent_play ORDER BY played_at DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<RecentPlayEntity>

    @Query(
        """
        DELETE FROM recent_play WHERE media_id NOT IN (
            SELECT media_id FROM recent_play ORDER BY played_at DESC LIMIT :keep
        )
        """
    )
    suspend fun trim(keep: Int)
}

@Dao
abstract class LibraryCacheDao {

    @Query("SELECT * FROM cached_artist ORDER BY position")
    abstract suspend fun artists(): List<CachedArtistEntity>

    @Query("SELECT * FROM cached_artist WHERE artist_id = :artistId")
    abstract suspend fun artist(artistId: String): CachedArtistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertArtists(artists: List<CachedArtistEntity>)

    @Query("DELETE FROM cached_artist")
    abstract suspend fun clearArtists()

    @Transaction
    open suspend fun replaceArtists(artists: List<CachedArtistEntity>) {
        clearArtists()
        insertArtists(artists)
    }

    @Query("SELECT * FROM cached_album_entry WHERE sort = :sort ORDER BY position")
    abstract suspend fun albumEntries(sort: String): List<CachedAlbumEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAlbumEntries(entries: List<CachedAlbumEntryEntity>)

    @Query("DELETE FROM cached_album_entry WHERE sort = :sort")
    abstract suspend fun clearAlbumEntries(sort: String)

    @Query("DELETE FROM cached_album_entry WHERE sort = :sort AND position >= :limit")
    abstract suspend fun trimAlbumEntries(sort: String, limit: Int)

    @Query("SELECT * FROM cached_album WHERE album_id = :albumId")
    abstract suspend fun album(albumId: String): CachedAlbumEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAlbum(album: CachedAlbumEntity)

    @Query("SELECT * FROM cached_album_track WHERE album_id = :albumId ORDER BY position")
    abstract suspend fun albumTracks(albumId: String): List<CachedAlbumTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAlbumTracks(tracks: List<CachedAlbumTrackEntity>)

    @Query("DELETE FROM cached_album_track WHERE album_id = :albumId")
    abstract suspend fun clearAlbumTracks(albumId: String)

    @Transaction
    open suspend fun replaceAlbumTracks(albumId: String, tracks: List<CachedAlbumTrackEntity>) {
        clearAlbumTracks(albumId)
        insertAlbumTracks(tracks)
    }

    /** Tiene solo i dettagli più recenti: i più vecchi spariscono insieme ai loro brani. */
    @Query(
        """
        DELETE FROM cached_album WHERE album_id NOT IN (
            SELECT album_id FROM cached_album ORDER BY cached_at DESC LIMIT :keep
        )
        """
    )
    abstract suspend fun trimAlbums(keep: Int)

    @Query("DELETE FROM cached_album_track WHERE album_id NOT IN (SELECT album_id FROM cached_album)")
    abstract suspend fun deleteOrphanTracks()

    @Query("DELETE FROM cached_album_entry")
    abstract suspend fun clearAlbumEntriesAll()

    @Query("DELETE FROM cached_album")
    abstract suspend fun clearAlbums()

    @Query("DELETE FROM cached_album_track")
    abstract suspend fun clearTracks()

    @Transaction
    open suspend fun clearAll() {
        clearArtists()
        clearAlbumEntriesAll()
        clearAlbums()
        clearTracks()
    }
}

@Database(
    entities = [
        QueueItemEntity::class,
        PlaybackStateEntity::class,
        RecentPlayEntity::class,
        LocalFileEntity::class,
        CachedArtistEntity::class,
        CachedAlbumEntryEntity::class,
        CachedAlbumEntity::class,
        CachedAlbumTrackEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class WearDatabase : RoomDatabase() {

    abstract fun queueDao(): QueueDao
    abstract fun playbackStateDao(): PlaybackStateDao
    abstract fun recentDao(): RecentPlayDao
    abstract fun localFileDao(): LocalFileDao
    abstract fun libraryCacheDao(): LibraryCacheDao

    companion object {
        @Volatile
        private var instance: WearDatabase? = null

        fun get(context: Context): WearDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WearDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }

        /**
         * Migrazione scritta a mano (schema non esportato, quindi niente `@AutoMigration`): aggiunge
         * le colonne locali alla coda e la tabella degli import. I dati dell'utente (coda, stato,
         * recenti) restano.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `queue_item` ADD COLUMN `local_path` TEXT")
                db.execSQL("ALTER TABLE `queue_item` ADD COLUMN `local_artwork_path` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_file` (
                        `local_id` TEXT NOT NULL,
                        `path` TEXT NOT NULL,
                        `original_path` TEXT,
                        `file_name` TEXT NOT NULL,
                        `size_bytes` INTEGER NOT NULL,
                        `fingerprint` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `album_artist` TEXT NOT NULL,
                        `track` INTEGER NOT NULL,
                        `disc` INTEGER NOT NULL,
                        `year` INTEGER NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `mime_type` TEXT NOT NULL,
                        `artwork_path` TEXT,
                        `imported_at` INTEGER NOT NULL,
                        `last_seen_at` INTEGER NOT NULL,
                        PRIMARY KEY(`local_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_file_fingerprint` ON `local_file` (`fingerprint`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_file_artist_album` ON `local_file` (`artist`, `album`)")
            }
        }

        /**
         * Cache della libreria remota (v3). Aggiunge solo tabelle: coda, stato e import restano.
         * Le colonne replicano esattamente le entità Kotlin, altrimenti Room rifiuta lo schema.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_artist` (
                        `artist_id` TEXT NOT NULL,
                        `name` TEXT,
                        `group_name` TEXT,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`artist_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_album_entry` (
                        `sort` TEXT NOT NULL,
                        `album_id` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `name` TEXT,
                        `artist` TEXT,
                        `artist_id` TEXT,
                        `year` INTEGER NOT NULL,
                        `cover_art_id` TEXT,
                        `song_count` INTEGER,
                        `cached_at` INTEGER NOT NULL,
                        PRIMARY KEY(`sort`, `album_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_album_entry_artist_id` " +
                        "ON `cached_album_entry` (`artist_id`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_album` (
                        `album_id` TEXT NOT NULL,
                        `name` TEXT,
                        `artist` TEXT,
                        `artist_id` TEXT,
                        `year` INTEGER NOT NULL,
                        `cover_art_id` TEXT,
                        `song_count` INTEGER,
                        `duration` INTEGER,
                        `cached_at` INTEGER NOT NULL,
                        PRIMARY KEY(`album_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_album_track` (
                        `album_id` TEXT NOT NULL,
                        `track_id` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `title` TEXT,
                        `artist` TEXT,
                        `album` TEXT,
                        `cover_art_id` TEXT,
                        `duration` INTEGER,
                        `track` INTEGER,
                        `disc` INTEGER,
                        PRIMARY KEY(`album_id`, `track_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_album_track_album_id` " +
                        "ON `cached_album_track` (`album_id`)"
                )
            }
        }

        private const val DATABASE_NAME = "wear.db"
    }
}
