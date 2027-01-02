package com.erg.ergspringboot.lms;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SelfPracticePartsTest {

    @ParameterizedTest
    @CsvSource({"false,10,10", "false,30,30", "false,31,16 15", "false,35,18 17", "false,40,20 20", "false,61,21 20 20", "false,90,30 30 30",
            "true,31,31", "true,50,50", "true,51,26 25", "true,100,50 50", "true,101,34 34 33", "true,160,54 53 53"})
    void splitsEvenlyIntoParts(boolean roomy, int questions, String sizes) {
        List<Integer> ids = IntStream.rangeClosed(1, questions).boxed().toList();
        int parts = SelfPracticeParts.count(questions, roomy);
        List<Integer> joined = new ArrayList<>();
        List<Integer> actual = new ArrayList<>();
        for (int part = 1; part <= parts; part++) {
            List<Integer> slice = SelfPracticeParts.slice(ids, part, roomy);
            actual.add(slice.size());
            joined.addAll(slice);
        }
        assertThat(actual).containsExactlyElementsOf(List.of(sizes.split(" ")).stream().map(Integer::valueOf).toList());
        assertThat(joined).isEqualTo(ids); // every question once, in order
    }

    @Test
    void noPartOutsideTheRange() {
        assertThat(SelfPracticeParts.count(0, false)).isZero();
        assertThat(SelfPracticeParts.slice(List.of("a", "b"), 0, false)).isEmpty();
        assertThat(SelfPracticeParts.slice(List.of("a", "b"), 2, true)).isEmpty();
        assertThat(SelfPracticeParts.slice(List.of(), 1, true)).isEmpty();
    }
}
