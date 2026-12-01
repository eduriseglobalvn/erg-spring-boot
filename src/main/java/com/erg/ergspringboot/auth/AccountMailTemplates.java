package com.erg.ergspringboot.auth;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Every account e-mail (subject, plain text, HTML) on one frame styled after the sign-in screen: the same backdrop
 * picture, a white card, the logo lockup. Table layout and inline CSS only, so Gmail, Outlook and Apple Mail render it;
 * where the backdrop picture is not shown the frame falls back to a flat tint.
 */
final class AccountMailTemplates {

    record Mail(String subject, String text, String html) {}

    private static final String FONT = "'Be Vietnam Pro',-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif";
    private static final String MONO = "'JetBrains Mono','SF Mono',Consolas,'Courier New',monospace";
    private static final String SIGN_OFF = "Thư tự động từ hệ thống, vui lòng không trả lời thư này.";
    private static final DateTimeFormatter CHANGED_AT = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy");
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    private final String appUrl;
    private final String assetUrl;

    AccountMailTemplates(String appUrl, String assetUrl) {
        this.appUrl = trimSlash(appUrl);
        this.assetUrl = trimSlash(assetUrl);
    }

    Mail invite(String fullName, String loginName, String temporaryCredential) {
        String name = name(fullName);
        String hero = """
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0"><tr><td align="center" style="padding:4px 0 32px;
                font-family:%s;">
                <span style="display:inline-block;background:#FFFFFF;border-radius:999px;padding:6px 14px;font-size:12px;line-height:18px;
                font-weight:600;letter-spacing:0.6px;text-transform:uppercase;color:#0058B0;">Tài khoản mới</span>
                <p style="margin:16px 0 0;font-size:32px;line-height:40px;font-weight:700;letter-spacing:-0.5px;color:#1D1D1F;">Chào mừng
                bạn,<br>%s!</p>
                <p style="margin:12px 0 0;font-size:16px;line-height:26px;color:#424245;">Tài khoản ERG của bạn đã sẵn sàng.<br>Chỉ còn ba bước nhỏ
                là bạn có thể bắt đầu.</p>
                </td></tr></table>
                """.formatted(FONT, esc(name));
        String card = title("Thông tin đăng nhập của bạn", 22, 30)
                + field("Tên đăng nhập", plain(loginName))
                + field("Mật khẩu tạm thời", mono(temporaryCredential, 17))
                + button("Đăng nhập ngay", appUrl)
                + "<p style=\"margin:32px 0 0;padding-top:24px;border-top:1px solid #EDEDF0;font-size:16px;line-height:24px;font-weight:600;"
                        + "color:#1D1D1F;\">Ba bước để bắt đầu</p>"
                + step(1, "Đăng nhập", "Dùng tên đăng nhập và mật khẩu tạm thời ở trên.")
                + step(2, "Xác minh email khôi phục", "Nhập mã 6 số mà ERG gửi về email của bạn.")
                + step(3, "Đặt mật khẩu của riêng bạn", "Mật khẩu tạm thời sẽ được thay bằng mật khẩu bạn chọn.")
                + note("Thư này chứa mật khẩu, vui lòng không chuyển tiếp cho người khác. Nếu bạn không biết về tài khoản này, hãy báo cho quản trị "
                        + "viên của trường.");
        String closing = "<p style=\"margin:24px 0 0;text-align:center;font-family:" + FONT
                + ";font-size:15px;line-height:24px;font-weight:600;color:#1D1D1F;\">Chúc bạn có những giờ dạy và học thật vui cùng ERG.</p>";
        String subject = "Chào mừng bạn đến với ERG, " + name;
        String text = "Chào mừng bạn, " + name + "!\n\n"
                + "Tài khoản ERG của bạn đã sẵn sàng.\n\n"
                + "Tên đăng nhập: " + loginName + "\n"
                + "Mật khẩu tạm thời: " + temporaryCredential + "\n"
                + "Đăng nhập: " + appUrl + "\n\n"
                + "Ba bước để bắt đầu:\n"
                + "1. Đăng nhập bằng tên đăng nhập và mật khẩu tạm thời ở trên.\n"
                + "2. Xác minh email khôi phục bằng mã 6 số ERG gửi về email của bạn.\n"
                + "3. Đặt mật khẩu của riêng bạn.\n\n"
                + "Thư này chứa mật khẩu, vui lòng không chuyển tiếp cho người khác.\n\n" + SIGN_OFF;
        return new Mail(subject, text, frame(subject, "Tài khoản của bạn đã sẵn sàng, chỉ còn ba bước nhỏ.", hero, card, closing));
    }

