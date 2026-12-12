package com.erg.ergspringboot.elearning.internal.engagement;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Profanity / 18+ word filter for class discussion posts and comments (BUG-078). The two lists below are the only place
 * the words live; add new ones there. Matching is whole words (token sequences), so "class" never matches "ass", after
 * lower-casing, leetspeak (sh1t), masking (f*ck), stretched letters (fuuuck) and spaced letters (đ.m, đ m m) are undone.
 */
final class DiscussionContentFilter {

    /** Compared with Vietnamese marks kept: without marks each is a normal word (lồn/lon, cặc/các, buồi/buổi, đéo/đeo, đĩ/đi). */
    private static final List<String> WITH_MARKS = List.of(
            "lồn", "cặc", "buồi", "đéo", "địt", "đụ", "đĩ", "phò", "chịch", "nứng", "dâm", "dâm dục", "thủ dâm",
            "đm", "đmm", "đcm", "đkm", "vãi lồn", "vãi cặc");

    /** Compared with marks removed (đ = d): spellings with no innocent unmarked reading, plus English. */
    private static final List<String> WITHOUT_MARKS = List.of(
            "dit me", "dit mia", "dit con me", "du ma", "du me", "dmm", "dcm", "dkm", "vcl", "vkl", "vcc", "clgt", "cmm",
            "con cac", "hiep dam", "thu dam",
            "fuck", "fucking", "fucked", "fucker", "motherfucker", "fck", "fuk", "shit", "bullshit", "bitch", "asshole",
            "porn", "porno", "pornhub", "pussy", "cunt", "dickhead", "nigger", "nigga", "slut", "whore", "nudes",
            "blowjob", "dildo", "milf", "hentai");

    private static final Map<Character, Character> LEET = Map.of(
            '0', 'o', '1', 'i', '3', 'e', '4', 'a', '5', 's', '7', 't', '@', 'a', '$', 's');

    private static final List<String[]> MARKED = split(WITH_MARKS);
    private static final List<String[]> UNMARKED = split(WITHOUT_MARKS);

    private DiscussionContentFilter() { }

    static boolean flagged(String... texts) {
        for (String text : texts) {
            if (text == null || text.isBlank()) continue;
            List<String> marked = tokens(text);
            List<String> unmarked = marked.stream().map(DiscussionContentFilter::stripMarks).toList();
            if (contains(marked, MARKED) || contains(unmarked, UNMARKED)) return true;
        }
        return false;
    }

    /** Lower-cased NFC words; leetspeak is undone only inside words that have a letter, so "5 dm" stays a measurement. */
    static List<String> tokens(String text) {
        StringBuilder cleaned = new StringBuilder();
        for (String chunk : Normalizer.normalize(text.toLowerCase(), Normalizer.Form.NFC).split("\\s+")) {
            String word = chunk.replace("*", "");
            if (word.codePoints().anyMatch(Character::isLetter)) {
                StringBuilder mapped = new StringBuilder();
                for (char ch : word.toCharArray()) mapped.append(LEET.getOrDefault(ch, ch));
                word = mapped.toString();
            }
            cleaned.append(word.replaceAll("[^\\p{L}\\p{M}]+", " ")).append(' ');
        }
        List<String> result = new ArrayList<>();
        StringBuilder letters = new StringBuilder();
        for (String token : cleaned.toString().trim().split(" +")) {
            if (token.isEmpty()) continue;
            String word = token.replaceAll("(.)\\1{2,}", "$1");
            if (word.codePointCount(0, word.length()) == 1) {
                letters.append(word); // spaced-out letters ("đ.m", "đ m m") form one word
                continue;
            }
            if (!letters.isEmpty()) { result.add(letters.toString()); letters.setLength(0); }
            result.add(word);
        }
        if (!letters.isEmpty()) result.add(letters.toString());
        return result;
    }

    private static String stripMarks(String word) {
        return Normalizer.normalize(word.replace('đ', 'd'), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    private static boolean contains(List<String> words, List<String[]> phrases) {
        for (String[] phrase : phrases) {
            for (int i = 0; i + phrase.length <= words.size(); i++) {
                int matched = 0;
                while (matched < phrase.length && words.get(i + matched).equals(phrase[matched])) matched++;
                if (matched == phrase.length) return true;
            }
        }
        return false;
    }

    private static List<String[]> split(List<String> phrases) {
        return phrases.stream().map(phrase -> Normalizer.normalize(phrase, Normalizer.Form.NFC).split(" ")).toList();
    }
}
