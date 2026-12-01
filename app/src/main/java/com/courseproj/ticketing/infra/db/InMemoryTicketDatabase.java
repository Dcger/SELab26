package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.RuleViolationException;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Pure-Java transactional {@link TicketDatabase} backed by private {@code *Entity} snapshot maps
 * with automatic ACID rollback on uncaught exceptions, delegating all repository logic to
 * {@link RoomTicketDatabase} via in-memory DAO implementations.
 */
public final class InMemoryTicketDatabase implements TicketDatabase {

  private static class MemoryTable<E> {
    private final Function<E, String> key;
    private Map<String, E> rows = new LinkedHashMap<>();

    MemoryTable(Function<E, String> key) {
      this.key = key;
    }

    public void insert(E row) {
      rows.put(key.apply(row), row);
    }

    public void update(E row) {
      insert(row);
    }

    public E findById(String id) {
      return rows.get(id);
    }

    E first(Predicate<E> predicate) {
      return rows.values().stream().filter(predicate).findFirst().orElse(null);
    }

    List<E> ordered(Predicate<E> predicate, Comparator<E> order) {
      return rows.values().stream().filter(predicate).sorted(order).collect(Collectors.toList());
    }

    Runnable rollbackPoint() {
      Map<String, E> saved = new LinkedHashMap<>(rows);
      return () -> rows = saved;
    }

    void clear() {
      rows.clear();
    }
  }

  private int txDepth;
  private boolean txRollbackOnly;
  private final MemoryUserDao users = new MemoryUserDao();
  private final MemoryEventDao events = new MemoryEventDao();
  private final MemoryOrderDao orders = new MemoryOrderDao();
  private final MemoryTicketDao tickets = new MemoryTicketDao();
  private final MemoryWaitlistDao waitlists = new MemoryWaitlistDao();
  private final MemoryCommentDao comments = new MemoryCommentDao();
  private final MemorySettlementDao settlements = new MemorySettlementDao();
  private final MemoryAuditLogDao auditLogs = new MemoryAuditLogDao();
  private final MemoryTable<RuntimeStateEntity> runtimeStates =
      new MemoryTable<>(row -> row.stateKey);
  private List<Runnable> rootSnapshot;
  private PlatformRuleEntity activeRuleRow;
  private PlatformRuleEntity rootRuleSnapshot;

  private final RoomTicketDatabase delegate;

  /** Constructs an empty transactional in-memory database using the system default clock. */
  public InMemoryTicketDatabase() {
    this(Clock.systemDefaultZone());
  }

  /**
   * Constructs an empty transactional in-memory database using a supplied clock.
   *
   * @param clock reference clock for upcoming-sale filtering
   */
  public InMemoryTicketDatabase(Clock clock) {
    requireNonNull(clock, "clock");
    RoomTicketDatabase.DaoBundle bundle =
        new RoomTicketDatabase.DaoBundle(
            users,
            events,
            orders,
            tickets,
            waitlists,
            comments,
            settlements,
            auditLogs);
    this.delegate = new RoomTicketDatabase(bundle, this::runWithRollback, clock);
  }

  private void runWithRollback(Runnable action) {
    if (txDepth == 0) {
      rootSnapshot =
          List.of(
              users.rollbackPoint(),
              events.rollbackPoint(),
              orders.rollbackPoint(),
              tickets.rollbackPoint(),
              waitlists.rollbackPoint(),
              comments.rollbackPoint(),
              settlements.rollbackPoint(),
              auditLogs.rollbackPoint(),
              runtimeStates.rollbackPoint());
      rootRuleSnapshot = activeRuleRow;
      txRollbackOnly = false;
    }
    txDepth++;
    boolean exitedWithException = false;
    try {
      action.run();
    } catch (Throwable err) {
      txRollbackOnly = true;
      exitedWithException = true;
      throw err;
    } finally {
      txDepth--;
      if (txDepth == 0) {
        boolean mustRollback = txRollbackOnly;
        if (mustRollback) {
          restoreRootSnapshot();
        }
        rootSnapshot = null;
        rootRuleSnapshot = null;
        txRollbackOnly = false;
        if (mustRollback && !exitedWithException) {
          throw new RuleViolationException(
              "Transaction rolled back because a nested operation failed");
        }
      }
    }
  }

  private void restoreRootSnapshot() {
    rootSnapshot.forEach(Runnable::run);
    activeRuleRow = rootRuleSnapshot;
  }

  /** Clears all in-memory tables and active rule slot (mirrors Room clearAllTables). */
  public void clearAll() {
    transactionManager()
        .runInTransaction(
            () -> {
              users.clear();
              events.clear();
              orders.clear();
              tickets.clear();
              waitlists.clear();
              comments.clear();
              settlements.clear();
              auditLogs.clear();
              runtimeStates.clear();
              activeRuleRow = null;
            });
  }

