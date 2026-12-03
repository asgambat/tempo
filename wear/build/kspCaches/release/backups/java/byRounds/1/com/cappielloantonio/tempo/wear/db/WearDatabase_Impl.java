package com.cappielloantonio.tempo.wear.db;

import androidx.annotation.NonNull;
import androidx.room.DatabaseConfiguration;
import androidx.room.InvalidationTracker;
import androidx.room.RoomDatabase;
import androidx.room.RoomOpenHelper;
import androidx.room.migration.AutoMigrationSpec;
import androidx.room.migration.Migration;
import androidx.room.util.DBUtil;
import androidx.room.util.TableInfo;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.processing.Generated;

@Generated("androidx.room.RoomProcessor")
@SuppressWarnings({"unchecked", "deprecation"})
public final class WearDatabase_Impl extends WearDatabase {
  private volatile QueueDao _queueDao;

  private volatile PlaybackStateDao _playbackStateDao;

  private volatile RecentPlayDao _recentPlayDao;

  private volatile LocalFileDao _localFileDao;

  private volatile LibraryCacheDao _libraryCacheDao;

  @Override
  @NonNull
  protected SupportSQLiteOpenHelper createOpenHelper(@NonNull final DatabaseConfiguration config) {
    final SupportSQLiteOpenHelper.Callback _openCallback = new RoomOpenHelper(config, new RoomOpenHelper.Delegate(3) {
      @Override
      public void createAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `queue_item` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `position` INTEGER NOT NULL, `media_id` TEXT NOT NULL, `title` TEXT, `artist` TEXT, `album` TEXT, `cover_art_id` TEXT, `duration_ms` INTEGER NOT NULL, `local_path` TEXT, `local_artwork_path` TEXT)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `playback_state` (`id` INTEGER NOT NULL, `media_id` TEXT, `item_index` INTEGER NOT NULL, `position_ms` INTEGER NOT NULL, `shuffle` INTEGER NOT NULL, `repeat_mode` INTEGER NOT NULL, PRIMARY KEY(`id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `recent_play` (`media_id` TEXT NOT NULL, `title` TEXT, `artist` TEXT, `album` TEXT, `cover_art_id` TEXT, `duration_ms` INTEGER NOT NULL, `played_at` INTEGER NOT NULL, PRIMARY KEY(`media_id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `local_file` (`local_id` TEXT NOT NULL, `path` TEXT NOT NULL, `original_path` TEXT, `file_name` TEXT NOT NULL, `size_bytes` INTEGER NOT NULL, `fingerprint` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `album_artist` TEXT NOT NULL, `track` INTEGER NOT NULL, `disc` INTEGER NOT NULL, `year` INTEGER NOT NULL, `duration_ms` INTEGER NOT NULL, `mime_type` TEXT NOT NULL, `artwork_path` TEXT, `imported_at` INTEGER NOT NULL, `last_seen_at` INTEGER NOT NULL, PRIMARY KEY(`local_id`))");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_file_fingerprint` ON `local_file` (`fingerprint`)");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_file_artist_album` ON `local_file` (`artist`, `album`)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `cached_artist` (`artist_id` TEXT NOT NULL, `name` TEXT, `group_name` TEXT, `position` INTEGER NOT NULL, PRIMARY KEY(`artist_id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `cached_album_entry` (`sort` TEXT NOT NULL, `album_id` TEXT NOT NULL, `position` INTEGER NOT NULL, `name` TEXT, `artist` TEXT, `artist_id` TEXT, `year` INTEGER NOT NULL, `cover_art_id` TEXT, `song_count` INTEGER, `cached_at` INTEGER NOT NULL, PRIMARY KEY(`sort`, `album_id`))");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_album_entry_artist_id` ON `cached_album_entry` (`artist_id`)");
        db.execSQL("CREATE TABLE IF NOT EXISTS `cached_album` (`album_id` TEXT NOT NULL, `name` TEXT, `artist` TEXT, `artist_id` TEXT, `year` INTEGER NOT NULL, `cover_art_id` TEXT, `song_count` INTEGER, `duration` INTEGER, `cached_at` INTEGER NOT NULL, PRIMARY KEY(`album_id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `cached_album_track` (`album_id` TEXT NOT NULL, `track_id` TEXT NOT NULL, `position` INTEGER NOT NULL, `title` TEXT, `artist` TEXT, `album` TEXT, `cover_art_id` TEXT, `duration` INTEGER, `track` INTEGER, `disc` INTEGER, PRIMARY KEY(`album_id`, `track_id`))");
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_album_track_album_id` ON `cached_album_track` (`album_id`)");
        db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)");
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '73a5473846e565ef0a61940eb585a6a6')");
      }

      @Override
      public void dropAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("DROP TABLE IF EXISTS `queue_item`");
        db.execSQL("DROP TABLE IF EXISTS `playback_state`");
        db.execSQL("DROP TABLE IF EXISTS `recent_play`");
        db.execSQL("DROP TABLE IF EXISTS `local_file`");
        db.execSQL("DROP TABLE IF EXISTS `cached_artist`");
        db.execSQL("DROP TABLE IF EXISTS `cached_album_entry`");
        db.execSQL("DROP TABLE IF EXISTS `cached_album`");
        db.execSQL("DROP TABLE IF EXISTS `cached_album_track`");
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onDestructiveMigration(db);
          }
        }
      }

      @Override
      public void onCreate(@NonNull final SupportSQLiteDatabase db) {
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onCreate(db);
          }
        }
      }

      @Override
      public void onOpen(@NonNull final SupportSQLiteDatabase db) {
        mDatabase = db;
        internalInitInvalidationTracker(db);
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onOpen(db);
          }
        }
      }

      @Override
      public void onPreMigrate(@NonNull final SupportSQLiteDatabase db) {
        DBUtil.dropFtsSyncTriggers(db);
      }

      @Override
      public void onPostMigrate(@NonNull final SupportSQLiteDatabase db) {
      }

      @Override
      @NonNull
      public RoomOpenHelper.ValidationResult onValidateSchema(
          @NonNull final SupportSQLiteDatabase db) {
        final HashMap<String, TableInfo.Column> _columnsQueueItem = new HashMap<String, TableInfo.Column>(10);
        _columnsQueueItem.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("position", new TableInfo.Column("position", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("media_id", new TableInfo.Column("media_id", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("title", new TableInfo.Column("title", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("artist", new TableInfo.Column("artist", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("album", new TableInfo.Column("album", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("cover_art_id", new TableInfo.Column("cover_art_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("duration_ms", new TableInfo.Column("duration_ms", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("local_path", new TableInfo.Column("local_path", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsQueueItem.put("local_artwork_path", new TableInfo.Column("local_artwork_path", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysQueueItem = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesQueueItem = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoQueueItem = new TableInfo("queue_item", _columnsQueueItem, _foreignKeysQueueItem, _indicesQueueItem);
        final TableInfo _existingQueueItem = TableInfo.read(db, "queue_item");
        if (!_infoQueueItem.equals(_existingQueueItem)) {
          return new RoomOpenHelper.ValidationResult(false, "queue_item(com.cappielloantonio.tempo.wear.db.QueueItemEntity).\n"
                  + " Expected:\n" + _infoQueueItem + "\n"
                  + " Found:\n" + _existingQueueItem);
        }
        final HashMap<String, TableInfo.Column> _columnsPlaybackState = new HashMap<String, TableInfo.Column>(6);
        _columnsPlaybackState.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPlaybackState.put("media_id", new TableInfo.Column("media_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPlaybackState.put("item_index", new TableInfo.Column("item_index", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPlaybackState.put("position_ms", new TableInfo.Column("position_ms", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPlaybackState.put("shuffle", new TableInfo.Column("shuffle", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsPlaybackState.put("repeat_mode", new TableInfo.Column("repeat_mode", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysPlaybackState = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesPlaybackState = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoPlaybackState = new TableInfo("playback_state", _columnsPlaybackState, _foreignKeysPlaybackState, _indicesPlaybackState);
        final TableInfo _existingPlaybackState = TableInfo.read(db, "playback_state");
        if (!_infoPlaybackState.equals(_existingPlaybackState)) {
          return new RoomOpenHelper.ValidationResult(false, "playback_state(com.cappielloantonio.tempo.wear.db.PlaybackStateEntity).\n"
                  + " Expected:\n" + _infoPlaybackState + "\n"
                  + " Found:\n" + _existingPlaybackState);
        }
        final HashMap<String, TableInfo.Column> _columnsRecentPlay = new HashMap<String, TableInfo.Column>(7);
        _columnsRecentPlay.put("media_id", new TableInfo.Column("media_id", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsRecentPlay.put("title", new TableInfo.Column("title", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsRecentPlay.put("artist", new TableInfo.Column("artist", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsRecentPlay.put("album", new TableInfo.Column("album", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsRecentPlay.put("cover_art_id", new TableInfo.Column("cover_art_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsRecentPlay.put("duration_ms", new TableInfo.Column("duration_ms", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsRecentPlay.put("played_at", new TableInfo.Column("played_at", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysRecentPlay = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesRecentPlay = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoRecentPlay = new TableInfo("recent_play", _columnsRecentPlay, _foreignKeysRecentPlay, _indicesRecentPlay);
        final TableInfo _existingRecentPlay = TableInfo.read(db, "recent_play");
        if (!_infoRecentPlay.equals(_existingRecentPlay)) {
          return new RoomOpenHelper.ValidationResult(false, "recent_play(com.cappielloantonio.tempo.wear.db.RecentPlayEntity).\n"
                  + " Expected:\n" + _infoRecentPlay + "\n"
                  + " Found:\n" + _existingRecentPlay);
        }
        final HashMap<String, TableInfo.Column> _columnsLocalFile = new HashMap<String, TableInfo.Column>(18);
        _columnsLocalFile.put("local_id", new TableInfo.Column("local_id", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("path", new TableInfo.Column("path", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("original_path", new TableInfo.Column("original_path", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("file_name", new TableInfo.Column("file_name", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("size_bytes", new TableInfo.Column("size_bytes", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("fingerprint", new TableInfo.Column("fingerprint", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("title", new TableInfo.Column("title", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("artist", new TableInfo.Column("artist", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("album", new TableInfo.Column("album", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("album_artist", new TableInfo.Column("album_artist", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("track", new TableInfo.Column("track", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("disc", new TableInfo.Column("disc", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("year", new TableInfo.Column("year", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("duration_ms", new TableInfo.Column("duration_ms", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("mime_type", new TableInfo.Column("mime_type", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("artwork_path", new TableInfo.Column("artwork_path", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("imported_at", new TableInfo.Column("imported_at", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalFile.put("last_seen_at", new TableInfo.Column("last_seen_at", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysLocalFile = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesLocalFile = new HashSet<TableInfo.Index>(2);
        _indicesLocalFile.add(new TableInfo.Index("index_local_file_fingerprint", false, Arrays.asList("fingerprint"), Arrays.asList("ASC")));
        _indicesLocalFile.add(new TableInfo.Index("index_local_file_artist_album", false, Arrays.asList("artist", "album"), Arrays.asList("ASC", "ASC")));
        final TableInfo _infoLocalFile = new TableInfo("local_file", _columnsLocalFile, _foreignKeysLocalFile, _indicesLocalFile);
        final TableInfo _existingLocalFile = TableInfo.read(db, "local_file");
        if (!_infoLocalFile.equals(_existingLocalFile)) {
          return new RoomOpenHelper.ValidationResult(false, "local_file(com.cappielloantonio.tempo.wear.db.LocalFileEntity).\n"
                  + " Expected:\n" + _infoLocalFile + "\n"
                  + " Found:\n" + _existingLocalFile);
        }
        final HashMap<String, TableInfo.Column> _columnsCachedArtist = new HashMap<String, TableInfo.Column>(4);
        _columnsCachedArtist.put("artist_id", new TableInfo.Column("artist_id", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedArtist.put("name", new TableInfo.Column("name", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedArtist.put("group_name", new TableInfo.Column("group_name", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedArtist.put("position", new TableInfo.Column("position", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysCachedArtist = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesCachedArtist = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoCachedArtist = new TableInfo("cached_artist", _columnsCachedArtist, _foreignKeysCachedArtist, _indicesCachedArtist);
        final TableInfo _existingCachedArtist = TableInfo.read(db, "cached_artist");
        if (!_infoCachedArtist.equals(_existingCachedArtist)) {
          return new RoomOpenHelper.ValidationResult(false, "cached_artist(com.cappielloantonio.tempo.wear.db.CachedArtistEntity).\n"
                  + " Expected:\n" + _infoCachedArtist + "\n"
                  + " Found:\n" + _existingCachedArtist);
        }
        final HashMap<String, TableInfo.Column> _columnsCachedAlbumEntry = new HashMap<String, TableInfo.Column>(10);
        _columnsCachedAlbumEntry.put("sort", new TableInfo.Column("sort", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("album_id", new TableInfo.Column("album_id", "TEXT", true, 2, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("position", new TableInfo.Column("position", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("name", new TableInfo.Column("name", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("artist", new TableInfo.Column("artist", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("artist_id", new TableInfo.Column("artist_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("year", new TableInfo.Column("year", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("cover_art_id", new TableInfo.Column("cover_art_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("song_count", new TableInfo.Column("song_count", "INTEGER", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumEntry.put("cached_at", new TableInfo.Column("cached_at", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysCachedAlbumEntry = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesCachedAlbumEntry = new HashSet<TableInfo.Index>(1);
        _indicesCachedAlbumEntry.add(new TableInfo.Index("index_cached_album_entry_artist_id", false, Arrays.asList("artist_id"), Arrays.asList("ASC")));
        final TableInfo _infoCachedAlbumEntry = new TableInfo("cached_album_entry", _columnsCachedAlbumEntry, _foreignKeysCachedAlbumEntry, _indicesCachedAlbumEntry);
        final TableInfo _existingCachedAlbumEntry = TableInfo.read(db, "cached_album_entry");
        if (!_infoCachedAlbumEntry.equals(_existingCachedAlbumEntry)) {
          return new RoomOpenHelper.ValidationResult(false, "cached_album_entry(com.cappielloantonio.tempo.wear.db.CachedAlbumEntryEntity).\n"
                  + " Expected:\n" + _infoCachedAlbumEntry + "\n"
                  + " Found:\n" + _existingCachedAlbumEntry);
        }
        final HashMap<String, TableInfo.Column> _columnsCachedAlbum = new HashMap<String, TableInfo.Column>(9);
        _columnsCachedAlbum.put("album_id", new TableInfo.Column("album_id", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("name", new TableInfo.Column("name", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("artist", new TableInfo.Column("artist", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("artist_id", new TableInfo.Column("artist_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("year", new TableInfo.Column("year", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("cover_art_id", new TableInfo.Column("cover_art_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("song_count", new TableInfo.Column("song_count", "INTEGER", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("duration", new TableInfo.Column("duration", "INTEGER", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbum.put("cached_at", new TableInfo.Column("cached_at", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysCachedAlbum = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesCachedAlbum = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoCachedAlbum = new TableInfo("cached_album", _columnsCachedAlbum, _foreignKeysCachedAlbum, _indicesCachedAlbum);
        final TableInfo _existingCachedAlbum = TableInfo.read(db, "cached_album");
        if (!_infoCachedAlbum.equals(_existingCachedAlbum)) {
          return new RoomOpenHelper.ValidationResult(false, "cached_album(com.cappielloantonio.tempo.wear.db.CachedAlbumEntity).\n"
                  + " Expected:\n" + _infoCachedAlbum + "\n"
                  + " Found:\n" + _existingCachedAlbum);
        }
        final HashMap<String, TableInfo.Column> _columnsCachedAlbumTrack = new HashMap<String, TableInfo.Column>(10);
        _columnsCachedAlbumTrack.put("album_id", new TableInfo.Column("album_id", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("track_id", new TableInfo.Column("track_id", "TEXT", true, 2, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("position", new TableInfo.Column("position", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("title", new TableInfo.Column("title", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("artist", new TableInfo.Column("artist", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("album", new TableInfo.Column("album", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("cover_art_id", new TableInfo.Column("cover_art_id", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("duration", new TableInfo.Column("duration", "INTEGER", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("track", new TableInfo.Column("track", "INTEGER", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsCachedAlbumTrack.put("disc", new TableInfo.Column("disc", "INTEGER", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysCachedAlbumTrack = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesCachedAlbumTrack = new HashSet<TableInfo.Index>(1);
        _indicesCachedAlbumTrack.add(new TableInfo.Index("index_cached_album_track_album_id", false, Arrays.asList("album_id"), Arrays.asList("ASC")));
        final TableInfo _infoCachedAlbumTrack = new TableInfo("cached_album_track", _columnsCachedAlbumTrack, _foreignKeysCachedAlbumTrack, _indicesCachedAlbumTrack);
        final TableInfo _existingCachedAlbumTrack = TableInfo.read(db, "cached_album_track");
        if (!_infoCachedAlbumTrack.equals(_existingCachedAlbumTrack)) {
          return new RoomOpenHelper.ValidationResult(false, "cached_album_track(com.cappielloantonio.tempo.wear.db.CachedAlbumTrackEntity).\n"
                  + " Expected:\n" + _infoCachedAlbumTrack + "\n"
                  + " Found:\n" + _existingCachedAlbumTrack);
        }
        return new RoomOpenHelper.ValidationResult(true, null);
      }
    }, "73a5473846e565ef0a61940eb585a6a6", "7a8f5c61a71dbf520fb383a390ef5617");
    final SupportSQLiteOpenHelper.Configuration _sqliteConfig = SupportSQLiteOpenHelper.Configuration.builder(config.context).name(config.name).callback(_openCallback).build();
    final SupportSQLiteOpenHelper _helper = config.sqliteOpenHelperFactory.create(_sqliteConfig);
    return _helper;
  }

  @Override
  @NonNull
  protected InvalidationTracker createInvalidationTracker() {
    final HashMap<String, String> _shadowTablesMap = new HashMap<String, String>(0);
    final HashMap<String, Set<String>> _viewTables = new HashMap<String, Set<String>>(0);
    return new InvalidationTracker(this, _shadowTablesMap, _viewTables, "queue_item","playback_state","recent_play","local_file","cached_artist","cached_album_entry","cached_album","cached_album_track");
  }

  @Override
  public void clearAllTables() {
    super.assertNotMainThread();
    final SupportSQLiteDatabase _db = super.getOpenHelper().getWritableDatabase();
    try {
      super.beginTransaction();
      _db.execSQL("DELETE FROM `queue_item`");
      _db.execSQL("DELETE FROM `playback_state`");
      _db.execSQL("DELETE FROM `recent_play`");
      _db.execSQL("DELETE FROM `local_file`");
      _db.execSQL("DELETE FROM `cached_artist`");
      _db.execSQL("DELETE FROM `cached_album_entry`");
      _db.execSQL("DELETE FROM `cached_album`");
      _db.execSQL("DELETE FROM `cached_album_track`");
      super.setTransactionSuccessful();
    } finally {
      super.endTransaction();
      _db.query("PRAGMA wal_checkpoint(FULL)").close();
      if (!_db.inTransaction()) {
        _db.execSQL("VACUUM");
      }
    }
  }

  @Override
  @NonNull
  protected Map<Class<?>, List<Class<?>>> getRequiredTypeConverters() {
    final HashMap<Class<?>, List<Class<?>>> _typeConvertersMap = new HashMap<Class<?>, List<Class<?>>>();
    _typeConvertersMap.put(QueueDao.class, QueueDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(PlaybackStateDao.class, PlaybackStateDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(RecentPlayDao.class, RecentPlayDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(LocalFileDao.class, LocalFileDao_Impl.getRequiredConverters());
    _typeConvertersMap.put(LibraryCacheDao.class, LibraryCacheDao_Impl.getRequiredConverters());
    return _typeConvertersMap;
  }

  @Override
  @NonNull
  public Set<Class<? extends AutoMigrationSpec>> getRequiredAutoMigrationSpecs() {
    final HashSet<Class<? extends AutoMigrationSpec>> _autoMigrationSpecsSet = new HashSet<Class<? extends AutoMigrationSpec>>();
    return _autoMigrationSpecsSet;
  }

  @Override
  @NonNull
  public List<Migration> getAutoMigrations(
      @NonNull final Map<Class<? extends AutoMigrationSpec>, AutoMigrationSpec> autoMigrationSpecs) {
    final List<Migration> _autoMigrations = new ArrayList<Migration>();
    return _autoMigrations;
  }

  @Override
  public QueueDao queueDao() {
    if (_queueDao != null) {
      return _queueDao;
    } else {
      synchronized(this) {
        if(_queueDao == null) {
          _queueDao = new QueueDao_Impl(this);
        }
        return _queueDao;
      }
    }
  }

  @Override
  public PlaybackStateDao playbackStateDao() {
    if (_playbackStateDao != null) {
      return _playbackStateDao;
    } else {
      synchronized(this) {
        if(_playbackStateDao == null) {
          _playbackStateDao = new PlaybackStateDao_Impl(this);
        }
        return _playbackStateDao;
      }
    }
  }

  @Override
  public RecentPlayDao recentDao() {
    if (_recentPlayDao != null) {
      return _recentPlayDao;
    } else {
      synchronized(this) {
        if(_recentPlayDao == null) {
          _recentPlayDao = new RecentPlayDao_Impl(this);
        }
        return _recentPlayDao;
      }
    }
  }

  @Override
  public LocalFileDao localFileDao() {
    if (_localFileDao != null) {
      return _localFileDao;
    } else {
      synchronized(this) {
        if(_localFileDao == null) {
          _localFileDao = new LocalFileDao_Impl(this);
        }
        return _localFileDao;
      }
    }
  }

  @Override
  public LibraryCacheDao libraryCacheDao() {
    if (_libraryCacheDao != null) {
      return _libraryCacheDao;
    } else {
      synchronized(this) {
        if(_libraryCacheDao == null) {
          _libraryCacheDao = new LibraryCacheDao_Impl(this);
        }
        return _libraryCacheDao;
      }
    }
  }
}
