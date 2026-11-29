package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.infra.db.DaoCoreRepositories.mapEntities;
import static com.courseproj.ticketing.infra.db.DaoCoreRepositories.withLock;
import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.infra.db.dao.AuditLogDao;
import com.courseproj.ticketing.infra.db.dao.CommentDao;
import com.courseproj.ticketing.infra.db.dao.EventDao;
import com.courseproj.ticketing.infra.db.dao.OrderDao;
import com.courseproj.ticketing.infra.db.dao.SettlementDao;
import com.courseproj.ticketing.infra.db.dao.UserDao;
import com.courseproj.ticketing.infra.db.dao.WaitlistDao;
import com.courseproj.ticketing.infra.db.entity.AuditLogEntity;
import com.courseproj.ticketing.infra.db.entity.CommentEntity;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.PlatformRuleEntity;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import com.courseproj.ticketing.repository.AuditLogRepository;
import com.courseproj.ticketing.repository.CommentRepository;
import com.courseproj.ticketing.repository.SettlementRepository;
import com.courseproj.ticketing.repository.TransactionManager;
import com.courseproj.ticketing.repository.WaitlistRepository;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Shared DAO-backed implementations of waitlist, post-event comment, governance settlement, and
 * append-only audit log repositories.
 */
final class DaoGovernanceRepositories {
  private DaoGovernanceRepositories() {
    throw new AssertionError("Utility holder cannot be instantiated");
  }

  static final class DaoWaitlistRepository implements WaitlistRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final UserDao userDao;
    private final EventDao eventDao;
    private final OrderDao orderDao;
    private final WaitlistDao waitlistDao;

    DaoWaitlistRepository(
        ReentrantLock lock,
        TransactionManager txManager,
        UserDao userDao,
        EventDao eventDao,
        OrderDao orderDao,
        WaitlistDao waitlistDao) {
      this.lock = lock;
      this.txManager = txManager;
      this.userDao = userDao;
      this.eventDao = eventDao;
      this.orderDao = orderDao;
      this.waitlistDao = waitlistDao;
    }

    @Override
    public void save(WaitlistEntry entry) {
      WaitlistEntryEntity candidate = EntityMappers.toEntity(entry);
      txManager.runInTransaction(
          () -> {
            PersistenceIntegrityValidator.verifyWaitlistReferences(
                candidate,
                orderDao.findById(candidate.getOrderId()),
                userDao.findById(candidate.getUserId()),
                eventDao.findById(candidate.getEventId()));
            WaitlistEntryEntity existingId = waitlistDao.findById(candidate.getWaitlistId());
            WaitlistEntryEntity existingOrder = waitlistDao.findByOrderId(candidate.getOrderId());
            WaitlistEntryEntity activePair =
                waitlistDao.findActiveByUserAndEvent(
                    candidate.getUserId(), candidate.getEventId(), WaitlistStatus.WAITING.name());
            List<WaitlistEntryEntity> eventEntries =
                waitlistDao.findAllByEventId(candidate.getEventId());
            PersistenceIntegrityValidator.validateWaitlistUniqueness(
                candidate, existingId, existingOrder, activePair, eventEntries);
            if (existingId == null) {
              waitlistDao.insert(candidate);
            } else {
              waitlistDao.update(candidate);
            }
          });
    }

