package com.courseproj.ticketing.simulation;

import static com.courseproj.ticketing.simulation.SimulationFixture.NOW;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.RemainingStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.service.CommentService;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/**
 * Multi-role simulation test suite covering all 16 scenarios in {@code corner_case.md} (#1-#16)
 * with single-factor negative checks and post-failure state preservation assertions.
 */
public class CornerCaseSimulationTest {

  @Test
  public void corner1_exact31Vs30PercentBoundaryAndExpansionBaseline() {
    SimulationFixture env = new SimulationFixture();
    Event ev = env.publish("Boundary 100", NOW.plusDays(10), Money.of("100"), 100, false);
    for (int i = 0; i < 69; i++) {
      env.buyAndPay(env.addParticipant("u" + i), ev.getEventId(), "T-" + i, NOW);
    }
    assertEquals(RemainingStatus.AMPLE, env.singleView().getRemainingStatus());

    env.buyAndPay(env.addParticipant("u69"), ev.getEventId(), "T-69", NOW);
    assertEquals(RemainingStatus.TIGHT, env.singleView().getRemainingStatus());

    for (int i = 70; i < 100; i++) {
      env.buyAndPay(env.addParticipant("u" + i), ev.getEventId(), "T-" + i, NOW);
    }
    assertEquals(RemainingStatus.SOLD_OUT, env.singleView().getRemainingStatus());

    env.events.expandCapacity(env.orgId, ev.getEventId(), 100, NOW);
    assertEquals(RemainingStatus.AMPLE, env.singleView().getRemainingStatus());

    for (Field field : ParticipantEventView.class.getDeclaredFields()) {
      String lower = field.getName().toLowerCase();
      assertFalse(lower.contains("remainingcount"));
      assertFalse(lower.contains("stock"));
      assertFalse(lower.contains("soldcount"));
    }
  }

  @Test
  public void corner2_3_48HourBlockBrokenByDelayAndMixedWaitlistFillAndDeadlineRefund() {
    SimulationFixture env = new SimulationFixture();
    LocalDateTime start = NOW.plusDays(10);
    Event ev = env.publish("Waitlist Gala", start, Money.of("100"), 1, false);
    String buyer = env.addParticipant("buyer");
    String wlA = env.addParticipant("wlA");
    String wlB = env.addParticipant("wlB");
    String wlC = env.addParticipant("wlC");

    Order obuyer = env.buyAndPay(buyer, ev.getEventId(), "TXN-0", NOW);
    Order oa = env.buyAndPay(wlA, ev.getEventId(), "TXN-A", NOW);
    Order ob = env.buyAndPay(wlB, ev.getEventId(), "TXN-B", NOW);
    Order oc = env.buyAndPay(wlC, ev.getEventId(), "TXN-C", NOW);
    assertEquals(OrderMode.WAITLIST, oa.getMode());
    assertThrows(
        RuleViolationException.class,
        () -> env.orders.submitOrder(wlA, ev.getEventId(), true, null, NOW));

    Ticket tbuyer = env.ticketOf(obuyer);
    assertThrows(
        RuleViolationException.class,
        () -> env.orders.refundTicket(buyer, tbuyer.getTicketId(), start.minusHours(24)));
    assertEquals(TicketStatus.UNUSED, env.ticketById(tbuyer.getTicketId()).getStatus());

    env.events.delayEvent(env.orgId, ev.getEventId(), start.plusDays(7), start.minusHours(24));
    assertEquals(
        1, env.db.userRepository().findOrganizerById(env.orgId).orElseThrow().getDelayCount());
    env.orders.refundTicket(buyer, tbuyer.getTicketId(), start.minusHours(23));
    assertEquals(
        Money.of("100.00"),
        env.payGw.findSession(obuyer.getOrderId()).orElseThrow().getRefundedAmount());
    assertEquals(TicketStatus.UNUSED, env.ticketOf(oa).getStatus());
    assertEquals(RemainingStatus.SOLD_OUT, env.singleView().getRemainingStatus());

    env.events.expandCapacity(env.orgId, ev.getEventId(), 1, start.minusHours(20));
    assertEquals(TicketStatus.UNUSED, env.ticketOf(ob).getStatus());
    assertEquals(TicketStatus.WAITLISTING, env.ticketOf(oc).getStatus());

    assertEquals(1, env.waitlists.refundUnfilledWaitlist(ev.getEventId(), start.plusDays(8)));
    assertEquals(TicketStatus.WAITLIST_REFUNDED, env.ticketOf(oc).getStatus());
    assertEquals(
        Money.of("100.00"),
        env.payGw.findSession(oc.getOrderId()).orElseThrow().getRefundedAmount());
  }

