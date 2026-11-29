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
    UserEntity.AccountColumns account =
        new UserEntity.AccountColumns(
            user.getUsername(),
            user.getPasswordHash(),
            user.getPhone(),
            user.getRole().name(),
            user.isRealNameVerified());
    UserEntity.ProfileColumns profile = buildUserProfileColumns(user);
    return new UserEntity(user.getUserId(), account, profile);
  }

  private static UserEntity.ProfileColumns buildUserProfileColumns(UserAccount user) {
    return switch (user.getRole()) {
      case PARTICIPANT -> {
        if (!(user instanceof Participant participant)) {
          throw new ValidationException("PARTICIPANT role requires Participant instance");
        }
        yield new UserEntity.ProfileColumns(
            formatRequiredDateTime(participant.getRegisteredAt()), 0, null, null, null);
      }
      case ORGANIZER -> {
        if (!(user instanceof Organizer organizer)) {
          throw new ValidationException("ORGANIZER role requires Organizer instance");
        }
        yield new UserEntity.ProfileColumns(
            null,
            organizer.getDelayCount(),
            organizer.getTotalSettledIncome().toString(),
            null,
            null);
      }
      case INSPECTOR -> {
        if (!(user instanceof Inspector inspector)) {
          throw new ValidationException("INSPECTOR role requires Inspector instance");
        }
        yield new UserEntity.ProfileColumns(
            null,
            0,
            null,
            inspector.getDeviceId(),
            encodeStringList(inspector.getAuthorizedEventIds()));
      }
      case ADMIN -> {
        if (!(user instanceof PlatformAdmin)) {
          throw new ValidationException("ADMIN role requires PlatformAdmin instance");
        }
        yield new UserEntity.ProfileColumns(null, 0, null, null, null);
      }
    };
  }

  public static UserAccount toDomain(UserEntity entity) {
    requireNonNull(entity, "userEntity");
    UserEntity.AccountColumns acc = requireNonNull(entity.getAccount(), "account");
    UserEntity.ProfileColumns prof = requireNonNull(entity.getProfile(), "profile");
    UserRole role = parseEnum(UserRole.class, acc.getRole(), "user.role");
    verifyCleanRoleProfileColumns(role, prof);
    return switch (role) {
      case PARTICIPANT ->
          new Participant(
              entity.getUserId(),
              acc.getUsername(),
              acc.getPasswordHash(),
              acc.getPhone(),
              acc.isRealNameVerified(),
              parseRequiredDateTime(prof.getRegisteredAt(), "participant.registeredAt"));
      case ORGANIZER ->
          new Organizer(
              entity.getUserId(),
              acc.getUsername(),
              acc.getPasswordHash(),
              acc.getPhone(),
              acc.isRealNameVerified(),
              prof.getOrganizerDelayCount(),
              Money.of(
                  requireNonBlank(prof.getOrganizerSettledIncome(), "organizerSettledIncome")));
      case INSPECTOR -> {
        if (!acc.isRealNameVerified()) {
          throw new ValidationException("Persisted INSPECTOR must have realNameVerified=true");
        }
        yield new Inspector(
            entity.getUserId(),
            acc.getUsername(),
            acc.getPasswordHash(),
            acc.getPhone(),
            prof.getInspectorDeviceId(),
            decodeStringList(prof.getInspectorAuthorizedEvents(), "inspectorAuthorizedEvents"));
      }
      case ADMIN -> {
        if (!acc.isRealNameVerified()) {
          throw new ValidationException("Persisted ADMIN must have realNameVerified=true");
        }
        yield new PlatformAdmin(
            entity.getUserId(), acc.getUsername(), acc.getPasswordHash(), acc.getPhone());
      }
    };
  }

  private static void verifyCleanRoleProfileColumns(
      UserRole role, UserEntity.ProfileColumns prof) {
    boolean clean =
        switch (role) {
          case PARTICIPANT ->
              prof.getOrganizerDelayCount() == 0
                  && prof.getOrganizerSettledIncome() == null
                  && prof.getInspectorDeviceId() == null
                  && prof.getInspectorAuthorizedEvents() == null;
          case ORGANIZER ->
              prof.getRegisteredAt() == null
                  && prof.getInspectorDeviceId() == null
                  && prof.getInspectorAuthorizedEvents() == null;
          case INSPECTOR ->
              prof.getRegisteredAt() == null
                  && prof.getOrganizerDelayCount() == 0
                  && prof.getOrganizerSettledIncome() == null;
          case ADMIN ->
              prof.getRegisteredAt() == null
                  && prof.getOrganizerDelayCount() == 0
                  && prof.getOrganizerSettledIncome() == null
                  && prof.getInspectorDeviceId() == null
                  && prof.getInspectorAuthorizedEvents() == null;
        };
    if (!clean) {
      throw new ValidationException("Corrupted cross-role profile columns for role " + role);
    }
  }

  public static EventEntity toEntity(Event event) {
    requireNonNull(event, "event");
    EventSnapshot snap = event.toSnapshot();
    EventEntity.ScheduleColumns schedule =
        new EventEntity.ScheduleColumns(
            snap.getTitle(),
            formatOptionalDateTime(snap.getEventTime()),
            formatOptionalDateTime(snap.getSaleStartTime()),
            snap.getPrice().toString(),
            snap.getStatus().name());
    EventEntity.InventoryColumns inventory =
        new EventEntity.InventoryColumns(
            snap.getMaxCapacity(),
            snap.getSoldCount(),
            snap.getReservedCount(),
            snap.getEventDelayCount(),
            snap.getCanceledSoldCount(),
            snap.isCanceledFromPublished());
    EventEntity.GovernanceColumns governance =
        new EventEntity.GovernanceColumns(
            snap.isRequireRealName(),
            snap.getThirdPartyAuthApi(),
            snap.getCommissionRateSnapshot().toPlainString(),
            snap.getDelayPenaltyRateSnapshot().toPlainString(),
            snap.getCancelPenaltyRateSnapshot().toPlainString(),
            snap.getAccruedPenalty().toString());
    EventDetail detailObj = snap.getDetail();
    EventEntity.DetailColumns detail =
        detailObj == null
            ? new EventEntity.DetailColumns(false, null, null, null, null, null)
            : new EventEntity.DetailColumns(
                true,
                detailObj.getDescription(),
                encodeStringList(detailObj.getImageUrls()),
                detailObj.getVideoUrl(),
                detailObj.getInformedConsentText(),
                detailObj.getSeatLayoutInfo());
    return new EventEntity(
        snap.getEventId(), snap.getOrganizerId(), schedule, inventory, governance, detail);
  }

  public static Event toDomain(EventEntity entity) {
    requireNonNull(entity, "eventEntity");
    EventEntity.ScheduleColumns sched = requireNonNull(entity.getSchedule(), "schedule");
    EventEntity.InventoryColumns inv = requireNonNull(entity.getInventory(), "inventory");
    EventEntity.GovernanceColumns gov = requireNonNull(entity.getGovernance(), "governance");
    EventEntity.DetailColumns det = requireNonNull(entity.getDetail(), "detail");
    EventDetail detailObj = rehydrateEventDetail(det);
    EventSnapshot snapshot =
        EventSnapshot.builder()
            .eventId(entity.getEventId())
            .organizerId(entity.getOrganizerId())
            .title(sched.getTitle())
            .eventTime(parseOptionalDateTime(sched.getEventTime(), "event.eventTime"))
            .saleStartTime(parseOptionalDateTime(sched.getSaleStartTime(), "event.saleStartTime"))
            .price(Money.of(sched.getPrice()))
            .maxCapacity(inv.getMaxCapacity())
            .soldCount(inv.getSoldCount())
            .reservedCount(inv.getReservedCount())
            .status(parseEnum(EventStatus.class, sched.getStatus(), "event.status"))
            .eventDelayCount(inv.getEventDelayCount())
            .canceledSoldCount(inv.getCanceledSoldCount())
            .canceledFromPublished(inv.isCanceledFromPublished())
            .accruedPenalty(Money.of(gov.getAccruedPenalty()))
            .requireRealName(gov.isRequireRealName())
            .thirdPartyAuthApi(gov.getThirdPartyAuthApi())
            .rateSnapshots(
                parseBigDecimal(gov.getCommissionRateSnapshot(), "commissionRateSnapshot"),
                parseBigDecimal(gov.getDelayPenaltyRateSnapshot(), "delayPenaltyRateSnapshot"),
                parseBigDecimal(gov.getCancelPenaltyRateSnapshot(), "cancelPenaltyRateSnapshot"))
            .detail(detailObj)
            .build();
    return Event.rehydrate(snapshot);
  }

  private static EventDetail rehydrateEventDetail(EventEntity.DetailColumns det) {
    if (!det.isHasDetail()) {
      if (det.getDescription() != null
          || det.getEncodedImageUrls() != null
          || det.getVideoUrl() != null
          || det.getInformedConsentText() != null
          || det.getSeatLayoutInfo() != null) {
        throw new ValidationException("Corrupted event detail columns when hasDetail=false");
      }
      return null;
    }
    return new EventDetail(
        det.getDescription(),
        decodeStringList(det.getEncodedImageUrls(), "event.imageUrls"),
        det.getVideoUrl(),
        det.getInformedConsentText(),
        det.getSeatLayoutInfo());
  }

  public static OrderEntity toEntity(Order order) {
    requireNonNull(order, "order");
    OrderEntity.PaymentColumns payment =
        new OrderEntity.PaymentColumns(
            order.getMode().name(),
            order.getAmount().toString(),
            order.getStatus().name(),
            formatRequiredDateTime(order.getCreatedAt()),
            formatRequiredDateTime(order.getExpiresAt()),
            order.getTransactionId());
    return new OrderEntity(order.getOrderId(), order.getUserId(), order.getEventId(), payment);
  }

  public static Order toDomain(OrderEntity entity) {
    requireNonNull(entity, "orderEntity");
    OrderEntity.PaymentColumns pay = requireNonNull(entity.getPayment(), "payment");
    return Order.rehydrate(
        Order.PersistedState.builder()
            .orderId(entity.getOrderId())
            .userId(entity.getUserId())
            .eventId(entity.getEventId())
            .mode(parseEnum(OrderMode.class, pay.getMode(), "order.mode"))
            .amount(Money.of(pay.getAmount()))
            .status(parseEnum(OrderStatus.class, pay.getStatus(), "order.status"))
            .createdAt(parseRequiredDateTime(pay.getCreatedAt(), "order.createdAt"))
            .expiresAt(parseRequiredDateTime(pay.getExpiresAt(), "order.expiresAt"))
            .transactionId(pay.getTransactionId())
            .build());
  }

  public static TicketEntity toEntity(Ticket ticket) {
    requireNonNull(ticket, "ticket");
    TicketEntity.CredentialColumns cred =
        new TicketEntity.CredentialColumns(
            ticket.getSeatNumber(),
            ticket.getQrCode(),
            formatRequiredDateTime(ticket.getPurchaseTime()),
            ticket.getPaidAmount().toString(),
            ticket.getStatus().name());
    return new TicketEntity(
        ticket.getTicketId(), ticket.getOrderId(), ticket.getEventId(), ticket.getUserId(), cred);
  }

  public static Ticket toDomain(TicketEntity entity) {
    requireNonNull(entity, "ticketEntity");
    TicketEntity.CredentialColumns cred = requireNonNull(entity.getCredential(), "credential");
    return Ticket.rehydrate(
        Ticket.PersistedState.builder()
            .ticketId(entity.getTicketId())
            .orderId(entity.getOrderId())
            .eventId(entity.getEventId())
            .userId(entity.getUserId())
            .seatNumber(cred.getSeatNumber())
            .qrCode(cred.getQrCode())
            .purchaseTime(parseRequiredDateTime(cred.getPurchaseTime(), "ticket.purchaseTime"))
            .paidAmount(Money.of(cred.getPaidAmount()))
            .status(parseEnum(TicketStatus.class, cred.getStatus(), "ticket.status"))
            .build());
  }

  public static WaitlistEntryEntity toEntity(WaitlistEntry entry) {
    requireNonNull(entry, "waitlistEntry");
    return new WaitlistEntryEntity(
        entry.getWaitlistId(),
        entry.getOrderId(),
        entry.getUserId(),
        entry.getEventId(),
        entry.getQueueNumber(),
        entry.getStatus().name(),
        formatRequiredDateTime(entry.getCreatedAt()));
  }

  public static WaitlistEntry toDomain(WaitlistEntryEntity entity) {
    requireNonNull(entity, "waitlistEntryEntity");
    return new WaitlistEntry(
        entity.getWaitlistId(),
        entity.getOrderId(),
        entity.getUserId(),
        entity.getEventId(),
        entity.getQueueNumber(),
        parseEnum(WaitlistStatus.class, entity.getStatus(), "waitlist.status"),
        parseRequiredDateTime(entity.getCreatedAt(), "waitlist.createdAt"));
  }

  public static CommentEntity toEntity(Comment comment) {
    requireNonNull(comment, "comment");
    return new CommentEntity(
        comment.getCommentId(),
        comment.getEventId(),
        comment.getUserId(),
        comment.getAuthorUsername(),
        comment.getContent(),
        formatRequiredDateTime(comment.getCreatedAt()));
  }

  public static Comment toDomain(CommentEntity entity) {
    requireNonNull(entity, "commentEntity");
    return new Comment(
        entity.getCommentId(),
        entity.getEventId(),
        entity.getUserId(),
        entity.getAuthorUsername(),
        entity.getContent(),
        parseRequiredDateTime(entity.getCreatedAt(), "comment.createdAt"));
  }

  public static PlatformRuleEntity toEntity(PlatformRule rule) {
    requireNonNull(rule, "platformRule");
    return new PlatformRuleEntity(
        PlatformRuleEntity.ACTIVE_RULE_SLOT,
        rule.getRuleId(),
        rule.getCommissionRate().toPlainString(),
        rule.getDelayPenaltyRate().toPlainString(),
        rule.getCancelPenaltyRate().toPlainString(),
        rule.getTieredRefundRatesSpec(),
        formatRequiredDateTime(rule.getUpdatedAt()));
  }

  public static PlatformRule toDomain(PlatformRuleEntity entity) {
    requireNonNull(entity, "platformRuleEntity");
    return new PlatformRule(
        entity.getRuleId(),
        parseBigDecimal(entity.getCommissionRate(), "rule.commissionRate"),
        parseBigDecimal(entity.getDelayPenaltyRate(), "rule.delayPenaltyRate"),
        parseBigDecimal(entity.getCancelPenaltyRate(), "rule.cancelPenaltyRate"),
        entity.getTieredRefundRatesSpec(),
        parseRequiredDateTime(entity.getUpdatedAt(), "rule.updatedAt"));
  }

  public static EventSettlementEntity toEntity(EventSettlement settlement) {
    requireNonNull(settlement, "eventSettlement");
    return new EventSettlementEntity(
        settlement.getSettlementId(),
        settlement.getEventId(),
        settlement.getOrganizerId(),
        settlement.getGrossSales().toString(),
        settlement.getCommissionAmount().toString(),
        settlement.getPenaltyAmount().toString(),
        settlement.getNetIncome().toString(),
        formatRequiredDateTime(settlement.getSettledAt()));
  }

  public static EventSettlement toDomain(EventSettlementEntity entity) {
    requireNonNull(entity, "eventSettlementEntity");
    EventSettlement base =
        new EventSettlement(
            entity.getSettlementId(),
            entity.getEventId(),
            entity.getOrganizerId(),
            Money.of(entity.getGrossSales()),
            Money.of(entity.getCommissionAmount()),
            Money.of(entity.getPenaltyAmount()),
            parseRequiredDateTime(entity.getSettledAt(), "settlement.settledAt"));
    return EventSettlement.verifyPersistedNet(base, Money.of(entity.getNetIncome()));
  }

  public static AuditLogEntity toEntity(AuditLog log) {
    requireNonNull(log, "auditLog");
    return new AuditLogEntity(
        log.getLogId(),
        log.getOperatorId(),
        log.getOperatorRole().name(),
        log.getActionType().name(),
        log.getTargetObjectId(),
        formatRequiredDateTime(log.getTimestamp()),
        log.getResult());
  }

  public static AuditLog toDomain(AuditLogEntity entity) {
    requireNonNull(entity, "auditLogEntity");
    return new AuditLog(
        entity.getLogId(),
        entity.getOperatorId(),
        parseEnum(UserRole.class, entity.getOperatorRole(), "auditLog.operatorRole"),
        parseEnum(AuditAction.class, entity.getActionType(), "auditLog.actionType"),
        entity.getTargetObjectId(),
        parseRequiredDateTime(entity.getTimestamp(), "auditLog.timestamp"),
        entity.getResult());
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
