package com.courseproj.ticketing.service;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.UserRole;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Public reviews, attributed to the authenticated holder of an eligible event ticket. */
public class CommentService {
  private final TicketDatabase db;
  private final AuthService auth;

  public CommentService(TicketDatabase db, AuthService auth) {
    this.db = requireNonNull(db, "database");
    this.auth = requireNonNull(auth, "auth");
  }

  public Comment postComment(String userId, String eventId, String content, LocalDateTime now) {
    requireNonNull(now, "now");
    return db.transactionManager().executeInTransaction(() -> {
      var actor = auth.requireAuthenticatedRole(userId, UserRole.PARTICIPANT);
      var event = db.eventRepository().findById(eventId)
          .orElseThrow(() -> new ValidationException("Event not found"));
      if (event.getStatus() != EventStatus.FINISHED || now.isBefore(event.getEventTime())) {
        throw new RuleViolationException("Comments open only after the event has finished");
      }
      boolean eligible = db.ticketRepository().findByUserId(actor.getUserId()).stream()
          .anyMatch(ticket -> event.getEventId().equals(ticket.getEventId())
              && ticket.isValidPurchaseForComment() && !now.isBefore(ticket.getPurchaseTime()));
      if (!eligible) {
        throw new RuleViolationException("Only valid ticket holders may comment on this event");
      }
      Comment comment = new Comment(UUID.randomUUID().toString(), event.getEventId(),
          actor.getUserId(), actor.getUsername(), content, now);
      db.commentRepository().save(comment);
      return comment;
    });
  }

  public List<Comment> listComments(String eventId) {
    String cleanEventId = requireNonBlank(eventId, "eventId");
    db.eventRepository()
        .findById(cleanEventId)
        .orElseThrow(() -> new ValidationException("Event not found"));
    return db.commentRepository().findByEventId(cleanEventId);
  }
}