  /**
   * Simulates pre-v3 ticket row state (null {@code refundedAmount}) followed by the exact SQL
   * backfill semantics of {@link TicketingRoomDatabase#MIGRATION_2_3} for JVM regression testing.
   */
  public void simulateV2ToV3TicketBackfill() {
    transactionManager()
        .runInTransaction(
            () -> {
              for (TicketEntity ticket :
                  tickets.ordered(r -> true, Comparator.comparing(r -> r.ticketId))) {
                ticket.refundedAmount = null;
                if ("REFUNDED".equals(ticket.status) || "WAITLIST_REFUNDED".equals(ticket.status)) {
                  OrderEntity order = orders.findById(ticket.orderId);
                  ticket.refundedAmount =
                      (order != null && order.refundedAmount != null)
                          ? order.refundedAmount
                          : ticket.paidAmount;
                }
              }
            });
  }

  @Override
  public TransactionManager transactionManager() {
    return delegate.transactionManager();
  }

  @Override
  public UserRepository userRepository() {
    return delegate.userRepository();
  }

  @Override
  public EventRepository eventRepository() {
    return delegate.eventRepository();
  }

  @Override
  public OrderRepository orderRepository() {
    return delegate.orderRepository();
  }

  @Override
  public TicketRepository ticketRepository() {
    return delegate.ticketRepository();
  }

  @Override
  public WaitlistRepository waitlistRepository() {
    return delegate.waitlistRepository();
  }

  @Override
  public CommentRepository commentRepository() {
    return delegate.commentRepository();
  }

  @Override
  public SettlementRepository settlementRepository() {
    return delegate.settlementRepository();
  }

  @Override
  public AuditLogRepository auditLogRepository() {
    return delegate.auditLogRepository();
  }

  @Override
  public Optional<String> findRuntimeValue(String key) {
    return delegate.findRuntimeValue(key);
  }

  @Override
  public void putRuntimeValue(String key, String value) {
    delegate.putRuntimeValue(key, value);
  }

  private final class MemoryUserDao extends MemoryTable<UserEntity>
      implements UserDao {
    MemoryUserDao() {
      super(row -> row.userId);
    }

    @Override
    public UserEntity findByUsername(String username) {
      return first(row -> row.username.equals(username));
    }
  }

  private final class MemoryEventDao extends MemoryTable<EventEntity>
      implements EventDao {
    MemoryEventDao() {
      super(row -> row.eventId);
    }

    @Override
    public List<EventEntity> findByOrganizerId(String organizerId) {
      return ordered(
          row -> row.organizerId.equals(organizerId),
          Comparator.comparing((EventEntity row) -> row.eventId));
    }

    @Override
    public List<EventEntity> findByStatus(String status) {
      return ordered(
          row -> row.status.equals(status),
          Comparator.comparing(
                  (EventEntity row) -> row.eventTime,
                  Comparator.nullsLast(Comparator.naturalOrder()))
              .thenComparing((EventEntity row) -> row.eventId));
    }
  }

  private final class MemoryOrderDao extends MemoryTable<OrderEntity>
      implements OrderDao {
    MemoryOrderDao() {
      super(row -> row.orderId);
    }

    @Override
    public OrderEntity findByTransactionId(String transactionId) {
      return first(row -> transactionId.equals(row.transactionId));
    }

    @Override
    public OrderEntity findByUserEventAndStatus(
        String userId, String eventId, String pendingStatus) {
      return first(row -> row.userId.equals(userId)
            && row.eventId.equals(eventId)
            && row.status.equals(pendingStatus));
    }

    @Override
    public List<OrderEntity> findByEventAndStatus(String eventId, String status) {
      return ordered(
          row -> row.eventId.equals(eventId) && row.status.equals(status),
          Comparator.comparing((OrderEntity row) -> row.createdAt)
              .thenComparing((OrderEntity row) -> row.orderId));
    }

    @Override
    public List<OrderEntity> findAllByStatus(String pendingStatus) {
      return ordered(
          row -> row.status.equals(pendingStatus),
          Comparator.comparing((OrderEntity row) -> row.expiresAt)
              .thenComparing((OrderEntity row) -> row.orderId));
    }

    @Override
    public List<OrderEntity> findByUserAndStatus(String userId, String status) {
      return ordered(
          row -> row.userId.equals(userId) && row.status.equals(status),
          Comparator.comparing((OrderEntity row) -> row.createdAt)
              .thenComparing((OrderEntity row) -> row.orderId));
    }

    @Override
    public List<OrderEntity> findAll() {
      return ordered(
          row -> true,
          Comparator.comparing((OrderEntity row) -> row.createdAt)
              .thenComparing((OrderEntity row) -> row.orderId));
    }
  }

