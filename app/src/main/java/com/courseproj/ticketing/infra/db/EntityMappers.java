package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.infra.db.entity.AuditLogEntity;
import com.courseproj.ticketing.infra.db.entity.CommentEntity;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.PlatformRuleEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventSnapshot;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.Participant;
import com.courseproj.ticketing.model.PlatformAdmin;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Lossless bidirectional mappers between pure domain models and Room SQLite {@code *Entity} rows,
 * enforcing full domain and cross-column invariants upon rehydration.
 */
public final class EntityMappers {
  private static final DateTimeFormatter PERSISTED_DATE_TIME_FORMAT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS", Locale.ROOT);

  private EntityMappers() {
    throw new AssertionError("Utility mapper class cannot be instantiated");
  }

  /**
   * Encodes a list of strings using unambiguous length-prefixed framing ({@code <len>:<value>}).
   *
   * @param items list of strings to encode
   * @return length-prefixed encoded string
   */
  public static String encodeStringList(List<String> items) {
    if (items == null || items.isEmpty()) {
      return "";
    }
    StringBuilder builder = new StringBuilder();
    for (String item : items) {
      String checked = requireNonNull(item, "listItem");
      builder.append(checked.length()).append(':').append(checked);
    }
    return builder.toString();
  }

  /**
   * Decodes a length-prefixed string list ({@code <len>:<value>}) with corruption checks.
   *
   * @param encoded encoded payload (null or empty decodes to empty list)
   * @param fieldName diagnostic field name
   * @return unmodifiable list of decoded strings
   */
  public static List<String> decodeStringList(String encoded, String fieldName) {
    if (encoded == null || encoded.isEmpty()) {
      return Collections.emptyList();
    }
    List<String> decoded = new ArrayList<>();
    int cursor = 0;
    int totalLength = encoded.length();
    while (cursor < totalLength) {
      int colonIndex = encoded.indexOf(':', cursor);
      if (colonIndex <= cursor) {
        throw new ValidationException("Malformed length-prefixed list in " + fieldName);
      }
      int itemLength = parseNonNegativeLength(encoded.substring(cursor, colonIndex), fieldName);
      int valueStart = colonIndex + 1;
      int valueEnd = valueStart + itemLength;
      if (valueEnd < valueStart || valueEnd > totalLength) {
        throw new ValidationException("Truncated length-prefixed entry in " + fieldName);
      }
      decoded.add(encoded.substring(valueStart, valueEnd));
      cursor = valueEnd;
    }
    return Collections.unmodifiableList(decoded);
  }

  private static int parseNonNegativeLength(String digits, String fieldName) {
    for (int i = 0; i < digits.length(); i++) {
      char ch = digits.charAt(i);
      if (ch < '0' || ch > '9') {
        throw new ValidationException("Invalid length prefix in " + fieldName);
      }
    }
    try {
      return Integer.parseInt(digits);
    } catch (NumberFormatException ex) {
      throw new ValidationException("Length prefix overflow in " + fieldName, ex);
    }
  }

  public static UserEntity toEntity(UserAccount user) {
    requireNonNull(user, "user");
    UserEntity row = new UserEntity();
    row.username = user.getUsername();
    row.passwordHash = user.getPasswordHash();
    row.phone = user.getPhone();
    row.role = user.getRole().name();
    row.realNameVerified = user.isRealNameVerified();
    writeProfile(row, user);
    row.userId = user.getUserId();
    return row;
  }

  private static void writeProfile(UserEntity row, UserAccount user) {
    switch (user.getRole()) {
      case PARTICIPANT -> {
        if (!(user instanceof Participant participant)) {
          throw new ValidationException("PARTICIPANT role requires Participant instance");
        }
        row.registeredAt = formatRequiredDateTime(participant.getRegisteredAt());
      }
      case ORGANIZER -> {
        if (!(user instanceof Organizer organizer)) {
          throw new ValidationException("ORGANIZER role requires Organizer instance");
        }
        row.organizerDelayCount = organizer.getDelayCount();
        row.organizerSettledIncome = organizer.getTotalSettledIncome().toString();
      }
      case INSPECTOR -> {
        if (!(user instanceof Inspector inspector)) {
          throw new ValidationException("INSPECTOR role requires Inspector instance");
        }
        row.inspectorDeviceId = inspector.getDeviceId();
        row.inspectorAuthorizedEvents = encodeStringList(inspector.getAuthorizedEventIds());
      }
      case ADMIN -> {
        if (!(user instanceof PlatformAdmin)) {
          throw new ValidationException("ADMIN role requires PlatformAdmin instance");
        }
      }
      default -> throw new ValidationException("Unsupported user role: " + user.getRole());
    }
  }

