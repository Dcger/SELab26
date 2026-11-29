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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java transactional {@link TicketDatabase} backed by immutable {@code *Entity} snapshot maps
 * with automatic ACID rollback on uncaught exceptions, delegating all repository logic to
 * {@link RoomTicketDatabase} via in-memory DAO implementations.
 */
public final class InMemoryTicketDatabase implements TicketDatabase {
  private record TableSnapshot(
      Map<String, UserEntity> users,
      Map<String, EventEntity> events,
      Map<String, OrderEntity> orders,
      Map<String, TicketEntity> tickets,
      Map<String, WaitlistEntryEntity> waitlists,
      Map<String, CommentEntity> comments,
      Map<String, EventSettlementEntity> settlements,
      Map<String, AuditLogEntity> auditLogs) {}

  private Map<String, UserEntity> userRows = new LinkedHashMap<>();
  private Map<String, EventEntity> eventRows = new LinkedHashMap<>();
  private Map<String, OrderEntity> orderRows = new LinkedHashMap<>();
  private Map<String, TicketEntity> ticketRows = new LinkedHashMap<>();
  private Map<String, WaitlistEntryEntity> waitlistRows = new LinkedHashMap<>();
  private Map<String, CommentEntity> commentRows = new LinkedHashMap<>();
  private PlatformRuleEntity activeRuleRow;
  private Map<String, EventSettlementEntity> settlementRows = new LinkedHashMap<>();
  private Map<String, AuditLogEntity> auditLogRows = new LinkedHashMap<>();

