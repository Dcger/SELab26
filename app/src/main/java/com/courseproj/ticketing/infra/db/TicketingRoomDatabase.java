package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import com.courseproj.ticketing.infra.db.dao.AuditLogDao;
import com.courseproj.ticketing.infra.db.dao.CommentDao;
import com.courseproj.ticketing.infra.db.dao.EventDao;
import com.courseproj.ticketing.infra.db.dao.OrderDao;
import com.courseproj.ticketing.infra.db.dao.SettlementDao;
import com.courseproj.ticketing.infra.db.dao.TicketDao;
import com.courseproj.ticketing.infra.db.dao.UserDao;
import com.courseproj.ticketing.infra.db.dao.WaitlistDao;
import com.courseproj.ticketing.infra.db.entity.AuditLogEntity;
import com.courseproj.ticketing.infra.db.entity.CommentEntity;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.PlatformRuleEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;

/**
 * Room SQLite database definition hosting the four core interconnected data sections (users,
 * events, orders/waitlists, tickets) and platform governance tables (REQ-015 / REQ-016).
 */
@Database(
    entities = {
      UserEntity.class,
      EventEntity.class,
      OrderEntity.class,
      TicketEntity.class,
      WaitlistEntryEntity.class,
      CommentEntity.class,
      PlatformRuleEntity.class,
      EventSettlementEntity.class,
      AuditLogEntity.class
    },
    version = 2,
    exportSchema = false)
public abstract class TicketingRoomDatabase extends RoomDatabase {
  /** Default on-device SQLite database filename. */
  public static final String DEFAULT_DB_NAME = "ticketing_system.db";

  public abstract UserDao userDao();

  public abstract EventDao eventDao();

  public abstract OrderDao orderDao();

  public abstract TicketDao ticketDao();

  public abstract WaitlistDao waitlistDao();

  public abstract CommentDao commentDao();

  public abstract SettlementDao settlementDao();

  public abstract AuditLogDao auditLogDao();

  /**
   * Builds a persistent file-backed Room SQLite database instance.
   *
   * @param context Android application context
   * @param databaseName non-blank database file name
   * @return initialized TicketingRoomDatabase
   */
  public static TicketingRoomDatabase createPersistent(Context context, String databaseName) {
    Context appContext = requireNonNull(context, "context").getApplicationContext();
    String cleanName = requireNonBlank(databaseName, "databaseName");
    return Room.databaseBuilder(appContext, TicketingRoomDatabase.class, cleanName)
        .fallbackToDestructiveMigration()
        .allowMainThreadQueries()
        .build();
  }

  /**
   * Builds an in-memory Room SQLite database instance for Android instrumented tests.
   *
   * @param context Android context
   * @return in-memory TicketingRoomDatabase
   */
  public static TicketingRoomDatabase createInMemory(Context context) {
    Context appContext = requireNonNull(context, "context");
    return Room.inMemoryDatabaseBuilder(appContext, TicketingRoomDatabase.class)
        .allowMainThreadQueries()
        .build();
  }
}