  public static UserAccount toDomain(UserEntity entity) {
    requireNonNull(entity, "userEntity");
    UserRole role = parseEnum(UserRole.class, entity.role, "user.role");
    verifyCleanRoleProfileColumns(role, entity);
    return switch (role) {
      case PARTICIPANT ->
          new Participant(
              entity.userId,
              entity.username,
              entity.passwordHash,
              entity.phone,
              entity.realNameVerified,
              parseRequiredDateTime(entity.registeredAt, "participant.registeredAt"));
      case ORGANIZER ->
          new Organizer(
              entity.userId,
              entity.username,
              entity.passwordHash,
              entity.phone,
              entity.realNameVerified,
              entity.organizerDelayCount,
              Money.of(
                  requireNonBlank(entity.organizerSettledIncome, "organizerSettledIncome")));
      case INSPECTOR -> {
        if (!entity.realNameVerified) {
          throw new ValidationException("Persisted INSPECTOR must have realNameVerified=true");
        }
        yield new Inspector(
            entity.userId,
            entity.username,
            entity.passwordHash,
            entity.phone,
            entity.inspectorDeviceId,
            decodeStringList(entity.inspectorAuthorizedEvents, "inspectorAuthorizedEvents"));
      }
      case ADMIN -> {
        if (!entity.realNameVerified) {
          throw new ValidationException("Persisted ADMIN must have realNameVerified=true");
        }
        yield new PlatformAdmin(
            entity.userId, entity.username, entity.passwordHash, entity.phone);
      }
    };
  }

  private static void verifyCleanRoleProfileColumns(
      UserRole role, UserEntity entity) {
    if (!isCleanForRole(role, entity)) {
      throw new ValidationException("Corrupted cross-role profile columns for role " + role);
    }
  }

  private static boolean isCleanForRole(UserRole role, UserEntity entity) {
    return switch (role) {
      case PARTICIPANT -> hasNoOrganizerCols(entity) && hasNoInspectorCols(entity);
      case ORGANIZER -> entity.registeredAt == null && hasNoInspectorCols(entity);
      case INSPECTOR -> entity.registeredAt == null && hasNoOrganizerCols(entity);
      case ADMIN ->
          entity.registeredAt == null && hasNoOrganizerCols(entity) && hasNoInspectorCols(entity);
    };
  }

  private static boolean hasNoOrganizerCols(UserEntity entity) {
    return entity.organizerDelayCount == 0 && entity.organizerSettledIncome == null;
  }

  private static boolean hasNoInspectorCols(UserEntity entity) {
    return entity.inspectorDeviceId == null && entity.inspectorAuthorizedEvents == null;
  }

  public static EventEntity toEntity(Event event) {
    requireNonNull(event, "event");
    EventEntity row = new EventEntity();
    EventSnapshot snap = event.toSnapshot();
    row.title = snap.schedule().title();
    row.eventTime = formatOptionalDateTime(snap.schedule().eventTime());
    row.saleStartTime = formatOptionalDateTime(snap.schedule().saleStartTime());
    row.price = snap.schedule().price().toString();
    row.status = snap.status().name();
    row.maxCapacity = snap.inventory().maxCapacity();
    row.soldCount = snap.inventory().soldCount();
    row.reservedCount = snap.inventory().reservedCount();
    row.eventDelayCount = snap.penalties().eventDelayCount();
    row.canceledSoldCount = snap.penalties().canceledSoldCount();
    row.canceledFromPublished = snap.penalties().canceledFromPublished();
    row.requireRealName = snap.schedule().requireRealName();
    row.thirdPartyAuthApi = snap.schedule().thirdPartyAuthApi();
    row.commissionRateSnapshot = snap.rates().commission().toPlainString();
    row.delayPenaltyRateSnapshot = snap.rates().delay().toPlainString();
    row.cancelPenaltyRateSnapshot = snap.rates().cancel().toPlainString();
    row.accruedPenalty = snap.penalties().accruedPenalty().toString();
    EventDetail detailObj = snap.schedule().detail();
    if (detailObj != null) {
      row.hasDetail = true;
      row.description = detailObj.getDescription();
      row.encodedImageUrls = encodeStringList(detailObj.getImageUrls());
      row.videoUrl = detailObj.getVideoUrl();
      row.informedConsentText = detailObj.getInformedConsentText();
      row.seatLayoutInfo = detailObj.getSeatLayoutInfo();
    }
    row.eventId = snap.eventId();
    row.organizerId = snap.organizerId();
    return row;
  }