  private int txDepth;
  private boolean txRollbackOnly;
  private TableSnapshot rootSnapshot;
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
            new MemoryUserDao(),
            new MemoryEventDao(),
            new MemoryOrderDao(),
            new MemoryTicketDao(),
            new MemoryWaitlistDao(),
            new MemoryCommentDao(),
            new MemorySettlementDao(),
            new MemoryAuditLogDao());
    this.delegate = new RoomTicketDatabase(bundle, this::runWithRollback, clock);
  }

  private void runWithRollback(Runnable action) {
    if (txDepth == 0) {
      rootSnapshot =
          new TableSnapshot(
              new LinkedHashMap<>(userRows),
              new LinkedHashMap<>(eventRows),
              new LinkedHashMap<>(orderRows),
              new LinkedHashMap<>(ticketRows),
              new LinkedHashMap<>(waitlistRows),
              new LinkedHashMap<>(commentRows),
              new LinkedHashMap<>(settlementRows),
              new LinkedHashMap<>(auditLogRows));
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
    userRows = rootSnapshot.users();
    eventRows = rootSnapshot.events();
    orderRows = rootSnapshot.orders();
    ticketRows = rootSnapshot.tickets();
    waitlistRows = rootSnapshot.waitlists();
    commentRows = rootSnapshot.comments();
    settlementRows = rootSnapshot.settlements();
    auditLogRows = rootSnapshot.auditLogs();
    activeRuleRow = rootRuleSnapshot;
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

  private final class MemoryUserDao implements UserDao {
    @Override
    public void insert(UserEntity entity) {
      userRows.put(entity.getUserId(), entity);
    }

    @Override
    public void update(UserEntity entity) {
      userRows.put(entity.getUserId(), entity);
    }

    @Override
    public UserEntity findById(String userId) {
      return userRows.get(userId);
    }

    @Override
    public UserEntity findByUsername(String username) {
      for (UserEntity row : userRows.values()) {
        if (row.getAccount().getUsername().equals(username)) {
          return row;
        }
      }
      return null;
    }
  }

  private final class MemoryEventDao implements EventDao {
    @Override
    public void insert(EventEntity entity) {
      eventRows.put(entity.getEventId(), entity);
    }

    @Override
    public void update(EventEntity entity) {
      eventRows.put(entity.getEventId(), entity);
    }

    @Override
    public EventEntity findById(String eventId) {
      return eventRows.get(eventId);
    }

    @Override
    public List<EventEntity> findByOrganizerId(String organizerId) {
      List<EventEntity> list = new ArrayList<>();
      for (EventEntity row : eventRows.values()) {
        if (row.getOrganizerId().equals(organizerId)) {
          list.add(row);
        }
      }
      list.sort(Comparator.comparing(EventEntity::getEventId));
      return list;
    }

    @Override
    public List<EventEntity> findByStatus(String status) {
      List<EventEntity> list = new ArrayList<>();
      for (EventEntity row : eventRows.values()) {
        if (row.getSchedule().getStatus().equals(status)) {
          list.add(row);
        }
      }
      list.sort(
          Comparator.comparing(
                  (EventEntity row) -> row.getSchedule().getEventTime(),
                  Comparator.nullsLast(Comparator.naturalOrder()))
              .thenComparing(EventEntity::getEventId));
      return list;
    }
  }

  private final class MemoryOrderDao implements OrderDao {
    @Override
    public void insert(OrderEntity entity) {
      orderRows.put(entity.getOrderId(), entity);
    }

    @Override
    public void update(OrderEntity entity) {
      orderRows.put(entity.getOrderId(), entity);
    }

    @Override
    public OrderEntity findById(String orderId) {
      return orderRows.get(orderId);
    }

    @Override
    public OrderEntity findByTransactionId(String transactionId) {
      for (OrderEntity row : orderRows.values()) {
        if (transactionId.equals(row.getPayment().getTransactionId())) {
          return row;
        }
      }
      return null;
    }

    @Override
    public OrderEntity findByUserEventAndStatus(
        String userId, String eventId, String pendingStatus) {
      for (OrderEntity row : orderRows.values()) {
        if (row.getUserId().equals(userId)
            && row.getEventId().equals(eventId)
            && row.getPayment().getStatus().equals(pendingStatus)) {
          return row;
        }
      }
      return null;
    }

    @Override
    public List<OrderEntity> findByEventAndStatus(String eventId, String status) {
      List<OrderEntity> list = new ArrayList<>();
      for (OrderEntity row : orderRows.values()) {
        if (row.getEventId().equals(eventId) && row.getPayment().getStatus().equals(status)) {
          list.add(row);
        }
      }
      list.sort(
          Comparator.comparing((OrderEntity row) -> row.getPayment().getCreatedAt())
              .thenComparing(OrderEntity::getOrderId));
      return list;
    }

    @Override
    public List<OrderEntity> findAllByStatus(String pendingStatus) {
      List<OrderEntity> list = new ArrayList<>();
      for (OrderEntity row : orderRows.values()) {
        if (row.getPayment().getStatus().equals(pendingStatus)) {
          list.add(row);
        }
      }
      list.sort(
          Comparator.comparing((OrderEntity row) -> row.getPayment().getExpiresAt())
              .thenComparing(OrderEntity::getOrderId));
      return list;
    }
  }

  private final class MemoryTicketDao implements TicketDao {
    @Override
    public void insert(TicketEntity entity) {
      ticketRows.put(entity.getTicketId(), entity);
    }

    @Override
    public void update(TicketEntity entity) {
      ticketRows.put(entity.getTicketId(), entity);
    }

    @Override
    public TicketEntity findById(String ticketId) {
      return ticketRows.get(ticketId);
    }

    @Override
    public TicketEntity findByOrderId(String orderId) {
      for (TicketEntity row : ticketRows.values()) {
        if (row.getOrderId().equals(orderId)) {
          return row;
        }
      }
      return null;
    }

    @Override
    public TicketEntity findByQrCode(String qrCode) {
      for (TicketEntity row : ticketRows.values()) {
        if (qrCode.equals(row.getCredential().getQrCode())) {
          return row;
        }
      }
      return null;
    }

    @Override
    public List<TicketEntity> findByUserId(String userId) {
      List<TicketEntity> list = new ArrayList<>();
      for (TicketEntity row : ticketRows.values()) {
        if (row.getUserId().equals(userId)) {
          list.add(row);
        }
      }
      list.sort(
          Comparator.comparing((TicketEntity row) -> row.getCredential().getPurchaseTime())
              .thenComparing(TicketEntity::getTicketId));
      return list;
    }

    @Override
    public List<TicketEntity> findByEventId(String eventId) {
      List<TicketEntity> list = new ArrayList<>();
      for (TicketEntity row : ticketRows.values()) {
        if (row.getEventId().equals(eventId)) {
          list.add(row);
        }
      }
      list.sort(
          Comparator.comparing((TicketEntity row) -> row.getCredential().getPurchaseTime())
              .thenComparing(TicketEntity::getTicketId));
      return list;
    }
  }

  private final class MemoryWaitlistDao implements WaitlistDao {
    @Override
    public void insert(WaitlistEntryEntity entity) {
      waitlistRows.put(entity.getWaitlistId(), entity);
    }

    @Override
    public void update(WaitlistEntryEntity entity) {
      waitlistRows.put(entity.getWaitlistId(), entity);
    }

    @Override
    public WaitlistEntryEntity findById(String waitlistId) {
      return waitlistRows.get(waitlistId);
    }

    @Override
    public WaitlistEntryEntity findByOrderId(String orderId) {
      for (WaitlistEntryEntity row : waitlistRows.values()) {
        if (row.getOrderId().equals(orderId)) {
          return row;
        }
      }
      return null;
    }

    @Override
    public WaitlistEntryEntity findActiveByUserAndEvent(
        String userId, String eventId, String waitingStatus) {
      for (WaitlistEntryEntity row : waitlistRows.values()) {
        if (row.getUserId().equals(userId)
            && row.getEventId().equals(eventId)
            && row.getStatus().equals(waitingStatus)) {
          return row;
        }
      }
      return null;
    }

    @Override
    public List<WaitlistEntryEntity> findActiveByEventOrdered(
        String eventId, String waitingStatus) {
      List<WaitlistEntryEntity> list = new ArrayList<>();
      for (WaitlistEntryEntity row : waitlistRows.values()) {
        if (row.getEventId().equals(eventId) && row.getStatus().equals(waitingStatus)) {
          list.add(row);
        }
      }
      list.sort(Comparator.comparingInt(WaitlistEntryEntity::getQueueNumber));
      return list;
    }

    @Override
    public List<WaitlistEntryEntity> findAllByEventId(String eventId) {
      List<WaitlistEntryEntity> list = new ArrayList<>();
      for (WaitlistEntryEntity row : waitlistRows.values()) {
        if (row.getEventId().equals(eventId)) {
          list.add(row);
        }
      }
      list.sort(Comparator.comparingInt(WaitlistEntryEntity::getQueueNumber));
      return list;
    }
  }

  private final class MemoryCommentDao implements CommentDao {
    @Override
    public void insert(CommentEntity entity) {
      commentRows.put(entity.getCommentId(), entity);
    }

    @Override
    public CommentEntity findById(String commentId) {
      return commentRows.get(commentId);
    }

    @Override
    public List<CommentEntity> findByEventId(String eventId) {
      List<CommentEntity> list = new ArrayList<>();
      for (CommentEntity row : commentRows.values()) {
        if (row.getEventId().equals(eventId)) {
          list.add(row);
        }
      }
      list.sort(
          Comparator.comparing(CommentEntity::getCreatedAt)
              .thenComparing(CommentEntity::getCommentId));
      return list;
    }
  }

  private final class MemorySettlementDao implements SettlementDao {
    @Override
    public void upsertRule(PlatformRuleEntity entity) {
      activeRuleRow = entity;
    }

    @Override
    public PlatformRuleEntity findRuleBySlot(String slotId) {
      return activeRuleRow != null && activeRuleRow.getSlotId().equals(slotId)
          ? activeRuleRow
          : null;
    }

    @Override
    public void insertSettlement(EventSettlementEntity entity) {
      settlementRows.put(entity.getSettlementId(), entity);
    }

    @Override
    public EventSettlementEntity findSettlementById(String settlementId) {
      return settlementRows.get(settlementId);
    }

    @Override
    public EventSettlementEntity findSettlementByEventId(String eventId) {
      for (EventSettlementEntity row : settlementRows.values()) {
        if (row.getEventId().equals(eventId)) {
          return row;
        }
      }
      return null;
    }
  }

  private final class MemoryAuditLogDao implements AuditLogDao {
    @Override
    public void insert(AuditLogEntity entity) {
      auditLogRows.put(entity.getLogId(), entity);
    }

    @Override
    public AuditLogEntity findById(String logId) {
      return auditLogRows.get(logId);
    }

    @Override
    public List<AuditLogEntity> findAllDesc() {
      List<AuditLogEntity> list = new ArrayList<>(auditLogRows.values());
      list.sort(
          Comparator.comparing(AuditLogEntity::getTimestamp)
              .reversed()
              .thenComparing(Comparator.comparing(AuditLogEntity::getLogId).reversed()));
      return list;
    }
  }
}
