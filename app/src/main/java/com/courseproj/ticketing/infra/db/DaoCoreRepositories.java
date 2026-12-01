package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.infra.db.dao.EventDao;
import com.courseproj.ticketing.infra.db.dao.OrderDao;
import com.courseproj.ticketing.infra.db.dao.SettlementDao;
import com.courseproj.ticketing.infra.db.dao.TicketDao;
import com.courseproj.ticketing.infra.db.dao.UserDao;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.PlatformRuleEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.repository.EventRepository;
import com.courseproj.ticketing.repository.OrderRepository;
import com.courseproj.ticketing.repository.TicketRepository;
import com.courseproj.ticketing.repository.TransactionManager;
import com.courseproj.ticketing.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Shared DAO-backed implementations of the four core interconnected domain repositories
 * ({@link UserRepository}, {@link EventRepository}, {@link OrderRepository},
 * {@link TicketRepository}) used by both {@link RoomTicketDatabase} and
 * {@link InMemoryTicketDatabase}.
 */
final class DaoCoreRepositories {
  private DaoCoreRepositories() {
    throw new AssertionError("Utility holder cannot be instantiated");
  }

  static <T> T withLock(ReentrantLock lock, Supplier<T> action) {
    lock.lock();
    try {
      return action.get();
    } finally {
      lock.unlock();
    }
  }

  static <E, D> List<D> mapEntities(List<E> entities, Function<E, D> mapper) {
    List<D> mapped = new ArrayList<>(entities.size());
    for (E entity : entities) {
      mapped.add(mapper.apply(entity));
    }
    return Collections.unmodifiableList(mapped);
  }

  static final class DaoUserRepository implements UserRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final UserDao userDao;

    DaoUserRepository(ReentrantLock lock, TransactionManager txManager, UserDao userDao) {
      this.lock = lock;
      this.txManager = txManager;
      this.userDao = userDao;
    }

    @Override
    public void save(UserAccount account) {
      UserEntity candidate = EntityMappers.toEntity(account);
      txManager.runInTransaction(
          () -> {
            UserEntity existingId = userDao.findById(candidate.userId);
            UserEntity existingName = userDao.findByUsername(candidate.username);
            PersistenceIntegrityValidator.validateUserUpsert(candidate, existingId, existingName);
            if (existingId == null) {
              userDao.insert(candidate);
            } else {
              userDao.update(candidate);
            }
          });
    }