  public static Event toDomain(EventEntity entity) {
    requireNonNull(entity, "eventEntity");
    EventDetail detailObj = rehydrateEventDetail(entity);
    EventSnapshot snapshot =
        EventSnapshot.builder()
            .eventId(entity.eventId)
            .organizerId(entity.organizerId)
            .title(entity.title)
            .eventTime(parseOptionalDateTime(entity.eventTime, "event.eventTime"))
            .saleStartTime(parseOptionalDateTime(entity.saleStartTime, "event.saleStartTime"))
            .price(Money.of(entity.price))
            .maxCapacity(entity.maxCapacity)
            .soldCount(entity.soldCount)
            .reservedCount(entity.reservedCount)
            .status(parseEnum(EventStatus.class, entity.status, "event.status"))
            .eventDelayCount(entity.eventDelayCount)
            .canceledSoldCount(entity.canceledSoldCount)
            .canceledFromPublished(entity.canceledFromPublished)
            .accruedPenalty(Money.of(entity.accruedPenalty))
            .requireRealName(entity.requireRealName)
            .thirdPartyAuthApi(entity.thirdPartyAuthApi)
            .rateSnapshots(
                parseBigDecimal(entity.commissionRateSnapshot, "commissionRateSnapshot"),
                parseBigDecimal(entity.delayPenaltyRateSnapshot, "delayPenaltyRateSnapshot"),
                parseBigDecimal(entity.cancelPenaltyRateSnapshot, "cancelPenaltyRateSnapshot"))
            .detail(detailObj)
            .build();
    return Event.rehydrate(snapshot);
  }

  private static EventDetail rehydrateEventDetail(EventEntity entity) {
    if (!entity.hasDetail) {
      if (entity.description != null
          || entity.encodedImageUrls != null
          || entity.videoUrl != null
          || entity.informedConsentText != null
          || entity.seatLayoutInfo != null) {
        throw new ValidationException("Corrupted event detail columns when hasDetail=false");
      }
      return null;
    }
    return new EventDetail(
        entity.description,
        decodeStringList(entity.encodedImageUrls, "event.imageUrls"),
        entity.videoUrl,
        entity.informedConsentText,
        entity.seatLayoutInfo);
  }

  public static OrderEntity toEntity(Order order) {
    requireNonNull(order, "order");
    OrderEntity row = new OrderEntity();
    row.mode = order.getMode().name();
    row.amount = order.getAmount().toString();
    row.status = order.getStatus().name();
    row.createdAt = formatRequiredDateTime(order.getCreatedAt());
    row.expiresAt = formatRequiredDateTime(order.getExpiresAt());
    row.transactionId = order.getTransactionId();
    row.refundedAmount =
        order.getStatus() == OrderStatus.REFUNDED ? order.getRefundedAmount().toString() : null;
    row.orderId = order.getOrderId();
    row.userId = order.getUserId();
    row.eventId = order.getEventId();
    return row;
  }

  public static Order toDomain(OrderEntity entity) {
    requireNonNull(entity, "orderEntity");
    Money parsedRefund =
        entity.refundedAmount == null || entity.refundedAmount.isEmpty()
            ? null
            : Money.of(entity.refundedAmount);
    return Order.rehydrate(
        Order.PersistedState.builder()
            .orderId(entity.orderId)
            .userId(entity.userId)
            .eventId(entity.eventId)
            .mode(parseEnum(OrderMode.class, entity.mode, "order.mode"))
            .amount(Money.of(entity.amount))
            .status(parseEnum(OrderStatus.class, entity.status, "order.status"))
            .createdAt(parseRequiredDateTime(entity.createdAt, "order.createdAt"))
            .expiresAt(parseRequiredDateTime(entity.expiresAt, "order.expiresAt"))
            .transactionId(entity.transactionId)
            .refundedAmount(parsedRefund)
            .build());
  }

