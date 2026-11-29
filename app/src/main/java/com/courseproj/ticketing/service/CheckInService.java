package com.courseproj.ticketing.service;

import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import java.time.LocalDateTime;

/**
 * Atomic single-use QR check-in verification and absent ticket expiration service corresponding
 * to UML {@code CheckInService} (REQ-012 / REQ-020).
 */
public class CheckInService {
  /**
   * Atomically verifies a scanned ticket QR code for an authorized event.
   * Guarantees that concurrent multi-gate scans of the same QR code yield {@code valid = true}
   * at most once, never leaks buyer PII, and never mutates tickets belonging to other events.
   *
   * @param inspectorUserId acting inspector user ID
   * @param eventId event currently being checked at the gate
   * @param qrCode scanned QR code payload
   * @param now scan timestamp
   * @return desensitized CheckInResultDto containing valid/invalid flag
   * @throws PermissionDeniedException if caller is not an INSPECTOR or not authorized for eventId
   */
  public CheckInResultDto scanAndVerify(
      String inspectorUserId, String eventId, String qrCode, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Marks all remaining UNUSED tickets as EXPIRED without refund once the event check-in window
   * has elapsed (REQ-006 / REQ-012).
   *
   * @param eventId target event ID
   * @param now current reference timestamp past check-in window
   * @return number of absent tickets transitioned to EXPIRED
   */
  public int expireUncheckedTickets(String eventId, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }
}