    @Override
    public Optional<UserAccount> findById(String userId) {
      String clean = optionalTrimmed(userId);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock, () -> Optional.ofNullable(userDao.findById(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public Optional<UserAccount> findByUsername(String username) {
      String clean = optionalTrimmed(username);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock,
          () -> Optional.ofNullable(userDao.findByUsername(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public Optional<Organizer> findOrganizerById(String organizerId) {
      return findById(organizerId)
          .filter(Organizer.class::isInstance)
          .map(Organizer.class::cast);
    }

    @Override
    public Optional<Inspector> findInspectorById(String inspectorId) {
      return findById(inspectorId)
          .filter(Inspector.class::isInstance)
          .map(Inspector.class::cast);
    }
  }

  static final class DaoEventRepository implements EventRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final UserDao userDao;
    private final EventDao eventDao;
    private final SettlementDao settlementDao;
    private final Clock clock;

    DaoEventRepository(
        ReentrantLock lock,
        TransactionManager txManager,
        UserDao userDao,
        EventDao eventDao,
        SettlementDao settlementDao,
        Clock clock) {
      this.lock = lock;
      this.txManager = txManager;
      this.userDao = userDao;
      this.eventDao = eventDao;
      this.settlementDao = settlementDao;
      this.clock = clock;
    }

    @Override
    public void save(Event event) {
      EventEntity candidate = EntityMappers.toEntity(event);
      txManager.runInTransaction(
          () -> {
            UserEntity organizer = userDao.findById(candidate.organizerId);
            EventEntity existing = eventDao.findById(candidate.eventId);
            PlatformRuleEntity ruleRow =
                settlementDao.findRuleBySlot(PlatformRuleEntity.ACTIVE_RULE_SLOT);
            PlatformRule activeRule =
                ruleRow == null
                    ? PlatformRule.defaultRule(DomainConstants.DEFAULT_RULE_BOOTSTRAP_TIME)
                    : EntityMappers.toDomain(ruleRow);
            PersistenceIntegrityValidator.validateEventUpsert(
                candidate, organizer, existing, activeRule);
            if (existing == null) {
              eventDao.insert(candidate);
            } else {
              eventDao.update(candidate);
            }
          });
    }

    @Override
    public Optional<Event> findById(String eventId) {
      String clean = optionalTrimmed(eventId);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock, () -> Optional.ofNullable(eventDao.findById(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public List<Event> findByOrganizerId(String organizerId) {
      String clean = optionalTrimmed(organizerId);
      if (clean.isEmpty()) {
        return Collections.emptyList();
      }
      return withLock(
          lock, () -> mapEntities(eventDao.findByOrganizerId(clean), EntityMappers::toDomain));
    }

    @Override
    public List<Event> findByStatus(EventStatus status) {
      requireNonNull(status, "status");
      return withLock(
          lock, () -> mapEntities(eventDao.findByStatus(status.name()), EntityMappers::toDomain));
    }

    @Override
    public List<Event> searchPublished(EventSearchCriteria criteria) {
      requireNonNull(criteria, "criteria");
      return withLock(
          lock,
          () ->
              PersistenceIntegrityValidator.filterAndSortPublishedEvents(
                  eventDao.findByStatus(EventStatus.PUBLISHED.name()),
                  criteria,
                  LocalDateTime.now(clock)));
    }
  }

  static final class DaoOrderRepository implements OrderRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final UserDao userDao;
    private final EventDao eventDao;
    private final OrderDao orderDao;
    private final TicketDao ticketDao;

    DaoOrderRepository(
        ReentrantLock lock,
        TransactionManager txManager,
        UserDao userDao,
        EventDao eventDao,
        OrderDao orderDao,
        TicketDao ticketDao) {
      this.lock = lock;
      this.txManager = txManager;
      this.userDao = userDao;
      this.eventDao = eventDao;
      this.orderDao = orderDao;
      this.ticketDao = ticketDao;
    }

    @Override
    public void save(Order order) {
      OrderEntity candidate = EntityMappers.toEntity(order);
      txManager.runInTransaction(
          () -> {
            UserEntity buyer = userDao.findById(candidate.userId);
            EventEntity event = eventDao.findById(candidate.eventId);
            OrderEntity existing = orderDao.findById(candidate.orderId);
            OrderEntity activePending =
                orderDao.findByUserEventAndStatus(
                    candidate.userId, candidate.eventId, OrderStatus.PENDING.name());
            String txnId = candidate.transactionId;
            OrderEntity existingByTxn = txnId == null ? null : orderDao.findByTransactionId(txnId);
            TicketEntity existingTicket = ticketDao.findByOrderId(candidate.orderId);
            PersistenceIntegrityValidator.validateOrderUpsert(
                candidate, buyer, event, existing, activePending, existingByTxn, existingTicket);
            if (existing == null) {
              orderDao.insert(candidate);
            } else {
              orderDao.update(candidate);
            }
          });
    }

    @Override
    public Optional<Order> findById(String orderId) {
      String clean = optionalTrimmed(orderId);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock, () -> Optional.ofNullable(orderDao.findById(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public Optional<Order> findPendingOrderByUserAndEvent(String userId, String eventId) {
      String cleanUser = optionalTrimmed(userId);
      String cleanEvent = optionalTrimmed(eventId);
      if (cleanUser.isEmpty() || cleanEvent.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock,
          () ->
              Optional.ofNullable(
                      orderDao.findByUserEventAndStatus(
                          cleanUser, cleanEvent, OrderStatus.PENDING.name()))
                  .map(EntityMappers::toDomain));
    }

    @Override
    public List<Order> findByEventAndStatus(String eventId, OrderStatus status) {
      requireNonNull(status, "status");
      String cleanEvent = optionalTrimmed(eventId);
      if (cleanEvent.isEmpty()) {
        return Collections.emptyList();
      }
      return withLock(
          lock,
          () ->
              mapEntities(
                  orderDao.findByEventAndStatus(cleanEvent, status.name()),
                  EntityMappers::toDomain));
    }

    @Override
    public List<Order> findExpiredPendingOrders(LocalDateTime now) {
      requireNonNull(now, "now");
      return withLock(
          lock,
          () -> {
            List<Order> expired = new ArrayList<>();
            for (OrderEntity entity : orderDao.findAllByStatus(OrderStatus.PENDING.name())) {
              Order order = EntityMappers.toDomain(entity);
              if (order.isExpired(now)) {
                expired.add(order);
              }
            }
            return Collections.unmodifiableList(expired);
          });
    }

    @Override
    public List<Order> findByUserAndStatus(String userId, OrderStatus status) {
      requireNonNull(status, "status");
      String cleanUser = optionalTrimmed(userId);
      if (cleanUser.isEmpty()) {
        return Collections.emptyList();
      }
      return withLock(
          lock,
          () ->
              mapEntities(
                  orderDao.findByUserAndStatus(cleanUser, status.name()), EntityMappers::toDomain));
    }

    @Override
    public List<Order> findAll() {
      return withLock(lock, () -> mapEntities(orderDao.findAll(), EntityMappers::toDomain));
    }
  }

  static final class DaoTicketRepository implements TicketRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final UserDao userDao;
    private final EventDao eventDao;
    private final OrderDao orderDao;
    private final TicketDao ticketDao;

    DaoTicketRepository(
        ReentrantLock lock,
        TransactionManager txManager,
        UserDao userDao,
        EventDao eventDao,
        OrderDao orderDao,
        TicketDao ticketDao) {
      this.lock = lock;
      this.txManager = txManager;
      this.userDao = userDao;
      this.eventDao = eventDao;
      this.orderDao = orderDao;
      this.ticketDao = ticketDao;
    }

    @Override
    public void save(Ticket ticket) {
      TicketEntity candidate = EntityMappers.toEntity(ticket);
      txManager.runInTransaction(
          () -> {
            PersistenceIntegrityValidator.verifyTicketReferences(
                candidate,
                orderDao.findById(candidate.orderId),
                eventDao.findById(candidate.eventId),
                userDao.findById(candidate.userId));
            TicketEntity existingId = ticketDao.findById(candidate.ticketId);
            TicketEntity existingOrder = ticketDao.findByOrderId(candidate.orderId);
            String qr = candidate.qrCode;
            TicketEntity existingQr = qr == null ? null : ticketDao.findByQrCode(qr);
            List<TicketEntity> eventTickets = ticketDao.findByEventId(candidate.eventId);
            PersistenceIntegrityValidator.validateTicketUniqueness(
                candidate, existingId, existingOrder, existingQr, eventTickets);
            if (existingId == null) {
              ticketDao.insert(candidate);
            } else {
              ticketDao.update(candidate);
            }
          });
    }

    @Override
    public Optional<Ticket> findById(String ticketId) {
      String clean = optionalTrimmed(ticketId);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock, () -> Optional.ofNullable(ticketDao.findById(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public Optional<Ticket> findByOrderId(String orderId) {
      String clean = optionalTrimmed(orderId);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock,
          () -> Optional.ofNullable(ticketDao.findByOrderId(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public Optional<Ticket> findByQrCode(String qrCode) {
      String clean = optionalTrimmed(qrCode);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock,
          () -> Optional.ofNullable(ticketDao.findByQrCode(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public List<Ticket> findByUserId(String userId) {
      String clean = optionalTrimmed(userId);
      if (clean.isEmpty()) {
        return Collections.emptyList();
      }
      return withLock(
          lock, () -> mapEntities(ticketDao.findByUserId(clean), EntityMappers::toDomain));
    }

    @Override
    public List<Ticket> findByEventId(String eventId) {
      String clean = optionalTrimmed(eventId);
      if (clean.isEmpty()) {
        return Collections.emptyList();
      }
      return withLock(
          lock, () -> mapEntities(ticketDao.findByEventId(clean), EntityMappers::toDomain));
    }
  }
}
