package com.courseproj.ticketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.Test;

/** Verifies JUnit 4, Java 17 syntax, and java.time / BigDecimal toolchain execution. */
public class ToolchainSanityTest {
  @Test
  public void javaToolchainWorks() {
    var amount = new BigDecimal("199.00");
    LocalDateTime now = LocalDateTime.of(2026, 11, 29, 10, 0);
    assertEquals(new BigDecimal("199.00"), amount);
    assertNotNull(now);
  }
}
