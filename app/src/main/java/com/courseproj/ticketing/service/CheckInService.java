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
import java.util.UUID;

/** Single-use admission during the event's local check-in date. */
public class CheckInService {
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
      if (!inspector.isAuthorizedFor(eventId)) {
        throw new PermissionDeniedException("未获得本场检票授权");
      }
      Event event = event(eventId);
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
      if (event.getStatus() == EventStatus.PUBLISHED) {
        event.transitStatus(EventStatus.FINISHED);
        db.eventRepository().save(event);
      }
      return expired;
    });
  }

  private Event event(String id) {
    return db.eventRepository().findById(id)
        .orElseThrow(() -> new ValidationException("场次不存在"));
  }
}