    Mail credentialReset(String fullName, String account, String temporaryCredential) {
        String name = name(fullName);
        String card = title("Mật khẩu đã được đặt lại", 26, 34)
                + lead(name, "quản trị viên vừa cấp mật khẩu tạm thời mới cho tài khoản ERG của bạn.")
                + field("Tài khoản", plain(account))
                + field("Mật khẩu tạm thời mới", mono(temporaryCredential, 17))
                + button("Đăng nhập", appUrl)
                + "<p style=\"margin:16px 0 0;font-size:14px;line-height:22px;color:#424245;\">Mật khẩu cũ không còn dùng được và mọi thiết bị đang "
                        + "đăng nhập đã bị đăng xuất.</p>"
                + note("Không phải bạn yêu cầu? Hãy báo ngay cho quản trị viên của trường và không chuyển tiếp thư này cho người khác.");
        String subject = "Mật khẩu ERG của bạn đã được đặt lại";
        String text = "Xin chào " + name + ",\n\n"
                + "Quản trị viên vừa cấp mật khẩu tạm thời mới cho tài khoản ERG của bạn.\n\n"
                + "Tài khoản: " + account + "\n"
                + "Mật khẩu tạm thời mới: " + temporaryCredential + "\n"
                + "Đăng nhập: " + appUrl + "\n\n"
                + "Mật khẩu cũ không còn dùng được và mọi thiết bị đang đăng nhập đã bị đăng xuất.\n"
                + "Không phải bạn yêu cầu? Hãy báo ngay cho quản trị viên của trường.\n\n" + SIGN_OFF;
        return new Mail(subject, text, frame(subject, "Quản trị viên vừa cấp mật khẩu tạm thời mới.", "", card, ""));
    }

    Mail recoveryCode(String fullName, String code) {
        String name = name(fullName);
        long minutes = AccountVerificationService.EXPIRY.toMinutes();
        int attempts = AccountVerificationService.MAX_ATTEMPTS;
        String card = title("Xác minh email khôi phục", 26, 34)
                + lead(name, "nhập mã dưới đây vào màn hình xác minh để xác nhận email khôi phục cho tài khoản ERG của bạn.")
                + """
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" style="margin-top:24px;"><tr><td align="center"
                bgcolor="#EBF4FE" style="background:#EBF4FE;border:1px solid #D2E6FC;border-radius:14px;padding:20px 12px 18px;">
                <p style="margin:0;font-size:13px;line-height:20px;font-weight:500;color:#004A94;">Mã xác minh</p>
                <p style="margin:0;font-family:%s;font-size:42px;line-height:56px;font-weight:700;letter-spacing:10px;padding-left:10px;color:#1D1D1F;
                ">%s</p>
                </td></tr></table>
                """.formatted(MONO, esc(code))
                // Mail clients run no script: the button opens the web page that copies. The code rides in the URL
                // fragment, which browsers never send to a server.
                + button("Sao chép mã", appUrl + "/copy-code#" + URLEncoder.encode(code, StandardCharsets.UTF_8))
                + "<p style=\"margin:16px 0 0;font-size:14px;line-height:22px;color:#424245;text-align:center;\">Mã hết hạn sau <strong "
                        + "style=\"color:#1D1D1F;\">"
                + minutes + " phút</strong>, nhập sai tối đa " + attempts + " lần.</p>"
                + note("Không chia sẻ mã này với bất kỳ ai, kể cả người tự nhận là nhân viên ERG. Nếu bạn không yêu cầu mã, hãy bỏ qua thư này, email "
                        + "khôi phục của bạn sẽ không thay đổi.");
        String subject = code + " là mã xác minh ERG của bạn";
        String text = "Xin chào " + name + ",\n\n"
                + "Mã xác minh email khôi phục của bạn là: " + code + "\n"
                + "Mã hết hạn sau " + minutes + " phút, nhập sai tối đa " + attempts + " lần.\n\n"
                + "Không chia sẻ mã này với bất kỳ ai. Nếu bạn không yêu cầu mã, hãy bỏ qua thư này.\n\n" + SIGN_OFF;
        return new Mail(subject, text,
                frame(subject, "Mã hết hạn sau " + minutes + " phút. Không chia sẻ mã này.", "", card, ""));
    }

