package com.courseproj.ticketing.ui.common;

import android.graphics.Bitmap;
import com.courseproj.ticketing.exception.ValidationException;

/**
 * Utility rendering unique ticket verification tokens into ZXing QR code bitmaps (REQ-005).
 */
public final class QrCodeRenderer {
  private QrCodeRenderer() {
    throw new UnsupportedOperationException("Utility class");
  }

  /**
   * Encodes a non-blank ticket QR payload string into a square Android Bitmap.
   *
   * @param qrPayload unique ticket verification token
   * @param sizePx target square width and height in pixels (> 0)
   * @return rendered QR code Bitmap
   * @throws ValidationException if qrPayload is blank or sizePx <= 0
   */
  public static Bitmap renderQrBitmap(String qrPayload, int sizePx) {
    throw new UnsupportedOperationException("Contract stub");
  }
}
