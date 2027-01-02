package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.BannedWordsView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.exception.BadRequestException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The words students may not send, per tenant, and whether such a message is refused (BLOCK) or sent with them as
 * {@code ***} (MASK). A word is found in any case, with repeated letters and with signs between its letters («đ.ị.t»).
 * A phrase is also found typed without accents; a single word is not, as «lồn» would then refuse «lon» and «lớn» typed
 * in haste. An admin who wants that adds the plain spelling.
 */
@Service
public class ChatWordFilter {

    private static final String BLOCK = "BLOCK";
    private static final Set<String> MODES = Set.of(BLOCK, "MASK");
    private static final int MAX_WORD = 60;
    private static final int MAX_WORDS = 500;
    private static final String EDGE = "[\\p{L}\\p{N}]";

    private final JdbcTemplate jdbc;

    public ChatWordFilter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public BannedWordsView list(ChatActor admin) {
        return new BannedWordsView(words(admin.tenantId()), mode(admin.tenantId()));
    }

    @Transactional
    public void add(ChatActor admin, List<String> words) {
        List<String> clean = new ArrayList<>();
        for (String word : words == null ? List.<String>of() : words) {
            String text = normal(word).strip().replaceAll("\\s+", " ");
            if (text.isEmpty()) continue;
            if (text.length() > MAX_WORD || text.chars().filter(Character::isLetterOrDigit).count() < 2) {
                throw new BadRequestException("A banned word has 2 to " + MAX_WORD + " letters.");
            }
            clean.add(text);
        }
        if (clean.isEmpty()) throw new BadRequestException("words must not be empty.");
        if (words(admin.tenantId()).size() + clean.size() > MAX_WORDS) {
            throw new BadRequestException("At most " + MAX_WORDS + " banned words.");
        }
        clean.forEach(word -> jdbc.update("insert into chat_banned_words (tenant_id, word, created_by) values (?, ?, ?)"
                + " on conflict do nothing", admin.tenantId(), word, admin.userId()));
    }

    @Transactional
    public void remove(ChatActor admin, String word) {
        jdbc.update("delete from chat_banned_words where tenant_id = ? and word = ?", admin.tenantId(), word);
    }

    @Transactional
    public void setMode(ChatActor admin, String mode) {
        if (mode == null || !MODES.contains(mode)) throw new BadRequestException("mode must be BLOCK or MASK.");
        jdbc.update("insert into chat_word_settings (tenant_id, mode) values (?, ?)"
                + " on conflict (tenant_id) do update set mode = excluded.mode", admin.tenantId(), mode);
    }

    /** The text as it may be sent; refused when it has a banned word and the tenant blocks them. */
    String check(String tenantId, String text) {
        if (text.isEmpty()) return text;
        List<String> words = words(tenantId);
        if (words.isEmpty()) return text;
        String masked = mask(words, text);
        if (masked == null) return text;
        if (BLOCK.equals(mode(tenantId))) throw new BadRequestException("CHAT_BANNED_WORD");
        return masked;
    }

    /** {@code text} with every banned word as {@code ***}; null when it has none. */
    static String mask(List<String> words, String text) {
        Pattern banned = Pattern.compile("(?<!" + EDGE + ")(?:" + words.stream().flatMap(word -> {
            String plain = plain(word);
            return word.contains(" ") && !plain.equals(word) ? List.of(word, plain).stream() : List.of(word).stream();
        }).map(ChatWordFilter::pattern).collect(Collectors.joining("|")) + ")(?!" + EDGE + ")",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        String masked = banned.matcher(composed).replaceAll("***");
        return masked.equals(composed) ? null : masked;
    }

    /** Each letter repeated at will, signs (not spaces) between letters, anything but letters between words. */
    private static String pattern(String word) {
        StringBuilder pattern = new StringBuilder();
        boolean first = true;
        for (int at = 0; at < word.length(); at += Character.charCount(word.codePointAt(at))) {
            int letter = word.codePointAt(at);
            if (Character.isWhitespace(letter)) {
                pattern.append("[^\\p{L}\\p{N}]+");
                first = true;
                continue;
            }
            if (!first) pattern.append("[^\\p{L}\\p{N}\\s]*+");
            // «cmm» must not find «cm»: a doubled letter is asked for at least as often as the word has it.
            int size = Character.charCount(letter);
            int times = 1;
            while (at + size < word.length() && word.codePointAt(at + size) == letter) {
                at += size;
                times++;
            }
            pattern.append(Pattern.quote(Character.toString(letter))).append("{").append(times).append(",}+");
            first = false;
        }
        return pattern.toString();
    }

    private static String normal(String word) {
        return word == null ? "" : Normalizer.normalize(word, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static String plain(String word) {
        return Normalizer.normalize(word, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace('đ', 'd');
    }

    private List<String> words(String tenantId) {
        return jdbc.queryForList("select word from chat_banned_words where tenant_id = ? order by created_at, word",
                String.class, tenantId);
    }

    private String mode(String tenantId) {
        return jdbc.queryForList("select mode from chat_word_settings where tenant_id = ?", String.class, tenantId)
                .stream().findFirst().orElse(BLOCK);
    }
}
