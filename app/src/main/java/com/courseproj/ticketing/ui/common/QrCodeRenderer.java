package com.courseproj.ticketing.ui.common;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import android.graphics.Bitmap;
import android.graphics.Color;
import com.courseproj.ticketing.exception.ValidationException;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

/**
 * Utility rendering unique ticket verification tokens into ZXing QR code bitmaps (REQ-005).
 */
public final class QrCodeRenderer {
  /** Maximum permitted square pixel dimension preventing 32-bit multiplication overflow or OOM. */
  public static final int MAX_QR_SIZE_PX = 2048;

  private QrCodeRenderer() {
    throw new UnsupportedOperationException("Utility class");
  }

  /**
   * Encodes a non-blank ticket QR payload string into a square Android Bitmap.
   *
   * @param qrPayload unique ticket verification token
   * @param sizePx target square width and height in pixels (1..2048)
   * @return rendered QR code Bitmap
   * @throws ValidationException if qrPayload is blank or sizePx is outside [1, 2048]
   */
  public static Bitmap renderQrBitmap(String qrPayload, int sizePx) {
    String cleanPayload = requireNonBlank(qrPayload, "qrPayload");
    if (sizePx <= 0 || sizePx > MAX_QR_SIZE_PX) {
      throw new ValidationException("sizePx must be between 1 and " + MAX_QR_SIZE_PX);
    }
    try {
      BitMatrix matrix =
          new QRCodeWriter().encode(cleanPayload, BarcodeFormat.QR_CODE, sizePx, sizePx);
      int[] pixels = new int[sizePx * sizePx];
      for (int y = 0; y < sizePx; y++) {
        int offset = y * sizePx;
        for (int x = 0; x < sizePx; x++) {
          pixels[offset + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
        }
      }
      Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
      bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx);
      return bitmap;
    } catch (WriterException ex) {
      throw new ValidationException("Failed to encode QR payload", ex);
    }
  }
}
