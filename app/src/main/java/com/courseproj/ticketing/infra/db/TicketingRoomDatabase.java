package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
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
import com.courseproj.ticketing.infra.db.entity.RuntimeStateEntity;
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
      AuditLogEntity.class,
      RuntimeStateEntity.class
    },
    version = 4,
    exportSchema = false)
public abstract class TicketingRoomDatabase extends RoomDatabase {
  /** Default on-device SQLite database filename. */
  public static final String DEFAULT_DB_NAME = "ticketing_system.db";

  /** Non-destructive v1 -> v2 migration adding and backfilling {@code orders.refunded_amount}. */
  public static final Migration MIGRATION_1_2 =
      new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
          db.execSQL("ALTER TABLE `orders` ADD COLUMN `refunded_amount` TEXT");
          db.execSQL(
              "UPDATE `orders` SET `refunded_amount` = `amount` "
                  + "WHERE `status` = 'REFUNDED' AND `refunded_amount` IS NULL");
        }
      };

  /**
   * Non-destructive v2 -> v3 migration adding {@code tickets.refunded_amount} and backfilling from
   * the originating order so partial voluntary refund fees remain intact.
   */
  public static final Migration MIGRATION_2_3 =
      new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
          db.execSQL("ALTER TABLE `tickets` ADD COLUMN `refunded_amount` TEXT");
          db.execSQL(
              "UPDATE `tickets` SET `refunded_amount` = COALESCE("
                  + "(SELECT o.`refunded_amount` FROM `orders` o "
                  + "WHERE o.`order_id` = `tickets`.`order_id`), "
                  + "`tickets`.`paid_amount`) "
                  + "WHERE `status` IN ('REFUNDED', 'WAITLIST_REFUNDED')");
        }
      };

  /**
   * Non-destructive v3 -> v4 migration creating {@code runtime_state} and marking existing
   * completed databases with {@code demo_seed_complete = 'true'} so upgrade never wipes data.
   */
  public static final Migration MIGRATION_3_4 =
      new Migration(3, 4) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
          db.execSQL(
              "CREATE TABLE IF NOT EXISTS `runtime_state` ("
                  + "`state_key` TEXT NOT NULL, `state_value` TEXT NOT NULL, "
                  + "PRIMARY KEY(`state_key`))");
          db.execSQL(
              "INSERT OR IGNORE INTO `runtime_state` (`state_key`, `state_value`) "
                  + "SELECT 'demo_seed_complete', 'true' "
                  + "WHERE (SELECT COUNT(*) FROM `users` "
                  + "WHERE `username` IN ('admin', 'org', 'buyer', 'buyer2', 'scanner')) = 5 "
                  + "AND (EXISTS (SELECT 1 FROM `orders`) "
                  + "OR EXISTS (SELECT 1 FROM `events` "
                  + "WHERE `status` IN ('PUBLISHED', 'FINISHED', 'CANCELED')))");
        }
      };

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
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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
