package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiscussionContentFilterTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "Đ.M bài này khó quá", "đ m m", "ĐM", "dit me may", "ĐỊT", "Đụ má", "đu ma", "vcl luôn", "V.C.L",
            "đồ lồn", "LỒN", "sh1t", "f*ck this", "fuuuuck", "What the FUCK!", "c.l.g.t", "hiếp dâm", "Thu dam"})
    void hidesProfanityInItsCommonSpellings(String text) {
        assertThat(DiscussionContentFilter.flagged(text)).as(text).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Buổi học hôm nay", "các bạn ơi", "cái lon nước ngọt", "đeo kính", "đi học", "du lịch", "Đề bài câu 5",
            "5 dm = 50 cm", "môn VL khó", "class assignment", "Scunthorpe", "Cocktail shiitake", "Lớp 6A1 nộp bài",
            "dịch thuật", "đồng hồ", "Phở bò", "ấm áp", "à, ừ, mình hiểu rồi", "100 đ một cái"})
    void keepsNormalWords(String text) {
        assertThat(DiscussionContentFilter.flagged(text)).as(text).isFalse();
    }

    @org.junit.jupiter.api.Test
    void checksEveryGivenText() {
        assertThat(DiscussionContentFilter.flagged(null, "Tiêu đề", "nội dung đcm")).isTrue();
    }
}
