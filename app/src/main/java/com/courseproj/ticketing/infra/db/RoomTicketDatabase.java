package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.infra.db.DaoCoreRepositories.withLock;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.infra.db.dao.AuditLogDao;
import com.courseproj.ticketing.infra.db.dao.CommentDao;
import com.courseproj.ticketing.infra.db.dao.EventDao;
import com.courseproj.ticketing.infra.db.dao.OrderDao;
import com.courseproj.ticketing.infra.db.dao.SettlementDao;
import com.courseproj.ticketing.infra.db.dao.TicketDao;
import com.courseproj.ticketing.infra.db.dao.UserDao;
import com.courseproj.ticketing.infra.db.dao.WaitlistDao;
import com.courseproj.ticketing.infra.db.entity.RuntimeStateEntity;
import com.courseproj.ticketing.repository.AuditLogRepository;
import com.courseproj.ticketing.repository.CommentRepository;
import com.courseproj.ticketing.repository.EventRepository;
import com.courseproj.ticketing.repository.OrderRepository;
import com.courseproj.ticketing.repository.SettlementRepository;
import com.courseproj.ticketing.repository.TicketRepository;
import com.courseproj.ticketing.repository.TransactionManager;
import com.courseproj.ticketing.repository.UserRepository;
import com.courseproj.ticketing.repository.WaitlistRepository;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Room SQLite implementation of {@link TicketDatabase} coordinating a fair {@link ReentrantLock}
 * and SQLite transactions across all shared DAO-backed domain repositories.
 */
public final class RoomTicketDatabase implements TicketDatabase {
  /** Package-private bundle of Room DAOs allowing deterministic adapter testing. */
  record DaoBundle(
      UserDao userDao,
      EventDao eventDao,
      OrderDao orderDao,
      TicketDao ticketDao,
      WaitlistDao waitlistDao,
      CommentDao commentDao,
      SettlementDao settlementDao,
      AuditLogDao auditLogDao) {
    DaoBundle {
      requireNonNull(userDao, "userDao");
      requireNonNull(eventDao, "eventDao");
      requireNonNull(orderDao, "orderDao");
      requireNonNull(ticketDao, "ticketDao");
      requireNonNull(waitlistDao, "waitlistDao");
      requireNonNull(commentDao, "commentDao");
      requireNonNull(settlementDao, "settlementDao");
      requireNonNull(auditLogDao, "auditLogDao");
    }
  }

  private final ReentrantLock lock = new ReentrantLock(true);
  private final TransactionManager txManager;
  private final SettlementDao settlementDao;
  private final UserRepository users;
  private final EventRepository events;
  private final OrderRepository orders;
  private final TicketRepository tickets;
  private final WaitlistRepository waitlists;
  private final CommentRepository comments;
  private final SettlementRepository settlements;
  private final AuditLogRepository auditLogs;

  RoomTicketDatabase(DaoBundle daos, Consumer<Runnable> roomTxRunner, Clock clock) {
    requireNonNull(daos, "daos");
    requireNonNull(roomTxRunner, "roomTxRunner");
    requireNonNull(clock, "clock");
    this.txManager =
        new TransactionManager() {
          @Override
          public <T> T executeInTransaction(Supplier<T> action) {
            requireNonNull(action, "action");
            return withLock(
                lock,
                () -> {
                  AtomicReference<T> holder = new AtomicReference<>();
                  roomTxRunner.accept(() -> holder.set(action.get()));
                  return holder.get();
                });
          }

          @Override
          public void runInTransaction(Runnable action) {
            requireNonNull(action, "action");
            withLock(
                lock,
                () -> {
                  roomTxRunner.accept(action);
                  return null;
                });
          }
        };
    this.settlementDao = daos.settlementDao();
    this.users = new DaoCoreRepositories.DaoUserRepository(lock, txManager, daos.userDao());
    this.events =
        new DaoCoreRepositories.DaoEventRepository(
            lock, txManager, daos.userDao(), daos.eventDao(), daos.settlementDao(), clock);
    this.orders =
        new DaoCoreRepositories.DaoOrderRepository(
            lock, txManager, daos.userDao(), daos.eventDao(), daos.orderDao(), daos.ticketDao());
    this.tickets =
        new DaoCoreRepositories.DaoTicketRepository(
            lock, txManager, daos.userDao(), daos.eventDao(), daos.orderDao(), daos.ticketDao());
    this.waitlists =
        new DaoGovernanceRepositories.DaoWaitlistRepository(
            lock, txManager, daos.userDao(), daos.eventDao(), daos.orderDao(), daos.waitlistDao());
    this.comments =
        new DaoGovernanceRepositories.DaoCommentRepository(
            lock, txManager, daos.userDao(), daos.eventDao(), daos.commentDao());
    this.settlements =
        new DaoGovernanceRepositories.DaoSettlementRepository(
            lock, txManager, daos.userDao(), daos.eventDao(), daos.settlementDao());
    this.auditLogs =
        new DaoGovernanceRepositories.DaoAuditLogRepository(lock, txManager, daos.auditLogDao());
  }

  /**
   * Wraps an Android {@link TicketingRoomDatabase} using the system default clock.
   *
   * @param roomDb Room database instance
   * @return Room-backed TicketDatabase
   */
  public static RoomTicketDatabase from(TicketingRoomDatabase roomDb) {
    return from(roomDb, Clock.systemDefaultZone());
  }

  /**
   * Wraps an Android {@link TicketingRoomDatabase} using a supplied clock.
   *
   * @param roomDb Room database instance
   * @param clock reference clock for upcoming-sale filtering
   * @return Room-backed TicketDatabase
   */
  public static RoomTicketDatabase from(TicketingRoomDatabase roomDb, Clock clock) {
    TicketingRoomDatabase db = requireNonNull(roomDb, "roomDb");
    DaoBundle bundle =
        new DaoBundle(
            db.userDao(),
            db.eventDao(),
            db.orderDao(),
            db.ticketDao(),
            db.waitlistDao(),
            db.commentDao(),
            db.settlementDao(),
            db.auditLogDao());
    return new RoomTicketDatabase(bundle, db::runInTransaction, clock);
  }

  @Override
  public TransactionManager transactionManager() {
    return txManager;
  }

  @Override
  public UserRepository userRepository() {
    return users;
  }

  @Override
  public EventRepository eventRepository() {
    return events;
  }

  @Override
  public OrderRepository orderRepository() {
    return orders;
  }

  @Override
  public TicketRepository ticketRepository() {
    return tickets;
  }

  @Override
  public WaitlistRepository waitlistRepository() {
    return waitlists;
  }

  @Override
  public CommentRepository commentRepository() {
    return comments;
  }

  @Override
  public SettlementRepository settlementRepository() {
    return settlements;
  }

  @Override
  public AuditLogRepository auditLogRepository() {
    return auditLogs;
  }

  @Override
  public Optional<String> findRuntimeValue(String key) {
    String cleanKey = requireNonBlank(key, "key");
    return withLock(lock, () -> Optional.ofNullable(settlementDao.findRuntimeValue(cleanKey)));
  }

  @Override
  public void putRuntimeValue(String key, String value) {
    String cleanKey = requireNonBlank(key, "key");
    String checkedValue = requireNonNull(value, "value");
    txManager.runInTransaction(
        () -> settlementDao.upsertRuntimeState(new RuntimeStateEntity(cleanKey, checkedValue)));
  }
}
