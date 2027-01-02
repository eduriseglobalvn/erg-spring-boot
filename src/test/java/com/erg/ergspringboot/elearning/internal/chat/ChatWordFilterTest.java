package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ChatWordFilterTest {

    /** The list V280 starts a tenant with. */
    private static final List<String> FIRST = List.of("địt", "địt mẹ", "đụ", "lồn", "cặc", "cặk", "buồi", "đéo", "đĩ", "đjt",
            "djt", "đm", "đmm", "đcm", "dcm", "đkm", "dkm", "vcl", "vkl", "vcc", "cmm", "clm", "clgt", "ngu như chó", "fuck", "bitch");

    @ParameterizedTest
    @ValueSource(strings = {"ĐỊT", "đ.ị.t", "địttt", "dit me mày", "Ditt  Mee", "thằng kia vcl!", "VCLLL", "ngu nhu cho", "đ*m", "(đm)"})
    void isFound(String text) {
        assertThat(ChatWordFilter.mask(FIRST, text)).contains("***");
    }

    @ParameterizedTest
    @ValueSource(strings = {"các bạn ơi", "cac ban oi lam bai chua", "số 5 lớn hơn 3", "lon nuoc", "buổi sáng", "buoi chieu", "đĩa CD",
            "dài 5 cm", "2 dm", "đi chơi", "dù mẹ em bận", "du me em ban", "con chó nhà em", "đủ rồi", "mờ ảo", "class", "vc",
            "đ, m là hai chữ", "điểm", "thang cho em", "địa lý"})
    void isLeftAlone(String text) {
        assertThat(ChatWordFilter.mask(FIRST, text)).isNull();
    }

    @Test
    void accentsTypedApartAreTheSameWord() {
        assertThat(ChatWordFilter.mask(FIRST, Normalizer.normalize("địt", Normalizer.Form.NFD))).isEqualTo("***");
    }

    @Test
    void aLongTextIsCheckedQuickly() {
        long start = System.nanoTime();
        assertThat(ChatWordFilter.mask(FIRST, "đ.".repeat(2000))).isNull();
        assertThat(ChatWordFilter.mask(FIRST, "c".repeat(4000))).isNull();
        assertThat(System.nanoTime() - start).isLessThan(2_000_000_000L);
    }
}