  @Test
  public void corner4_5_13_doubleGateScanExpiryCrossEventIsolationAndZeroInspectorPii()
      throws Exception {
    SimulationFixture env = new SimulationFixture();
    LocalDateTime start = NOW.plusDays(10);
    Event evA = env.publish("Sat Show", start, Money.of("100"), 2, false);
    Event evB = env.publish("Sun Show", start, Money.of("100"), 2, false);
    env.events.assignInspector(env.orgId, evA.getEventId(), env.inspId);

    String p1 = env.addParticipant("p1");
    String p2 = env.addParticipant("p2");
    Ticket tA1 = env.ticketOf(env.buyAndPay(p1, evA.getEventId(), "TXN-A1", NOW));
    Ticket tA2 = env.ticketOf(env.buyAndPay(p2, evA.getEventId(), "TXN-A2", NOW));
    Ticket tB = env.ticketOf(env.buyAndPay(p1, evB.getEventId(), "TXN-B1", NOW));

    assertThrows(
        PermissionDeniedException.class,
        () -> env.checkIn.scanAndVerify(env.inspId, evB.getEventId(), tB.getQrCode(), start));
    assertEquals(TicketStatus.UNUSED, env.ticketById(tB.getTicketId()).getStatus());
    assertFalse(
        env.checkIn.scanAndVerify(env.inspId, evA.getEventId(), tB.getQrCode(), start).isValid());
    assertEquals(TicketStatus.UNUSED, env.ticketById(tB.getTicketId()).getStatus());

    env.assertSingleWinnerOnDoubleGateScan(evA.getEventId(), tA1.getQrCode(), start);
    assertFalse(
        env.checkIn.scanAndVerify(env.inspId, evA.getEventId(), tA1.getQrCode(), start).isValid());
    for (Field f : CheckInResultDto.class.getDeclaredFields()) {
      String lower = f.getName().toLowerCase();
      assertFalse(lower.contains("phone"));
      assertFalse(lower.contains("name"));
    }

    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.refundTicket(p1, tA1.getTicketId(), start.minusHours(1)));
    assertEquals(TicketStatus.CHECKED_IN, env.ticketById(tA1.getTicketId()).getStatus());

