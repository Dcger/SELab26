package com.courseproj.ticketing.service;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.PaymentGateway;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Organizer lifecycle commands and participant storefront. */
public class EventService {
  private final TicketDatabase db;
  private final AuthService auth;
  private final WaitlistService waitlists;
  private final Clock clock;

  public EventService(TicketDatabase db, AuthService auth, PaymentGateway payments) {
    this(db, auth, payments, Clock.systemDefaultZone());
  }

  public EventService(TicketDatabase db, AuthService auth, PaymentGateway payments, Clock clock) {
    this.db = requireNonNull(db, "database");
    this.auth = requireNonNull(auth, "auth");
    this.waitlists = new WaitlistService(db, payments);
    this.clock = requireNonNull(clock, "clock");
  }

  public Event createDraft(String organizerUserId, EventDraftCommand command) {
    return db.transactionManager().executeInTransaction(() -> {
      var actor = auth.requireAuthenticatedRole(organizerUserId, UserRole.ORGANIZER);
      requireNonNull(command, "command");
      Event event = new Event(UUID.randomUUID().toString(), actor.getUserId(), command.title());
      event.applyDraft(command);
      return save(event, actor, AuditAction.EVENT_CREATE, LocalDateTime.now(clock));
    });
  }

  public Event updateDraft(String organizerUserId, String eventId, EventDraftCommand command) {
    return db.transactionManager().executeInTransaction(() -> {
      Organizer actor = organizer(organizerUserId);
      Event event = ownedEvent(actor, eventId);
      event.applyDraft(command);
      if (event.getStatus() == EventStatus.REJECTED) {
        event.transitStatus(EventStatus.DRAFT);
      }
      return save(event, actor, AuditAction.EVENT_UPDATE, LocalDateTime.now(clock));
    });
  }

  public Event submitForAudit(String organizerUserId, String eventId) {
    return db.transactionManager().executeInTransaction(() -> {
      Organizer actor = organizer(organizerUserId);
      Event event = ownedEvent(actor, eventId);
      event.submitForReview(db.settlementRepository().getCurrentRule());
      return save(event, actor, AuditAction.EVENT_SUBMIT, LocalDateTime.now(clock));
    });
  }

  public Event auditEvent(String adminUserId, String eventId, boolean approved) {
    return db.transactionManager().executeInTransaction(() -> {
      var admin = auth.requireAuthenticatedRole(adminUserId, UserRole.ADMIN);
      Event event = waitlists.event(eventId);
      event.transitStatus(approved ? EventStatus.PUBLISHED : EventStatus.REJECTED);
      return save(event, admin, AuditAction.EVENT_AUDIT, LocalDateTime.now(clock));
    });
  }

  public List<ParticipantEventView> searchEventsForParticipant(EventSearchCriteria criteria) {
    return db.eventRepository().searchPublished(criteria).stream()
        .map(ParticipantEventView::fromEvent).collect(Collectors.toList());
  }

  public Event delayEvent(
      String organizerUserId, String eventId, LocalDateTime newEventTime, LocalDateTime now) {
    requireNonNull(now, "now");
    return db.transactionManager().executeInTransaction(() -> {
      Organizer actor = organizer(organizerUserId);
      Event event = ownedEvent(actor, eventId);
      assertCheckInDateOpen(event, now);
      assertNoCheckedInOrExpiredTickets(event.getEventId());
      event.postponeTo(newEventTime, now);
      actor.recordDelay();
      db.userRepository().save(actor);
      return save(event, actor, AuditAction.EVENT_DELAY, now);
    });
  }

  public Event cancelEvent(String organizerUserId, String eventId, LocalDateTime now) {
    requireNonNull(now, "now");
    return waitlists.withEscrow(() -> {
      Organizer actor = organizer(organizerUserId);
      Event event = ownedEvent(actor, eventId);
      assertCheckInDateOpen(event, now);
      event.transitStatus(EventStatus.CANCELED);
      save(event, actor, AuditAction.EVENT_CANCEL, now);
      waitlists.refundCanceledEvent(event, now);
      return event;
    });
  }

  public Event expandCapacity(
      String organizerUserId, String eventId, int additionalSeats, LocalDateTime now) {
    requireNonNull(now, "now");
    return db.transactionManager().executeInTransaction(() -> {
      Organizer actor = organizer(organizerUserId);
      Event event = ownedEvent(actor, eventId);
      assertCheckInDateOpen(event, now);
      if (event.getStatus() == EventStatus.PUBLISHED && !now.isBefore(event.getEventTime())) {
        throw new InvalidStateTransitionException("Cannot expand capacity after event start time");
      }
      event.expandMaxCapacity(additionalSeats);
      save(event, actor, AuditAction.EVENT_EXPAND, now);
      waitlists.triggerAutoFill(eventId, additionalSeats, now);
      return waitlists.event(eventId);
    });
  }

  public void assignInspector(String organizerUserId, String eventId, String inspectorUserId) {
    db.transactionManager().runInTransaction(() -> {
      Organizer actor = organizer(organizerUserId);
      Event event = ownedEvent(actor, eventId);
      if (event.getStatus() != EventStatus.PUBLISHED) {
        throw new InvalidStateTransitionException(
            "Inspectors can only be assigned to PUBLISHED events");
      }
      var inspector = db.userRepository().findInspectorById(inspectorUserId)
          .orElseThrow(() -> new ValidationException("Expected inspector account"));
      inspector.grantEventAuthorization(event.getEventId());
      db.userRepository().save(inspector);
      audit(event, actor, AuditAction.INSPECTOR_ASSIGN, LocalDateTime.now(clock),
          inspector.getUserId());
    });
  }

  private void assertNoCheckedInOrExpiredTickets(String eventId) {
    for (Ticket ticket : db.ticketRepository().findByEventId(eventId)) {
      if (ticket.getStatus() == TicketStatus.CHECKED_IN
          || ticket.getStatus() == TicketStatus.EXPIRED) {
        throw new RuleViolationException(
            "Cannot delay an event with checked-in or expired tickets");
      }
    }
  }

  private static void assertCheckInDateOpen(Event event, LocalDateTime now) {
    if (event.getStatus() == EventStatus.PUBLISHED && event.isCheckInClosed(now)) {
      throw new InvalidStateTransitionException("The check-in date has passed");
    }
  }

  private Organizer organizer(String id) {
    return (Organizer) auth.requireAuthenticatedRole(id, UserRole.ORGANIZER);
  }

  private Event ownedEvent(Organizer organizer, String id) {
    Event event = waitlists.event(id);
    if (!event.getOrganizerId().equals(organizer.getUserId())) {
      throw new PermissionDeniedException("Only the owning organizer may change this event");
    }
    return event;
  }

  private Event save(Event event, UserAccount actor, AuditAction action, LocalDateTime now) {
    db.eventRepository().save(event);
    audit(event, actor, action, now, event.getStatus().name());
    return event;
  }

  private void audit(Event event, UserAccount actor, AuditAction action,
      LocalDateTime now, String result) {
    db.auditLogRepository().append(new AuditLog(DomainConstants.AUDIT_LOG_ID_PREFIX
        + UUID.randomUUID(), actor.getUserId(), actor.getRole(), action,
        event.getEventId(), now, result));
  }
}