    @Override
    public Optional<WaitlistEntry> findByOrderId(String orderId) {
      String clean = optionalTrimmed(orderId);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock,
          () -> Optional.ofNullable(waitlistDao.findByOrderId(clean)).map(EntityMappers::toDomain));
    }

    @Override
    public Optional<WaitlistEntry> findActiveByUserAndEvent(String userId, String eventId) {
      String cleanUser = optionalTrimmed(userId);
      String cleanEvent = optionalTrimmed(eventId);
      if (cleanUser.isEmpty() || cleanEvent.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock,
          () ->
              Optional.ofNullable(
                      waitlistDao.findActiveByUserAndEvent(
                          cleanUser, cleanEvent, WaitlistStatus.WAITING.name()))
                  .map(EntityMappers::toDomain));
    }

    @Override
    public List<WaitlistEntry> findActiveQueueByEventOrdered(String eventId) {
      String clean = optionalTrimmed(eventId);
      if (clean.isEmpty()) {
        return Collections.emptyList();
      }
      return withLock(
          lock,
          () ->
              mapEntities(
                  waitlistDao.findActiveByEventOrdered(clean, WaitlistStatus.WAITING.name()),
                  EntityMappers::toDomain));
    }

    @Override
    public int nextQueueNumber(String eventId) {
      String clean = requireNonBlank(eventId, "eventId");
      return withLock(
          lock,
          () ->
              PersistenceIntegrityValidator.computeNextQueueNumber(
                  waitlistDao.findAllByEventId(clean)));
    }
  }

  static final class DaoCommentRepository implements CommentRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final UserDao userDao;
    private final EventDao eventDao;
    private final CommentDao commentDao;

    DaoCommentRepository(
        ReentrantLock lock,
        TransactionManager txManager,
        UserDao userDao,
        EventDao eventDao,
        CommentDao commentDao) {
      this.lock = lock;
      this.txManager = txManager;
      this.userDao = userDao;
      this.eventDao = eventDao;
      this.commentDao = commentDao;
    }

    @Override
    public void save(Comment comment) {
      CommentEntity candidate = EntityMappers.toEntity(comment);
      txManager.runInTransaction(
          () -> {
            PersistenceIntegrityValidator.validateCommentInsert(
                candidate,
                eventDao.findById(candidate.getEventId()),
                userDao.findById(candidate.getUserId()),
                commentDao.findById(candidate.getCommentId()));
            commentDao.insert(candidate);
          });
    }

    @Override
    public List<Comment> findByEventId(String eventId) {
      String clean = optionalTrimmed(eventId);
      if (clean.isEmpty()) {
        return Collections.emptyList();
      }
      return withLock(
          lock, () -> mapEntities(commentDao.findByEventId(clean), EntityMappers::toDomain));
    }
  }

  static final class DaoSettlementRepository implements SettlementRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final UserDao userDao;
    private final EventDao eventDao;
    private final SettlementDao settlementDao;

    DaoSettlementRepository(
        ReentrantLock lock,
        TransactionManager txManager,
        UserDao userDao,
        EventDao eventDao,
        SettlementDao settlementDao) {
      this.lock = lock;
      this.txManager = txManager;
      this.userDao = userDao;
      this.eventDao = eventDao;
      this.settlementDao = settlementDao;
    }

    @Override
    public void saveCurrentRule(PlatformRule rule) {
      PlatformRuleEntity candidate = EntityMappers.toEntity(rule);
      txManager.runInTransaction(() -> settlementDao.upsertRule(candidate));
    }

    @Override
    public PlatformRule getCurrentRule() {
      return withLock(
          lock,
          () -> {
            PlatformRuleEntity stored =
                settlementDao.findRuleBySlot(PlatformRuleEntity.ACTIVE_RULE_SLOT);
            return stored == null
                ? PlatformRule.defaultRule(DomainConstants.DEFAULT_RULE_BOOTSTRAP_TIME)
                : EntityMappers.toDomain(stored);
          });
    }

    @Override
    public void saveSettlement(EventSettlement settlement) {
      EventSettlementEntity candidate = EntityMappers.toEntity(settlement);
      txManager.runInTransaction(
          () -> {
            PersistenceIntegrityValidator.validateSettlementInsert(
                candidate,
                eventDao.findById(candidate.getEventId()),
                userDao.findById(candidate.getOrganizerId()),
                settlementDao.findSettlementById(candidate.getSettlementId()),
                settlementDao.findSettlementByEventId(candidate.getEventId()));
            settlementDao.insertSettlement(candidate);
          });
    }

    @Override
    public Optional<EventSettlement> findSettlementByEventId(String eventId) {
      String clean = optionalTrimmed(eventId);
      if (clean.isEmpty()) {
        return Optional.empty();
      }
      return withLock(
          lock,
          () ->
              Optional.ofNullable(settlementDao.findSettlementByEventId(clean))
                  .map(EntityMappers::toDomain));
    }
  }

  static final class DaoAuditLogRepository implements AuditLogRepository {
    private final ReentrantLock lock;
    private final TransactionManager txManager;
    private final AuditLogDao auditLogDao;

    DaoAuditLogRepository(
        ReentrantLock lock, TransactionManager txManager, AuditLogDao auditLogDao) {
      this.lock = lock;
      this.txManager = txManager;
      this.auditLogDao = auditLogDao;
    }

    @Override
    public void append(AuditLog log) {
      AuditLogEntity candidate = EntityMappers.toEntity(log);
      txManager.runInTransaction(
          () -> {
            if (auditLogDao.findById(candidate.getLogId()) != null) {
              throw new RuleViolationException(
                  "AuditLog is append-only; duplicate logId rejected: " + candidate.getLogId());
            }
            auditLogDao.insert(candidate);
          });
    }

    @Override
    public List<AuditLog> query(AuditLogFilter filter) {
      return withLock(
          lock,
          () ->
              PersistenceIntegrityValidator.filterAndSortAuditLogs(
                  auditLogDao.findAllDesc(), filter));
    }
  }
}
