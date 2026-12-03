package com.cappielloantonio.tempo.wear.db;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.CoroutinesRoom;
import androidx.room.EntityInsertionAdapter;
import androidx.room.RoomDatabase;
import androidx.room.RoomDatabaseKt;
import androidx.room.RoomSQLiteQuery;
import androidx.room.SharedSQLiteStatement;
import androidx.room.util.CursorUtil;
import androidx.room.util.DBUtil;
import androidx.sqlite.db.SupportSQLiteStatement;
import java.lang.Class;
import java.lang.Exception;
import java.lang.Integer;
import java.lang.Object;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import javax.annotation.processing.Generated;
import kotlin.Unit;
import kotlin.coroutines.Continuation;

@Generated("androidx.room.RoomProcessor")
@SuppressWarnings({"unchecked", "deprecation"})
public final class LibraryCacheDao_Impl extends LibraryCacheDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<CachedArtistEntity> __insertionAdapterOfCachedArtistEntity;

  private final EntityInsertionAdapter<CachedAlbumEntryEntity> __insertionAdapterOfCachedAlbumEntryEntity;

  private final EntityInsertionAdapter<CachedAlbumEntity> __insertionAdapterOfCachedAlbumEntity;

  private final EntityInsertionAdapter<CachedAlbumTrackEntity> __insertionAdapterOfCachedAlbumTrackEntity;

  private final SharedSQLiteStatement __preparedStmtOfClearArtists;

  private final SharedSQLiteStatement __preparedStmtOfClearAlbumEntries;

  private final SharedSQLiteStatement __preparedStmtOfTrimAlbumEntries;

  private final SharedSQLiteStatement __preparedStmtOfClearAlbumTracks;

  private final SharedSQLiteStatement __preparedStmtOfTrimAlbums;

  private final SharedSQLiteStatement __preparedStmtOfDeleteOrphanTracks;

  private final SharedSQLiteStatement __preparedStmtOfClearAlbumEntriesAll;

  private final SharedSQLiteStatement __preparedStmtOfClearAlbums;

  private final SharedSQLiteStatement __preparedStmtOfClearTracks;

  public LibraryCacheDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfCachedArtistEntity = new EntityInsertionAdapter<CachedArtistEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `cached_artist` (`artist_id`,`name`,`group_name`,`position`) VALUES (?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final CachedArtistEntity entity) {
        statement.bindString(1, entity.getArtistId());
        if (entity.getName() == null) {
          statement.bindNull(2);
        } else {
          statement.bindString(2, entity.getName());
        }
        if (entity.getGroupName() == null) {
          statement.bindNull(3);
        } else {
          statement.bindString(3, entity.getGroupName());
        }
        statement.bindLong(4, entity.getPosition());
      }
    };
    this.__insertionAdapterOfCachedAlbumEntryEntity = new EntityInsertionAdapter<CachedAlbumEntryEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `cached_album_entry` (`sort`,`album_id`,`position`,`name`,`artist`,`artist_id`,`year`,`cover_art_id`,`song_count`,`cached_at`) VALUES (?,?,?,?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final CachedAlbumEntryEntity entity) {
        statement.bindString(1, entity.getSort());
        statement.bindString(2, entity.getAlbumId());
        statement.bindLong(3, entity.getPosition());
        if (entity.getName() == null) {
          statement.bindNull(4);
        } else {
          statement.bindString(4, entity.getName());
        }
        if (entity.getArtist() == null) {
          statement.bindNull(5);
        } else {
          statement.bindString(5, entity.getArtist());
        }
        if (entity.getArtistId() == null) {
          statement.bindNull(6);
        } else {
          statement.bindString(6, entity.getArtistId());
        }
        statement.bindLong(7, entity.getYear());
        if (entity.getCoverArtId() == null) {
          statement.bindNull(8);
        } else {
          statement.bindString(8, entity.getCoverArtId());
        }
        if (entity.getSongCount() == null) {
          statement.bindNull(9);
        } else {
          statement.bindLong(9, entity.getSongCount());
        }
        statement.bindLong(10, entity.getCachedAt());
      }
    };
    this.__insertionAdapterOfCachedAlbumEntity = new EntityInsertionAdapter<CachedAlbumEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `cached_album` (`album_id`,`name`,`artist`,`artist_id`,`year`,`cover_art_id`,`song_count`,`duration`,`cached_at`) VALUES (?,?,?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final CachedAlbumEntity entity) {
        statement.bindString(1, entity.getAlbumId());
        if (entity.getName() == null) {
          statement.bindNull(2);
        } else {
          statement.bindString(2, entity.getName());
        }
        if (entity.getArtist() == null) {
          statement.bindNull(3);
        } else {
          statement.bindString(3, entity.getArtist());
        }
        if (entity.getArtistId() == null) {
          statement.bindNull(4);
        } else {
          statement.bindString(4, entity.getArtistId());
        }
        statement.bindLong(5, entity.getYear());
        if (entity.getCoverArtId() == null) {
          statement.bindNull(6);
        } else {
          statement.bindString(6, entity.getCoverArtId());
        }
        if (entity.getSongCount() == null) {
          statement.bindNull(7);
        } else {
          statement.bindLong(7, entity.getSongCount());
        }
        if (entity.getDuration() == null) {
          statement.bindNull(8);
        } else {
          statement.bindLong(8, entity.getDuration());
        }
        statement.bindLong(9, entity.getCachedAt());
      }
    };
    this.__insertionAdapterOfCachedAlbumTrackEntity = new EntityInsertionAdapter<CachedAlbumTrackEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `cached_album_track` (`album_id`,`track_id`,`position`,`title`,`artist`,`album`,`cover_art_id`,`duration`,`track`,`disc`) VALUES (?,?,?,?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final CachedAlbumTrackEntity entity) {
        statement.bindString(1, entity.getAlbumId());
        statement.bindString(2, entity.getTrackId());
        statement.bindLong(3, entity.getPosition());
        if (entity.getTitle() == null) {
          statement.bindNull(4);
        } else {
          statement.bindString(4, entity.getTitle());
        }
        if (entity.getArtist() == null) {
          statement.bindNull(5);
        } else {
          statement.bindString(5, entity.getArtist());
        }
        if (entity.getAlbum() == null) {
          statement.bindNull(6);
        } else {
          statement.bindString(6, entity.getAlbum());
        }
        if (entity.getCoverArtId() == null) {
          statement.bindNull(7);
        } else {
          statement.bindString(7, entity.getCoverArtId());
        }
        if (entity.getDuration() == null) {
          statement.bindNull(8);
        } else {
          statement.bindLong(8, entity.getDuration());
        }
        if (entity.getTrack() == null) {
          statement.bindNull(9);
        } else {
          statement.bindLong(9, entity.getTrack());
        }
        if (entity.getDisc() == null) {
          statement.bindNull(10);
        } else {
          statement.bindLong(10, entity.getDisc());
        }
      }
    };
    this.__preparedStmtOfClearArtists = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_artist";
        return _query;
      }
    };
    this.__preparedStmtOfClearAlbumEntries = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_album_entry WHERE sort = ?";
        return _query;
      }
    };
    this.__preparedStmtOfTrimAlbumEntries = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_album_entry WHERE sort = ? AND position >= ?";
        return _query;
      }
    };
    this.__preparedStmtOfClearAlbumTracks = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_album_track WHERE album_id = ?";
        return _query;
      }
    };
    this.__preparedStmtOfTrimAlbums = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "\n"
                + "        DELETE FROM cached_album WHERE album_id NOT IN (\n"
                + "            SELECT album_id FROM cached_album ORDER BY cached_at DESC LIMIT ?\n"
                + "        )\n"
                + "        ";
        return _query;
      }
    };
    this.__preparedStmtOfDeleteOrphanTracks = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_album_track WHERE album_id NOT IN (SELECT album_id FROM cached_album)";
        return _query;
      }
    };
    this.__preparedStmtOfClearAlbumEntriesAll = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_album_entry";
        return _query;
      }
    };
    this.__preparedStmtOfClearAlbums = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_album";
        return _query;
      }
    };
    this.__preparedStmtOfClearTracks = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM cached_album_track";
        return _query;
      }
    };
  }

  @Override
  public Object insertArtists(final List<CachedArtistEntity> artists,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfCachedArtistEntity.insert(artists);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAlbumEntries(final List<CachedAlbumEntryEntity> entries,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfCachedAlbumEntryEntity.insert(entries);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAlbum(final CachedAlbumEntity album,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfCachedAlbumEntity.insert(album);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object insertAlbumTracks(final List<CachedAlbumTrackEntity> tracks,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfCachedAlbumTrackEntity.insert(tracks);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object replaceArtists(final List<CachedArtistEntity> artists,
      final Continuation<? super Unit> $completion) {
    return RoomDatabaseKt.withTransaction(__db, (__cont) -> LibraryCacheDao_Impl.super.replaceArtists(artists, __cont), $completion);
  }

  @Override
  public Object replaceAlbumTracks(final String albumId, final List<CachedAlbumTrackEntity> tracks,
      final Continuation<? super Unit> $completion) {
    return RoomDatabaseKt.withTransaction(__db, (__cont) -> LibraryCacheDao_Impl.super.replaceAlbumTracks(albumId, tracks, __cont), $completion);
  }

  @Override
  public Object clearAll(final Continuation<? super Unit> $completion) {
    return RoomDatabaseKt.withTransaction(__db, (__cont) -> LibraryCacheDao_Impl.super.clearAll(__cont), $completion);
  }

  @Override
  public Object clearArtists(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearArtists.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearArtists.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearAlbumEntries(final String sort, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearAlbumEntries.acquire();
        int _argIndex = 1;
        _stmt.bindString(_argIndex, sort);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearAlbumEntries.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object trimAlbumEntries(final String sort, final int limit,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfTrimAlbumEntries.acquire();
        int _argIndex = 1;
        _stmt.bindString(_argIndex, sort);
        _argIndex = 2;
        _stmt.bindLong(_argIndex, limit);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfTrimAlbumEntries.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearAlbumTracks(final String albumId,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearAlbumTracks.acquire();
        int _argIndex = 1;
        _stmt.bindString(_argIndex, albumId);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearAlbumTracks.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object trimAlbums(final int keep, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfTrimAlbums.acquire();
        int _argIndex = 1;
        _stmt.bindLong(_argIndex, keep);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfTrimAlbums.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteOrphanTracks(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteOrphanTracks.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeleteOrphanTracks.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearAlbumEntriesAll(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearAlbumEntriesAll.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearAlbumEntriesAll.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearAlbums(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearAlbums.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearAlbums.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearTracks(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearTracks.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearTracks.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object artists(final Continuation<? super List<CachedArtistEntity>> $completion) {
    final String _sql = "SELECT * FROM cached_artist ORDER BY position";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<CachedArtistEntity>>() {
      @Override
      @NonNull
      public List<CachedArtistEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfArtistId = CursorUtil.getColumnIndexOrThrow(_cursor, "artist_id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfGroupName = CursorUtil.getColumnIndexOrThrow(_cursor, "group_name");
          final int _cursorIndexOfPosition = CursorUtil.getColumnIndexOrThrow(_cursor, "position");
          final List<CachedArtistEntity> _result = new ArrayList<CachedArtistEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CachedArtistEntity _item;
            final String _tmpArtistId;
            _tmpArtistId = _cursor.getString(_cursorIndexOfArtistId);
            final String _tmpName;
            if (_cursor.isNull(_cursorIndexOfName)) {
              _tmpName = null;
            } else {
              _tmpName = _cursor.getString(_cursorIndexOfName);
            }
            final String _tmpGroupName;
            if (_cursor.isNull(_cursorIndexOfGroupName)) {
              _tmpGroupName = null;
            } else {
              _tmpGroupName = _cursor.getString(_cursorIndexOfGroupName);
            }
            final int _tmpPosition;
            _tmpPosition = _cursor.getInt(_cursorIndexOfPosition);
            _item = new CachedArtistEntity(_tmpArtistId,_tmpName,_tmpGroupName,_tmpPosition);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object artist(final String artistId,
      final Continuation<? super CachedArtistEntity> $completion) {
    final String _sql = "SELECT * FROM cached_artist WHERE artist_id = ?";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, artistId);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<CachedArtistEntity>() {
      @Override
      @Nullable
      public CachedArtistEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfArtistId = CursorUtil.getColumnIndexOrThrow(_cursor, "artist_id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfGroupName = CursorUtil.getColumnIndexOrThrow(_cursor, "group_name");
          final int _cursorIndexOfPosition = CursorUtil.getColumnIndexOrThrow(_cursor, "position");
          final CachedArtistEntity _result;
          if (_cursor.moveToFirst()) {
            final String _tmpArtistId;
            _tmpArtistId = _cursor.getString(_cursorIndexOfArtistId);
            final String _tmpName;
            if (_cursor.isNull(_cursorIndexOfName)) {
              _tmpName = null;
            } else {
              _tmpName = _cursor.getString(_cursorIndexOfName);
            }
            final String _tmpGroupName;
            if (_cursor.isNull(_cursorIndexOfGroupName)) {
              _tmpGroupName = null;
            } else {
              _tmpGroupName = _cursor.getString(_cursorIndexOfGroupName);
            }
            final int _tmpPosition;
            _tmpPosition = _cursor.getInt(_cursorIndexOfPosition);
            _result = new CachedArtistEntity(_tmpArtistId,_tmpName,_tmpGroupName,_tmpPosition);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object albumEntries(final String sort,
      final Continuation<? super List<CachedAlbumEntryEntity>> $completion) {
    final String _sql = "SELECT * FROM cached_album_entry WHERE sort = ? ORDER BY position";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, sort);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<CachedAlbumEntryEntity>>() {
      @Override
      @NonNull
      public List<CachedAlbumEntryEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfSort = CursorUtil.getColumnIndexOrThrow(_cursor, "sort");
          final int _cursorIndexOfAlbumId = CursorUtil.getColumnIndexOrThrow(_cursor, "album_id");
          final int _cursorIndexOfPosition = CursorUtil.getColumnIndexOrThrow(_cursor, "position");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfArtist = CursorUtil.getColumnIndexOrThrow(_cursor, "artist");
          final int _cursorIndexOfArtistId = CursorUtil.getColumnIndexOrThrow(_cursor, "artist_id");
          final int _cursorIndexOfYear = CursorUtil.getColumnIndexOrThrow(_cursor, "year");
          final int _cursorIndexOfCoverArtId = CursorUtil.getColumnIndexOrThrow(_cursor, "cover_art_id");
          final int _cursorIndexOfSongCount = CursorUtil.getColumnIndexOrThrow(_cursor, "song_count");
          final int _cursorIndexOfCachedAt = CursorUtil.getColumnIndexOrThrow(_cursor, "cached_at");
          final List<CachedAlbumEntryEntity> _result = new ArrayList<CachedAlbumEntryEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CachedAlbumEntryEntity _item;
            final String _tmpSort;
            _tmpSort = _cursor.getString(_cursorIndexOfSort);
            final String _tmpAlbumId;
            _tmpAlbumId = _cursor.getString(_cursorIndexOfAlbumId);
            final int _tmpPosition;
            _tmpPosition = _cursor.getInt(_cursorIndexOfPosition);
            final String _tmpName;
            if (_cursor.isNull(_cursorIndexOfName)) {
              _tmpName = null;
            } else {
              _tmpName = _cursor.getString(_cursorIndexOfName);
            }
            final String _tmpArtist;
            if (_cursor.isNull(_cursorIndexOfArtist)) {
              _tmpArtist = null;
            } else {
              _tmpArtist = _cursor.getString(_cursorIndexOfArtist);
            }
            final String _tmpArtistId;
            if (_cursor.isNull(_cursorIndexOfArtistId)) {
              _tmpArtistId = null;
            } else {
              _tmpArtistId = _cursor.getString(_cursorIndexOfArtistId);
            }
            final int _tmpYear;
            _tmpYear = _cursor.getInt(_cursorIndexOfYear);
            final String _tmpCoverArtId;
            if (_cursor.isNull(_cursorIndexOfCoverArtId)) {
              _tmpCoverArtId = null;
            } else {
              _tmpCoverArtId = _cursor.getString(_cursorIndexOfCoverArtId);
            }
            final Integer _tmpSongCount;
            if (_cursor.isNull(_cursorIndexOfSongCount)) {
              _tmpSongCount = null;
            } else {
              _tmpSongCount = _cursor.getInt(_cursorIndexOfSongCount);
            }
            final long _tmpCachedAt;
            _tmpCachedAt = _cursor.getLong(_cursorIndexOfCachedAt);
            _item = new CachedAlbumEntryEntity(_tmpSort,_tmpAlbumId,_tmpPosition,_tmpName,_tmpArtist,_tmpArtistId,_tmpYear,_tmpCoverArtId,_tmpSongCount,_tmpCachedAt);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object album(final String albumId,
      final Continuation<? super CachedAlbumEntity> $completion) {
    final String _sql = "SELECT * FROM cached_album WHERE album_id = ?";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, albumId);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<CachedAlbumEntity>() {
      @Override
      @Nullable
      public CachedAlbumEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfAlbumId = CursorUtil.getColumnIndexOrThrow(_cursor, "album_id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfArtist = CursorUtil.getColumnIndexOrThrow(_cursor, "artist");
          final int _cursorIndexOfArtistId = CursorUtil.getColumnIndexOrThrow(_cursor, "artist_id");
          final int _cursorIndexOfYear = CursorUtil.getColumnIndexOrThrow(_cursor, "year");
          final int _cursorIndexOfCoverArtId = CursorUtil.getColumnIndexOrThrow(_cursor, "cover_art_id");
          final int _cursorIndexOfSongCount = CursorUtil.getColumnIndexOrThrow(_cursor, "song_count");
          final int _cursorIndexOfDuration = CursorUtil.getColumnIndexOrThrow(_cursor, "duration");
          final int _cursorIndexOfCachedAt = CursorUtil.getColumnIndexOrThrow(_cursor, "cached_at");
          final CachedAlbumEntity _result;
          if (_cursor.moveToFirst()) {
            final String _tmpAlbumId;
            _tmpAlbumId = _cursor.getString(_cursorIndexOfAlbumId);
            final String _tmpName;
            if (_cursor.isNull(_cursorIndexOfName)) {
              _tmpName = null;
            } else {
              _tmpName = _cursor.getString(_cursorIndexOfName);
            }
            final String _tmpArtist;
            if (_cursor.isNull(_cursorIndexOfArtist)) {
              _tmpArtist = null;
            } else {
              _tmpArtist = _cursor.getString(_cursorIndexOfArtist);
            }
            final String _tmpArtistId;
            if (_cursor.isNull(_cursorIndexOfArtistId)) {
              _tmpArtistId = null;
            } else {
              _tmpArtistId = _cursor.getString(_cursorIndexOfArtistId);
            }
            final int _tmpYear;
            _tmpYear = _cursor.getInt(_cursorIndexOfYear);
            final String _tmpCoverArtId;
            if (_cursor.isNull(_cursorIndexOfCoverArtId)) {
              _tmpCoverArtId = null;
            } else {
              _tmpCoverArtId = _cursor.getString(_cursorIndexOfCoverArtId);
            }
            final Integer _tmpSongCount;
            if (_cursor.isNull(_cursorIndexOfSongCount)) {
              _tmpSongCount = null;
            } else {
              _tmpSongCount = _cursor.getInt(_cursorIndexOfSongCount);
            }
            final Integer _tmpDuration;
            if (_cursor.isNull(_cursorIndexOfDuration)) {
              _tmpDuration = null;
            } else {
              _tmpDuration = _cursor.getInt(_cursorIndexOfDuration);
            }
            final long _tmpCachedAt;
            _tmpCachedAt = _cursor.getLong(_cursorIndexOfCachedAt);
            _result = new CachedAlbumEntity(_tmpAlbumId,_tmpName,_tmpArtist,_tmpArtistId,_tmpYear,_tmpCoverArtId,_tmpSongCount,_tmpDuration,_tmpCachedAt);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object albumTracks(final String albumId,
      final Continuation<? super List<CachedAlbumTrackEntity>> $completion) {
    final String _sql = "SELECT * FROM cached_album_track WHERE album_id = ? ORDER BY position";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, albumId);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<CachedAlbumTrackEntity>>() {
      @Override
      @NonNull
      public List<CachedAlbumTrackEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfAlbumId = CursorUtil.getColumnIndexOrThrow(_cursor, "album_id");
          final int _cursorIndexOfTrackId = CursorUtil.getColumnIndexOrThrow(_cursor, "track_id");
          final int _cursorIndexOfPosition = CursorUtil.getColumnIndexOrThrow(_cursor, "position");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfArtist = CursorUtil.getColumnIndexOrThrow(_cursor, "artist");
          final int _cursorIndexOfAlbum = CursorUtil.getColumnIndexOrThrow(_cursor, "album");
          final int _cursorIndexOfCoverArtId = CursorUtil.getColumnIndexOrThrow(_cursor, "cover_art_id");
          final int _cursorIndexOfDuration = CursorUtil.getColumnIndexOrThrow(_cursor, "duration");
          final int _cursorIndexOfTrack = CursorUtil.getColumnIndexOrThrow(_cursor, "track");
          final int _cursorIndexOfDisc = CursorUtil.getColumnIndexOrThrow(_cursor, "disc");
          final List<CachedAlbumTrackEntity> _result = new ArrayList<CachedAlbumTrackEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final CachedAlbumTrackEntity _item;
            final String _tmpAlbumId;
            _tmpAlbumId = _cursor.getString(_cursorIndexOfAlbumId);
            final String _tmpTrackId;
            _tmpTrackId = _cursor.getString(_cursorIndexOfTrackId);
            final int _tmpPosition;
            _tmpPosition = _cursor.getInt(_cursorIndexOfPosition);
            final String _tmpTitle;
            if (_cursor.isNull(_cursorIndexOfTitle)) {
              _tmpTitle = null;
            } else {
              _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            }
            final String _tmpArtist;
            if (_cursor.isNull(_cursorIndexOfArtist)) {
              _tmpArtist = null;
            } else {
              _tmpArtist = _cursor.getString(_cursorIndexOfArtist);
            }
            final String _tmpAlbum;
            if (_cursor.isNull(_cursorIndexOfAlbum)) {
              _tmpAlbum = null;
            } else {
              _tmpAlbum = _cursor.getString(_cursorIndexOfAlbum);
            }
            final String _tmpCoverArtId;
            if (_cursor.isNull(_cursorIndexOfCoverArtId)) {
              _tmpCoverArtId = null;
            } else {
              _tmpCoverArtId = _cursor.getString(_cursorIndexOfCoverArtId);
            }
            final Integer _tmpDuration;
            if (_cursor.isNull(_cursorIndexOfDuration)) {
              _tmpDuration = null;
            } else {
              _tmpDuration = _cursor.getInt(_cursorIndexOfDuration);
            }
            final Integer _tmpTrack;
            if (_cursor.isNull(_cursorIndexOfTrack)) {
              _tmpTrack = null;
            } else {
              _tmpTrack = _cursor.getInt(_cursorIndexOfTrack);
            }
            final Integer _tmpDisc;
            if (_cursor.isNull(_cursorIndexOfDisc)) {
              _tmpDisc = null;
            } else {
              _tmpDisc = _cursor.getInt(_cursorIndexOfDisc);
            }
            _item = new CachedAlbumTrackEntity(_tmpAlbumId,_tmpTrackId,_tmpPosition,_tmpTitle,_tmpArtist,_tmpAlbum,_tmpCoverArtId,_tmpDuration,_tmpTrack,_tmpDisc);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @NonNull
  public static List<Class<?>> getRequiredConverters() {
    return Collections.emptyList();
  }
}