    Mail passwordChanged(String fullName, String account, OffsetDateTime changedAt) {
        String name = name(fullName);
        String when = CHANGED_AT.format(changedAt.atZoneSameInstant(VIETNAM));
        String card = "<p style=\"margin:24px 0 0;\"><span style=\"display:inline-block;background:#DCFAE5;border-radius:999px;padding:4px 12px;"
                + "font-size:12px;line-height:18px;font-weight:600;color:#04250E;\">Thành công</span></p>"
                + "<p style=\"margin:12px 0 0;font-size:26px;line-height:34px;font-weight:600;letter-spacing:-0.26px;color:#1D1D1F;\">Mật khẩu đã "
                        + "được thay đổi</p>"
                + lead(name, "mật khẩu tài khoản ERG của bạn vừa được thay đổi.")
                + field("Tài khoản", plain(account))
                + field("Thời điểm thay đổi", plain(when))
                + "<p style=\"margin:16px 0 0;font-size:14px;line-height:22px;color:#424245;\">Các thiết bị khác đang đăng nhập đã bị đăng xuất. Nếu "
                        + "chính bạn đã đổi mật khẩu, bạn không cần làm gì thêm.</p>"
                + note("Không phải bạn thực hiện? Hãy báo ngay cho quản trị viên của trường để khoá tài khoản và cấp lại mật khẩu.");
        String subject = "Mật khẩu ERG của bạn vừa được thay đổi";
        String text = "Xin chào " + name + ",\n\n"
                + "Mật khẩu tài khoản ERG của bạn vừa được thay đổi.\n\n"
                + "Tài khoản: " + account + "\n"
                + "Thời điểm thay đổi: " + when + "\n\n"
                + "Các thiết bị khác đang đăng nhập đã bị đăng xuất. Nếu chính bạn đã đổi mật khẩu, bạn không cần làm gì thêm.\n"
                + "Không phải bạn thực hiện? Hãy báo ngay cho quản trị viên của trường.\n\n" + SIGN_OFF;
        return new Mail(subject, text, frame(subject, "Nếu không phải bạn, hãy báo quản trị viên ngay.", "", card, ""));
    }

    private String frame(String subject, String preheader, String hero, String card, String closing) {
        String backdrop = assetUrl + "/bg.jpg";
        return """
                <!doctype html>
                <html lang="vi">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                </head>
                <body style="margin:0;padding:0;background:#F5F5F7;">
                <div style="display:none;max-height:0;overflow:hidden;opacity:0;">%s</div>
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" bgcolor="#F5F5F7" style="background:#F5F5F7;
                "><tr><td align="center" style="padding:32px 16px 40px;">
                <table role="presentation" width="600" cellpadding="0" cellspacing="0" border="0" style="width:100%%;max-width:600px;">
                <tr><td background="%s" bgcolor="#E6ECFB" style="background:#E6ECFB url('%s') center / cover no-repeat;border-radius:24px;
                padding:40px 6%%;">
                %s
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" bgcolor="#FFFFFF" style="background:#FFFFFF;
                border-radius:20px;box-shadow:0 1px 2px rgba(16,24,40,0.04),0 12px 32px rgba(16,24,40,0.08);"><tr><td style="padding:32px 7%%;
                font-family:%s;color:#1D1D1F;">
                <table role="presentation" cellpadding="0" cellspacing="0" border="0"><tr>
                <td width="44" valign="middle"><img src="%s/pwa.png" width="44" height="44" alt="ERG" style="display:block;border:0;"></td>
                <td valign="middle" style="padding-left:12px;font-family:%s;">
                <p style="margin:0;font-size:15px;line-height:22px;font-weight:600;color:#1D1D1F;">ERG EduRise Global</p>
                <p style="margin:0;font-size:13px;line-height:20px;color:#6E6E73;">Hệ thống học tập và giảng dạy</p>
                </td></tr></table>
                %s
                </td></tr></table>
                %s
                </td></tr>
                <tr><td align="center" style="padding:24px 8%% 0;font-family:%s;font-size:12px;line-height:18px;color:#6E6E73;">
                <p style="margin:0;font-weight:600;color:#424245;">ERG EduRise Global</p>
                <p style="margin:0;">%s</p>
                <p style="margin:0;"><a href="%s" style="color:#6E6E73;text-decoration:none;">%s</a></p>
                </td></tr>
                </table>
                </td></tr></table>
                </body>
                </html>
                """.formatted(esc(subject), esc(preheader), backdrop, backdrop, hero, FONT, assetUrl, FONT, card, closing,
                FONT, SIGN_OFF, appUrl, esc(appUrl.replaceFirst("^https?://", "")));
    }