    assertEquals(1, env.checkIn.expireUncheckedTickets(evA.getEventId(), start.plusDays(1)));
    assertEquals(TicketStatus.EXPIRED, env.ticketById(tA2.getTicketId()).getStatus());
    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.refundTicket(p2, tA2.getTicketId(), start.plusDays(1)));
    assertFalse(
        env.checkIn
            .scanAndVerify(env.inspId, evA.getEventId(), tA2.getQrCode(), start.plusDays(1))
            .isValid());
  }

  @Test
  public void corner6_realNameBuyAndWaitlistOutageAndZeroLocalPiiTraversal() {
    SimulationFixture env = new SimulationFixture();
    LocalDateTime start = NOW.plusDays(10);
    Event evRn = env.publish("RealName X", start, Money.of("100"), 1, true);
    Event evPlain = env.publish("Plain Y", start, Money.of("80"), 2, false);
    String secretToken = "PASS-REALNAME-ID-310101199901018888";
    String p1 = env.auth.register("alice", "13800001111", "P1!", UserRole.PARTICIPANT, secretToken)
        .getUserId();
    String p2 = env.addParticipant("bob");

    env.buyAndPay(p1, evPlain.getEventId(), "TXN-PLAIN", NOW);

    assertThrows(
        AuthenticationException.class,
        () -> env.orders.submitOrder(p1, evRn.getEventId(), true, "INVALID-ID", NOW));
    assertEquals(0, env.db.eventRepository().findById(evRn.getEventId()).orElseThrow()
        .getReservedCount());

    env.buyAndPayWithToken(p1, evRn.getEventId(), secretToken, "TXN-RN-BUY", NOW);

    // Sold-out waitlist MUST also enforce third-party real-name verification (Corner #6)
    assertThrows(
        AuthenticationException.class,
        () -> env.orders.submitOrder(p2, evRn.getEventId(), true, "INVALID-WL", NOW));
    env.authGw.markEndpointUnreachable("https://org-auth.mock/verify");
    assertThrows(
        AuthenticationException.class,
        () -> env.orders.submitOrder(p2, evRn.getEventId(), true, secretToken, NOW));
    env.authGw.restoreEndpoint("https://org-auth.mock/verify");
    assertTrue(env.db.orderRepository().findByUserAndStatus(p2, OrderStatus.PENDING).isEmpty());

    env.buyAndPayWithToken(p2, evRn.getEventId(), secretToken, "TXN-RN-WL", NOW);

    for (Order o : env.db.orderRepository().findAll()) {
      assertFalse(o.toString().contains(secretToken));
      assertNotEquals(secretToken, o.getTransactionId());
    }
    for (Ticket t : env.db.ticketRepository().findByEventId(evRn.getEventId())) {
      assertNotEquals(secretToken, t.getQrCode());
    }
    for (AuditLog log : env.db.auditLogRepository().query(AuditLogFilter.all())) {
      assertFalse(log.getResult().contains(secretToken));
      assertFalse(log.getTargetObjectId().contains(secretToken));
    }
    UserAccount storedUser = env.db.userRepository().findById(p1).orElseThrow();
    assertEquals("alice", storedUser.getUsername());
    assertEquals("13800001111", storedUser.getPhone());
  }

  @Test
  public void corner7_fiveSingleFactorOrganizerViolationsAndDesensitizedStats() {
    SimulationFixture env = new SimulationFixture();
    LocalDateTime start = NOW.plusDays(10);
    Event ev = env.publish("Hot Show", start, Money.of("100"), 10, false);
    for (int i = 0; i < 6; i++) {
      env.buyAndPay(env.addParticipant("b" + i), ev.getEventId(), "TX-" + i, NOW);
    }

    // 1. Single-factor: raise price on PUBLISHED (leaving capacity unchanged at 10)
    EventDetail sameDetail = new EventDetail("Live", List.of("a.png"), "", "Consent", "Hall");
    assertThrows(
        RuleViolationException.class,
        () ->
            env.events.updateDraft(
                env.orgId,
                ev.getEventId(),
                EventDraftCommand.standard(
                    "Hot Show", start, NOW, Money.of("200"), 10, sameDetail)));
    assertEquals(
        Money.of("100.00"),
        env.db.eventRepository().findById(ev.getEventId()).orElseThrow().getPrice());

    // 2. Single-factor: non-positive / negative capacity expansion attempt on PUBLISHED
    assertThrows(
        ValidationException.class,
        () -> env.events.expandCapacity(env.orgId, ev.getEventId(), -5, NOW));
    assertEquals(
        10, env.db.eventRepository().findById(ev.getEventId()).orElseThrow().getMaxCapacity());

    env.checkIn.expireUncheckedTickets(ev.getEventId(), start.plusDays(1));
    String buyer0 = env.db.userRepository().findByUsername("b0").orElseThrow().getUserId();
    env.comments.postComment(buyer0, ev.getEventId(), "Honest critical review", start.plusDays(1));

    // 3 & 4. No comment deletion API + single-factor organizer fake official comment blocked
    for (Method m : CommentService.class.getDeclaredMethods()) {
      assertFalse(m.getName().toLowerCase().contains("delete"));
    }
    assertThrows(
        PermissionDeniedException.class,
        () ->
            env.comments.postComment(
                env.orgId, ev.getEventId(), "Official 5-star praise", start.plusDays(1)));
    assertEquals(1, env.comments.listComments(ev.getEventId()).size());

    // 5. Desensitized stats contain daily sales & counts, zero buyer name or phone fields
    OrganizerStatsDto stats =
        env.settlement.viewDesensitizedStats(env.orgId, ev.getEventId(), start.plusDays(1));
    assertEquals(6, stats.activeParticipantCount());
    assertEquals(Integer.valueOf(6), stats.salesCountByDate().get(NOW.toLocalDate()));
    for (Field f : OrganizerStatsDto.class.getDeclaredFields()) {
      String lower = f.getName().toLowerCase();
      assertFalse(lower.contains("phone"));
      assertFalse(lower.contains("name"));
    }
  }

  @Test
  public void corner8_delayThenCancelStackedPenaltyFullRefundsAndBigDecimalSettlement() {
    SimulationFixture env = new SimulationFixture();
    assertThrows(
        ValidationException.class,
        () ->
            new PlatformRule(
                "BAD",
                new BigDecimal("0.085"),
                new BigDecimal("0.10"),
                new BigDecimal("0.05"),
                DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                NOW));

    env.settlement.configureRules(
        env.adminId,
        new PlatformRule(
            "R85",
            new BigDecimal("0.085"),
            new BigDecimal("0.05"),
            new BigDecimal("0.15"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW));

    LocalDateTime start = NOW.plusDays(10);
    Event ev = env.publish("Precision Show", start, Money.of("99.90"), 2, false);
    env.events.assignInspector(env.orgId, ev.getEventId(), env.inspId);
    String p1 = env.addParticipant("p1");
    String p2 = env.addParticipant("p2");
    String pWl = env.addParticipant("pWl");
    Order o1 = env.buyAndPay(p1, ev.getEventId(), "TX-81", NOW);
    Order o2 = env.buyAndPay(p2, ev.getEventId(), "TX-82", NOW);
    Order oWl = env.buyAndPay(pWl, ev.getEventId(), "TX-8W", NOW);
    String issuedQr = env.ticketOf(o1).getQrCode();

    // Target pool = 99.90 * 2 = 199.80; 5% delay = 9.99; 15% cancel = 29.97; stacked = 39.96
    env.events.delayEvent(env.orgId, ev.getEventId(), start.plusDays(7), NOW.plusHours(1));
    Event canceled = env.events.cancelEvent(env.orgId, ev.getEventId(), NOW.plusHours(2));
    assertEquals(EventStatus.CANCELED, canceled.getStatus());
    assertEquals(Money.of("39.96"), canceled.calculateTriggeredPenalty());
    assertEquals(TicketStatus.REFUNDED, env.ticketOf(o1).getStatus());
    assertEquals(TicketStatus.REFUNDED, env.ticketOf(o2).getStatus());
    assertEquals(TicketStatus.REFUNDED, env.ticketOf(oWl).getStatus());
    assertEquals(Money.ZERO, env.payGw.getEscrowBalance());

    assertFalse(
        env.checkIn.scanAndVerify(env.inspId, ev.getEventId(), issuedQr, start.plusDays(7))
            .isValid());
    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.submitOrder(env.addParticipant("late"), ev.getEventId(), true, null, NOW));
    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.events.expandCapacity(env.orgId, ev.getEventId(), 5, NOW.plusHours(3)));

    EventSettlement settled =
        env.settlement.settleEventFunds(env.adminId, ev.getEventId(), NOW.plusHours(4));
    assertEquals(Money.ZERO, settled.getGrossSales());
    assertEquals(Money.of("39.96"), settled.getPenaltyAmount());
    assertEquals(Money.of("-39.96"), settled.getNetIncome());
  }

  @Test
  public void corner9_14_15_16_reviewGatesRateSnapshotsTimedAuditAndAllCommentRoles() {
    SimulationFixture env = new SimulationFixture();
    env.settlement.configureRules(
        env.adminId,
        new PlatformRule(
            "R8",
            new BigDecimal("0.08"),
            new BigDecimal("0.05"),
            new BigDecimal("0.15"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW));

    LocalDateTime start = NOW.plusDays(10);
    EventDetail det = new EventDetail("Desc", List.of("a.png"), "", "Consent", "Hall");
    Event draftM =
        env.events.createDraft(
            env.orgId,
            EventDraftCommand.standard("Show M", start, NOW.plusHours(2), Money.of("100"), 1, det));
    String pCheck = env.addParticipant("pCheck");
    String pRefund = env.addParticipant("pRefund");
    String pUnfilledWl = env.addParticipant("pWl");

    // Corner #9: DRAFT, PENDING_REVIEW, REJECTED invisible & unbuyable; pre-sale & no-consent
    assertTrue(env.events.searchEventsForParticipant(EventSearchCriteria.allPublished()).isEmpty());
    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.submitOrder(pCheck, draftM.getEventId(), true, null, NOW.plusHours(3)));
    env.events.submitForAudit(env.orgId, draftM.getEventId());
    env.events.auditEvent(env.adminId, draftM.getEventId(), false);
    assertTrue(env.events.searchEventsForParticipant(EventSearchCriteria.allPublished()).isEmpty());
    env.events.updateDraft(
        env.orgId,
        draftM.getEventId(),
        EventDraftCommand.standard("Show M", start, NOW.plusHours(2), Money.of("100"), 1, det));
    env.events.submitForAudit(env.orgId, draftM.getEventId());
    env.events.auditEvent(env.adminId, draftM.getEventId(), true);
    env.events.assignInspector(env.orgId, draftM.getEventId(), env.inspId);

    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.submitOrder(pCheck, draftM.getEventId(), true, null, NOW.plusHours(1)));
    assertThrows(
        ValidationException.class,
        () -> env.orders.submitOrder(pCheck, draftM.getEventId(), false, null, NOW.plusHours(2)));

    // Corner #14: hike global commission to 12%, then submit & publish Show N
    env.settlement.configureRules(
        env.adminId,
        new PlatformRule(
            "R12",
            new BigDecimal("0.12"),
            new BigDecimal("0.08"),
            new BigDecimal("0.20"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW.plusHours(1)));
    Event showN = env.publish("Show N", start, Money.of("100"), 1, false);

    verifySnapshotsCommentsAndTimedAudit(
        env, draftM.getEventId(), showN.getEventId(), start, pCheck, pRefund, pUnfilledWl);
  }

  private static void verifySnapshotsCommentsAndTimedAudit(
      SimulationFixture env,
      String idM,
      String idN,
      LocalDateTime start,
      String pCheck,
      String pRefund,
      String pUnfilledWl) {
    LocalDateTime saleTime = NOW.plusHours(2);
    Ticket tRef = env.ticketOf(env.buyAndPay(pRefund, idM, "TX-REF", saleTime));
    env.orders.refundTicket(pRefund, tRef.getTicketId(), saleTime.plusHours(1));
    Ticket tCheck = env.ticketOf(env.buyAndPay(pCheck, idM, "TX-CHK", saleTime.plusHours(2)));
    env.buyAndPay(pUnfilledWl, idM, "TX-WL-UNF", saleTime.plusHours(2));
    env.buyAndPay(pCheck, idN, "TX-N1", saleTime.plusHours(2));

    env.checkIn.scanAndVerify(env.inspId, idM, tCheck.getQrCode(), start);
    assertThrows(
        RuleViolationException.class,
        () -> env.comments.postComment(pCheck, idM, "Early", start));

    LocalDateTime after = start.plusDays(1);
    env.waitlists.refundUnfilledWaitlist(idM, after);
    env.checkIn.expireUncheckedTickets(idM, after);
    env.checkIn.expireUncheckedTickets(idN, after);

    // Corner #16: REFUNDED, WAITLIST_REFUNDED, and blank comments all rejected singly
    assertThrows(
        RuleViolationException.class,
        () -> env.comments.postComment(pRefund, idM, "Was refunded", after));
    assertThrows(
        RuleViolationException.class,
        () -> env.comments.postComment(pUnfilledWl, idM, "Waitlist unfilled", after));
    assertThrows(
        ValidationException.class,
        () -> env.comments.postComment(pCheck, idM, "  \u3000\n ", after));
    assertTrue(env.comments.listComments(idM).isEmpty());
    Comment ok = env.comments.postComment(pCheck, idM, "Great!", after);
    assertEquals("pCheck", ok.getAuthorUsername());

    // Corner #14: Show M settled at 8% (8.00), Show N settled at 12% (12.00)
    EventSettlement setM = env.settlement.settleEventFunds(env.adminId, idM, after.plusHours(1));
    EventSettlement setN = env.settlement.settleEventFunds(env.adminId, idN, after.plusHours(1));
    assertEquals(Money.of("8.00"), setM.getCommissionAmount());
    assertEquals(Money.of("12.00"), setN.getCommissionAmount());

    // Corner #15: sensitive query + time-windowed AuditLogFilter
    LocalDateTime qTime = after.plusHours(2);
    env.settlement.adminQueryEventTickets(env.adminId, idM, qTime);
    assertEquals(
        1,
        env.settlement
            .queryAuditLogs(
                env.adminId,
                new AuditLogFilter(
                    qTime.minusMinutes(1),
                    qTime.plusMinutes(1),
                    env.adminId,
                    AuditAction.ADMIN_QUERY_SENSITIVE))
            .size());
  }

  @Test
  public void corner10_11_12_twoHundredThreadRushResaleLateCallbackAndConcurrentRefund()
      throws Exception {
    SimulationFixture env = new SimulationFixture();
    Event ev = env.publish("Rush 200", NOW.plusDays(10), Money.of("100"), 5, false);
    int threads = 200;
    List<String> buyers = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      buyers.add(env.addParticipant("r" + i));
    }
    env.runConcurrentRush(ev.getEventId(), buyers, 5);

    Set<String> ids = new HashSet<>();
    Set<String> seats = new HashSet<>();
    List<Ticket> issued = env.db.ticketRepository().findByEventId(ev.getEventId());
    for (Ticket t : issued) {
      assertTrue(ids.add(t.getTicketId()));
      assertTrue(seats.add(t.getSeatNumber()));
    }
    assertEquals(5, issued.size());

    // Corner #12 concurrent duplicate refund + Corner #10 201st buyer resale (0 undersell)
    Ticket firstTicket = issued.get(0);
    assertEquals(1, env.runConcurrentDuplicateRefund(firstTicket));
    String buyer201 = env.addParticipant("r201");
    Order resale = env.buyAndPay(buyer201, ev.getEventId(), "TXN-201", NOW.plusMinutes(5));
    assertEquals(OrderMode.BUY, resale.getMode());
    assertEquals(
        5, env.db.eventRepository().findById(ev.getEventId()).orElseThrow().getSoldCount());

    // Corner #11 + #12: duplicate pending click blocked, timeout sweep + resale + 2x late callback
    SimulationFixture race = new SimulationFixture();
    Event raceEv = race.publish("Race", NOW.plusDays(10), Money.of("100"), 1, false);
    String uA = race.addParticipant("uA");
    String uB = race.addParticipant("uB");
    Order oA = race.orders.submitOrder(uA, raceEv.getEventId(), true, null, NOW);
    assertThrows(
        RuleViolationException.class,
        () -> race.orders.submitOrder(uA, raceEv.getEventId(), true, null, NOW));
    assertEquals(1, race.orders.sweepExpiredOrders(oA.getExpiresAt()));
    Order oB = race.buyAndPay(uB, raceEv.getEventId(), "TX-UB", oA.getExpiresAt());
    race.orders.onPaymentSuccess(oA.getOrderId(), "TX-LATE", oA.getExpiresAt().plusSeconds(1));
    race.orders.onPaymentSuccess(oA.getOrderId(), "TX-LATE", oA.getExpiresAt().plusSeconds(2));
    assertEquals(
        OrderStatus.REFUNDED,
        race.db.orderRepository().findById(oA.getOrderId()).orElseThrow().getStatus());
    assertEquals(TicketStatus.UNUSED, race.ticketOf(oB).getStatus());
    assertEquals(Money.of("100.00"), race.payGw.getEscrowBalance());
  }
}
