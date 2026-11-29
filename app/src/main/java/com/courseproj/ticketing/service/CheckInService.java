package com.courseproj.ticketing.service;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Single-use admission during the event's local check-in date. */
public class CheckInService {
  private static final String SYSTEM_OPERATOR_ID = "SYSTEM";

  private final TicketDatabase db;
  private final AuthService auth;

  public CheckInService(TicketDatabase db, AuthService auth) {
    this.db = requireNonNull(db, "database");
    this.auth = requireNonNull(auth, "auth");
  }

  public CheckInResultDto scanAndVerify(
      String inspectorUserId, String eventId, String qrCode, LocalDateTime now) {
    requireNonNull(now, "now");
    return db.transactionManager().executeInTransaction(() -> {
      Inspector inspector = (Inspector) auth.requireAuthenticatedRole(inspectorUserId,
          UserRole.INSPECTOR);
      Event event = event(eventId);
      if (!inspector.isAuthorizedFor(event.getEventId())) {
        throw new PermissionDeniedException("Inspector is not authorized for this event");
      }
      var ticket = db.ticketRepository().findByQrCode(qrCode);
      CheckInResultDto result = CheckInResultDto.invalid("INVALID");
      String target = event.getEventId();
      if (event.getStatus() == EventStatus.PUBLISHED
          && now.toLocalDate().equals(event.getEventTime().toLocalDate())
          && ticket.isPresent() && ticket.get().getEventId().equals(target)
          && ticket.get().getStatus() == TicketStatus.UNUSED
          && !now.isBefore(ticket.get().getPurchaseTime())) {
        Ticket accepted = ticket.get();
        accepted.transitState(TicketStatus.CHECKED_IN);
        db.ticketRepository().save(accepted);
        target = accepted.getTicketId();
        result = CheckInResultDto.valid(target, accepted.getSeatNumber());
      }
      db.auditLogRepository().append(new AuditLog(DomainConstants.AUDIT_LOG_ID_PREFIX
          + UUID.randomUUID(), inspector.getUserId(), UserRole.INSPECTOR,
          AuditAction.TICKET_CHECK_IN, target, now, result.message()));
      return result;
    });
  }

  public int expireUncheckedTickets(String eventId, LocalDateTime now) {
    requireNonNull(now, "now");
    return db.transactionManager().executeInTransaction(() -> {
      Event event = event(eventId);
      if ((event.getStatus() != EventStatus.PUBLISHED && event.getStatus() != EventStatus.FINISHED)
          || !now.toLocalDate().isAfter(event.getEventTime().toLocalDate())) {
        return 0;
      }
      int expired = 0;
      for (Ticket ticket : db.ticketRepository().findByEventId(event.getEventId())) {
        if (ticket.getStatus() == TicketStatus.UNUSED) {
          ticket.transitState(TicketStatus.EXPIRED);
          db.ticketRepository().save(ticket);
          expired++;
        }
      }
      boolean transitioned = false;
      if (event.getStatus() == EventStatus.PUBLISHED) {
        event.transitStatus(EventStatus.FINISHED);
        db.eventRepository().save(event);
        transitioned = true;
      }
      if (expired > 0 || transitioned) {
        db.auditLogRepository().append(new AuditLog(DomainConstants.AUDIT_LOG_ID_PREFIX
            + UUID.randomUUID(), SYSTEM_OPERATOR_ID, UserRole.ADMIN,
            AuditAction.EVENT_UPDATE, event.getEventId(), now,
            "FINISHED_EXPIRED_TICKETS=" + expired));
      }
      return expired;
    });
  }

  private Event event(String id) {
    return db.eventRepository().findById(id)
        .orElseThrow(() -> new ValidationException("Event not found"));
  }

  /** Lists events explicitly authorized for the authenticated INSPECTOR account. */
  public List<Event> listAuthorizedEvents(String inspectorUserId) {
    Inspector inspector =
        (Inspector) auth.requireAuthenticatedRole(inspectorUserId, UserRole.INSPECTOR);
    List<Event> result = new ArrayList<>();
    for (String eventId : inspector.getAuthorizedEventIds()) {
      db.eventRepository().findById(eventId).ifPresent(result::add);
    }
    return Collections.unmodifiableList(result);
  }

  /**
   * Returns an opaque UNUSED ticket QR token strictly within an event for which the inspector is
   * authorized (supporting on-device manual acceptance testing without exposing buyer identity or
   * unauthorized events).
   */
  public Optional<String> sampleAuthorizedUnusedQr(String inspectorUserId, String eventId) {
    Inspector inspector =
        (Inspector) auth.requireAuthenticatedRole(inspectorUserId, UserRole.INSPECTOR);
    Event target = event(eventId);
    if (!inspector.isAuthorizedFor(target.getEventId())) {
      throw new PermissionDeniedException("Inspector is not authorized for this event");
    }
    for (Ticket ticket : db.ticketRepository().findByEventId(target.getEventId())) {
      if (ticket.getStatus() == TicketStatus.UNUSED && ticket.getQrCode() != null) {
        return Optional.of(ticket.getQrCode());
      }
    }
    return Optional.empty();
  }
}
