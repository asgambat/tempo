package com.cappielloantonio.tempo.wear.db;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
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
public final class QueueDao_Impl extends QueueDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<QueueItemEntity> __insertionAdapterOfQueueItemEntity;

  private final SharedSQLiteStatement __preparedStmtOfClear;

  public QueueDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfQueueItemEntity = new EntityInsertionAdapter<QueueItemEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR ABORT INTO `queue_item` (`id`,`position`,`media_id`,`title`,`artist`,`album`,`cover_art_id`,`duration_ms`,`local_path`,`local_artwork_path`) VALUES (nullif(?, 0),?,?,?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final QueueItemEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindLong(2, entity.getPosition());
        statement.bindString(3, entity.getMediaId());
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
        statement.bindLong(8, entity.getDurationMs());
        if (entity.getLocalPath() == null) {
          statement.bindNull(9);
        } else {
          statement.bindString(9, entity.getLocalPath());
        }
        if (entity.getLocalArtworkPath() == null) {
          statement.bindNull(10);
        } else {
          statement.bindString(10, entity.getLocalArtworkPath());
        }
      }
    };
    this.__preparedStmtOfClear = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM queue_item";
        return _query;
      }
    };
  }

  @Override
  public Object insertAll(final List<QueueItemEntity> items,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfQueueItemEntity.insert(items);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object replace(final List<QueueItemEntity> items,
      final Continuation<? super Unit> $completion) {
    return RoomDatabaseKt.withTransaction(__db, (__cont) -> QueueDao_Impl.super.replace(items, __cont), $completion);
  }

  @Override
  public Object clear(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClear.acquire();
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
          __preparedStmtOfClear.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object items(final Continuation<? super List<QueueItemEntity>> $completion) {
    final String _sql = "SELECT * FROM queue_item ORDER BY position";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<QueueItemEntity>>() {
      @Override
      @NonNull
      public List<QueueItemEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfPosition = CursorUtil.getColumnIndexOrThrow(_cursor, "position");
          final int _cursorIndexOfMediaId = CursorUtil.getColumnIndexOrThrow(_cursor, "media_id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfArtist = CursorUtil.getColumnIndexOrThrow(_cursor, "artist");
          final int _cursorIndexOfAlbum = CursorUtil.getColumnIndexOrThrow(_cursor, "album");
          final int _cursorIndexOfCoverArtId = CursorUtil.getColumnIndexOrThrow(_cursor, "cover_art_id");
          final int _cursorIndexOfDurationMs = CursorUtil.getColumnIndexOrThrow(_cursor, "duration_ms");
          final int _cursorIndexOfLocalPath = CursorUtil.getColumnIndexOrThrow(_cursor, "local_path");
          final int _cursorIndexOfLocalArtworkPath = CursorUtil.getColumnIndexOrThrow(_cursor, "local_artwork_path");
          final List<QueueItemEntity> _result = new ArrayList<QueueItemEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final QueueItemEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final int _tmpPosition;
            _tmpPosition = _cursor.getInt(_cursorIndexOfPosition);
            final String _tmpMediaId;
            _tmpMediaId = _cursor.getString(_cursorIndexOfMediaId);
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
            final long _tmpDurationMs;
            _tmpDurationMs = _cursor.getLong(_cursorIndexOfDurationMs);
            final String _tmpLocalPath;
            if (_cursor.isNull(_cursorIndexOfLocalPath)) {
              _tmpLocalPath = null;
            } else {
              _tmpLocalPath = _cursor.getString(_cursorIndexOfLocalPath);
            }
            final String _tmpLocalArtworkPath;
            if (_cursor.isNull(_cursorIndexOfLocalArtworkPath)) {
              _tmpLocalArtworkPath = null;
            } else {
              _tmpLocalArtworkPath = _cursor.getString(_cursorIndexOfLocalArtworkPath);
            }
            _item = new QueueItemEntity(_tmpId,_tmpPosition,_tmpMediaId,_tmpTitle,_tmpArtist,_tmpAlbum,_tmpCoverArtId,_tmpDurationMs,_tmpLocalPath,_tmpLocalArtworkPath);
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
