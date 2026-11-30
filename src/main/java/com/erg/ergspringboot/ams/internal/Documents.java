package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;

/** Type from the bytes (never from the declared content type) for documents that go to Drive: PDF, JPEG or PNG, up to 10 MB. */
final class Documents {

    static final int MAX_BYTES = 10 * 1024 * 1024;

    private Documents() {}

    record Kind(String mime, String extension) {}

    static Kind check(byte[] b) {
        if (b == null || b.length == 0) throw AmsException.invalid("Thiếu tệp");
        if (b.length > MAX_BYTES) throw AmsException.invalid("Tệp tối đa 10 MB");
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return new Kind("application/pdf", "pdf");
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return new Kind("image/jpeg", "jpg");
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return new Kind("image/png", "png");
        }
        throw AmsException.invalid("Tệp không hợp lệ (chỉ nhận PDF, JPEG, PNG)");
    }

    /** Minutes are PDFs only. */
    static void requirePdf(byte[] b) {
        if (!"pdf".equals(check(b).extension())) throw AmsException.invalid("Biên bản phải là tệp PDF");
    }
}