  public static TicketEntity toEntity(Ticket ticket) {
    requireNonNull(ticket, "ticket");
    TicketEntity row = new TicketEntity();
    row.seatNumber = ticket.getSeatNumber();
    row.qrCode = ticket.getQrCode();
    row.purchaseTime = formatRequiredDateTime(ticket.getPurchaseTime());
    row.paidAmount = ticket.getPaidAmount().toString();
    row.refundedAmount =
        ticket.getRefundedAmount() == null ? null : ticket.getRefundedAmount().toString();
    row.status = ticket.getStatus().name();
    row.ticketId = ticket.getTicketId();
    row.orderId = ticket.getOrderId();
    row.eventId = ticket.getEventId();
    row.userId = ticket.getUserId();
    return row;
  }

  public static Ticket toDomain(TicketEntity entity) {
    requireNonNull(entity, "ticketEntity");
    Money parsedRefund =
        entity.refundedAmount == null || entity.refundedAmount.isEmpty()
            ? null
            : Money.of(entity.refundedAmount);
    return Ticket.rehydrate(
        Ticket.PersistedState.builder()
            .ticketId(entity.ticketId)
            .orderId(entity.orderId)
            .eventId(entity.eventId)
            .userId(entity.userId)
            .seatNumber(entity.seatNumber)
            .qrCode(entity.qrCode)
            .purchaseTime(parseRequiredDateTime(entity.purchaseTime, "ticket.purchaseTime"))
            .paidAmount(Money.of(entity.paidAmount))
            .refundedAmount(parsedRefund)
            .status(parseEnum(TicketStatus.class, entity.status, "ticket.status"))
            .build());
  }

  public static WaitlistEntryEntity toEntity(WaitlistEntry entry) {
    requireNonNull(entry, "waitlistEntry");
    WaitlistEntryEntity row = new WaitlistEntryEntity();
    row.waitlistId = entry.getWaitlistId();
    row.orderId = entry.getOrderId();
    row.userId = entry.getUserId();
    row.eventId = entry.getEventId();
    row.queueNumber = entry.getQueueNumber();
    row.status = entry.getStatus().name();
    row.createdAt = formatRequiredDateTime(entry.getCreatedAt());
    return row;
  }

  public static WaitlistEntry toDomain(WaitlistEntryEntity entity) {
    requireNonNull(entity, "waitlistEntryEntity");
    return new WaitlistEntry(
        entity.waitlistId,
        entity.orderId,
        entity.userId,
        entity.eventId,
        entity.queueNumber,
        parseEnum(WaitlistStatus.class, entity.status, "waitlist.status"),
        parseRequiredDateTime(entity.createdAt, "waitlist.createdAt"));
  }

  public static CommentEntity toEntity(Comment comment) {
    requireNonNull(comment, "comment");
    CommentEntity row = new CommentEntity();
    row.commentId = comment.getCommentId();
    row.eventId = comment.getEventId();
    row.userId = comment.getUserId();
    row.authorUsername = comment.getAuthorUsername();
    row.content = comment.getContent();
    row.createdAt = formatRequiredDateTime(comment.getCreatedAt());
    return row;
  }

  public static Comment toDomain(CommentEntity entity) {
    requireNonNull(entity, "commentEntity");
    return new Comment(
        entity.commentId,
        entity.eventId,
        entity.userId,
        entity.authorUsername,
        entity.content,
        parseRequiredDateTime(entity.createdAt, "comment.createdAt"));
  }

  public static PlatformRuleEntity toEntity(PlatformRule rule) {
    requireNonNull(rule, "platformRule");
    PlatformRuleEntity row = new PlatformRuleEntity();
    row.slotId = PlatformRuleEntity.ACTIVE_RULE_SLOT;
    row.ruleId = rule.getRuleId();
    row.commissionRate = rule.getCommissionRate().toPlainString();
    row.delayPenaltyRate = rule.getDelayPenaltyRate().toPlainString();
    row.cancelPenaltyRate = rule.getCancelPenaltyRate().toPlainString();
    row.tieredRefundRatesSpec = rule.getTieredRefundRatesSpec();
    row.updatedAt = formatRequiredDateTime(rule.getUpdatedAt());
    return row;
  }

