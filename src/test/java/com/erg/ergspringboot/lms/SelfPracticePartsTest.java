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
    @CsvSource({"10,10", "30,30", "31,16 15", "35,18 17", "40,20 20", "61,21 20 20", "90,30 30 30"})
    void splitsEvenlyIntoPartsOfAtMostThirty(int questions, String sizes) {
        List<Integer> ids = IntStream.rangeClosed(1, questions).boxed().toList();
        int parts = SelfPracticeParts.count(questions);
        List<Integer> joined = new ArrayList<>();
        List<Integer> actual = new ArrayList<>();
        for (int part = 1; part <= parts; part++) {
            List<Integer> slice = SelfPracticeParts.slice(ids, part);
            actual.add(slice.size());
            joined.addAll(slice);
        }
        assertThat(actual).containsExactlyElementsOf(List.of(sizes.split(" ")).stream().map(Integer::valueOf).toList());
        assertThat(joined).isEqualTo(ids); // every question once, in order
    }

    @Test
    void noPartOutsideTheRange() {
        assertThat(SelfPracticeParts.count(0)).isZero();
        assertThat(SelfPracticeParts.slice(List.of("a", "b"), 0)).isEmpty();
        assertThat(SelfPracticeParts.slice(List.of("a", "b"), 2)).isEmpty();
        assertThat(SelfPracticeParts.slice(List.of(), 1)).isEmpty();
    }
}