  private final class MemoryTicketDao extends MemoryTable<TicketEntity>
      implements TicketDao {
    MemoryTicketDao() {
      super(row -> row.ticketId);
    }

    @Override
    public TicketEntity findByOrderId(String orderId) {
      return first(row -> row.orderId.equals(orderId));
    }

    @Override
    public TicketEntity findByQrCode(String qrCode) {
      return first(row -> qrCode.equals(row.qrCode));
    }

    @Override
    public List<TicketEntity> findByUserId(String userId) {
      return ordered(
          row -> row.userId.equals(userId),
          Comparator.comparing((TicketEntity row) -> row.purchaseTime)
              .thenComparing((TicketEntity row) -> row.ticketId));
    }

    @Override
    public List<TicketEntity> findByEventId(String eventId) {
      return ordered(
          row -> row.eventId.equals(eventId),
          Comparator.comparing((TicketEntity row) -> row.purchaseTime)
              .thenComparing((TicketEntity row) -> row.ticketId));
    }
  }

  private final class MemoryWaitlistDao extends MemoryTable<WaitlistEntryEntity>
      implements WaitlistDao {
    MemoryWaitlistDao() {
      super(row -> row.waitlistId);
    }

    @Override
    public WaitlistEntryEntity findByOrderId(String orderId) {
      return first(row -> row.orderId.equals(orderId));
    }

    @Override
    public WaitlistEntryEntity findActiveByUserAndEvent(
        String userId, String eventId, String waitingStatus) {
      return first(row -> row.userId.equals(userId)
            && row.eventId.equals(eventId)
            && row.status.equals(waitingStatus));
    }

    @Override
    public List<WaitlistEntryEntity> findActiveByEventOrdered(
        String eventId, String waitingStatus) {
      return ordered(
          row -> row.eventId.equals(eventId) && row.status.equals(waitingStatus),
          Comparator.comparingInt((WaitlistEntryEntity row) -> row.queueNumber));
    }

    @Override
    public List<WaitlistEntryEntity> findAllByEventId(String eventId) {
      return ordered(
          row -> row.eventId.equals(eventId),
          Comparator.comparingInt((WaitlistEntryEntity row) -> row.queueNumber));
    }
  }

  private final class MemoryCommentDao extends MemoryTable<CommentEntity>
      implements CommentDao {
    MemoryCommentDao() {
      super(row -> row.commentId);
    }

    @Override
    public List<CommentEntity> findByEventId(String eventId) {
      return ordered(
          row -> row.eventId.equals(eventId),
          Comparator.comparing((CommentEntity row) -> row.createdAt)
              .thenComparing((CommentEntity row) -> row.commentId));
    }
  }

  private final class MemorySettlementDao extends MemoryTable<EventSettlementEntity>
      implements SettlementDao {
    MemorySettlementDao() {
      super(row -> row.settlementId);
    }

    @Override
    public void upsertRule(PlatformRuleEntity entity) {
      activeRuleRow = entity;
    }

    @Override
    public PlatformRuleEntity findRuleBySlot(String slotId) {
      return activeRuleRow != null && activeRuleRow.slotId.equals(slotId)
          ? activeRuleRow
          : null;
    }

    @Override
    public void insertSettlement(EventSettlementEntity entity) {
      insert(entity);
    }

    @Override
    public EventSettlementEntity findSettlementById(String settlementId) {
      return findById(settlementId);
    }

    @Override
    public EventSettlementEntity findSettlementByEventId(String eventId) {
      return first(row -> row.eventId.equals(eventId));
    }

    @Override
    public void upsertRuntimeState(RuntimeStateEntity entity) {
      runtimeStates.insert(entity);
    }

    @Override
    public String findRuntimeValue(String stateKey) {
      RuntimeStateEntity row = runtimeStates.findById(stateKey);
      return row == null ? null : row.stateValue;
    }
  }

  private final class MemoryAuditLogDao extends MemoryTable<AuditLogEntity>
      implements AuditLogDao {
    MemoryAuditLogDao() {
      super(row -> row.logId);
    }

    @Override
    public List<AuditLogEntity> findAllDesc() {
      return ordered(
          row -> true,
          Comparator.comparing((AuditLogEntity row) -> row.timestamp)
              .reversed()
              .thenComparing(Comparator.comparing((AuditLogEntity row) -> row.logId).reversed()));
    }
  }
}