  public static PlatformRule toDomain(PlatformRuleEntity entity) {
    requireNonNull(entity, "platformRuleEntity");
    return new PlatformRule(
        entity.ruleId,
        parseBigDecimal(entity.commissionRate, "rule.commissionRate"),
        parseBigDecimal(entity.delayPenaltyRate, "rule.delayPenaltyRate"),
        parseBigDecimal(entity.cancelPenaltyRate, "rule.cancelPenaltyRate"),
        entity.tieredRefundRatesSpec,
        parseRequiredDateTime(entity.updatedAt, "rule.updatedAt"));
  }

  public static EventSettlementEntity toEntity(EventSettlement settlement) {
    requireNonNull(settlement, "eventSettlement");
    EventSettlementEntity row = new EventSettlementEntity();
    row.settlementId = settlement.getSettlementId();
    row.eventId = settlement.getEventId();
    row.organizerId = settlement.getOrganizerId();
    row.grossSales = settlement.getGrossSales().toString();
    row.commissionAmount = settlement.getCommissionAmount().toString();
    row.penaltyAmount = settlement.getPenaltyAmount().toString();
    row.netIncome = settlement.getNetIncome().toString();
    row.settledAt = formatRequiredDateTime(settlement.getSettledAt());
    return row;
  }

  public static EventSettlement toDomain(EventSettlementEntity entity) {
    requireNonNull(entity, "eventSettlementEntity");
    EventSettlement base =
        new EventSettlement(
            entity.settlementId,
            entity.eventId,
            entity.organizerId,
            Money.of(entity.grossSales),
            Money.of(entity.commissionAmount),
            Money.of(entity.penaltyAmount),
            parseRequiredDateTime(entity.settledAt, "settlement.settledAt"));
    return EventSettlement.verifyPersistedNet(base, Money.of(entity.netIncome));
  }

  public static AuditLogEntity toEntity(AuditLog log) {
    requireNonNull(log, "auditLog");
    AuditLogEntity row = new AuditLogEntity();
    row.logId = log.getLogId();
    row.operatorId = log.getOperatorId();
    row.operatorRole = log.getOperatorRole().name();
    row.actionType = log.getActionType().name();
    row.targetObjectId = log.getTargetObjectId();
    row.timestamp = formatRequiredDateTime(log.getTimestamp());
    row.result = log.getResult();
    return row;
  }

  public static AuditLog toDomain(AuditLogEntity entity) {
    requireNonNull(entity, "auditLogEntity");
    return new AuditLog(
        entity.logId,
        entity.operatorId,
        parseEnum(UserRole.class, entity.operatorRole, "auditLog.operatorRole"),
        parseEnum(AuditAction.class, entity.actionType, "auditLog.actionType"),
        entity.targetObjectId,
        parseRequiredDateTime(entity.timestamp, "auditLog.timestamp"),
        entity.result);
  }

  private static String formatRequiredDateTime(LocalDateTime dateTime) {
    return requireNonNull(dateTime, "dateTime").format(PERSISTED_DATE_TIME_FORMAT);
  }

  private static String formatOptionalDateTime(LocalDateTime dateTime) {
    return dateTime == null ? null : formatRequiredDateTime(dateTime);
  }

  private static LocalDateTime parseOptionalDateTime(String raw, String fieldName) {
    if (raw == null || raw.isEmpty()) {
      return null;
    }
    return parseRequiredDateTime(raw, fieldName);
  }

  private static LocalDateTime parseRequiredDateTime(String raw, String fieldName) {
    String clean = requireNonBlank(raw, fieldName);
    try {
      return LocalDateTime.parse(clean);
    } catch (DateTimeParseException ex) {
      throw new ValidationException("Invalid ISO-8601 timestamp for " + fieldName, ex);
    }
  }

  private static BigDecimal parseBigDecimal(String raw, String fieldName) {
    String clean = requireNonBlank(raw, fieldName);
    try {
      return new BigDecimal(clean);
    } catch (NumberFormatException ex) {
      throw new ValidationException("Invalid decimal value for " + fieldName, ex);
    }
  }

  private static <E extends Enum<E>> E parseEnum(
      Class<E> enumType, String raw, String fieldName) {
    String clean = requireNonBlank(raw, fieldName);
    try {
      return Enum.valueOf(enumType, clean);
    } catch (IllegalArgumentException ex) {
      throw new ValidationException("Invalid enum constant '" + clean + "' for " + fieldName, ex);
    }
  }
}