    private static String title(String text, int size, int lineHeight) {
        return "<p style=\"margin:24px 0 0;font-size:" + size + "px;line-height:" + lineHeight
                + "px;font-weight:600;letter-spacing:-0.26px;color:#1D1D1F;\">" + text + "</p>";
    }

    private static String lead(String name, String rest) {
        return "<p style=\"margin:8px 0 0;font-size:15px;line-height:24px;color:#424245;\">Xin chào <strong style=\"color:#1D1D1F;\">"
                + esc(name) + "</strong>, " + rest + "</p>";
    }

    /** A labelled box drawn like the app's text field; {@code valueHtml} must already be escaped. */
    private static String field(String label, String valueHtml) {
        return "<p style=\"margin:20px 0 6px;font-size:13px;line-height:20px;font-weight:500;color:#424245;\">" + label + "</p>"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"><tr>"
                + "<td style=\"border:1px solid #E3E3E8;border-radius:10px;padding:12px 14px;word-break:break-all;\">"
                + valueHtml + "</td></tr></table>";
    }

    private static String plain(String value) {
        return "<span style=\"font-size:15px;line-height:24px;font-weight:600;color:#1D1D1F;\">" + esc(value) + "</span>";
    }

    private static String mono(String value, int size) {
        return "<span style=\"font-family:" + MONO + ";font-size:" + size + "px;line-height:24px;font-weight:700;color:#1D1D1F;\">"
                + esc(value) + "</span>";
    }

    private static String button(String label, String url) {
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin-top:20px;\"><tr>"
                + "<td align=\"center\" bgcolor=\"#0071E3\" style=\"background:#0071E3;border-radius:10px;\">"
                + "<a href=\"" + esc(url) + "\" style=\"display:block;padding:14px 24px;font-family:" + FONT
                + ";font-size:16px;line-height:22px;font-weight:600;color:#FFFFFF;text-decoration:none;\">" + label + "</a>"
                + "</td></tr></table>";
    }

    private static String step(int number, String title, String detail) {
        return "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin-top:14px;\"><tr>"
                + "<td width=\"28\" valign=\"top\"><div style=\"width:28px;height:28px;border-radius:999px;background:#0071E3;color:#FFFFFF;"
                + "font-size:13px;line-height:28px;font-weight:700;text-align:center;\">" + number + "</div></td>"
                + "<td valign=\"top\" style=\"padding-left:14px;font-family:" + FONT + ";\">"
                + "<p style=\"margin:0;font-size:15px;line-height:24px;font-weight:600;color:#1D1D1F;\">" + title + "</p>"
                + "<p style=\"margin:0;font-size:14px;line-height:22px;color:#6E6E73;\">" + detail + "</p>"
                + "</td></tr></table>";
    }

    private static String note(String text) {
        return "<p style=\"margin:24px 0 0;padding-top:20px;border-top:1px solid #EDEDF0;font-size:13px;line-height:20px;color:#6E6E73;\">"
                + text + "</p>";
    }

    /** Names are typed by people: no line breaks (they would split the Subject header), and a fallback when blank. */
    private static String name(String fullName) {
        String cleaned = fullName == null ? "" : fullName.replaceAll("[\\r\\n]+", " ").trim();
        return cleaned.isEmpty() ? "bạn" : cleaned;
    }

    private static String esc(String value) {
        return value == null ? "" : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String trimSlash(String url) {
        return url == null ? "" : url.trim().replaceAll("/+$", "");
    }
}
