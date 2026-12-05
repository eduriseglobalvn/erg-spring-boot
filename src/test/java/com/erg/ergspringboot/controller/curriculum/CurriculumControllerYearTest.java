package com.erg.ergspringboot.controller.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CurriculumControllerYearTest {

    @Test
    void storesEverySpellingOfASchoolYearWithAHyphen() {
        assertThat(CurriculumController.canonicalYear("2026–2027")).isEqualTo("2026-2027");
        assertThat(CurriculumController.canonicalYear(" 2026 - 2027 ")).isEqualTo("2026-2027");
        assertThat(CurriculumController.canonicalYear("2026—2027")).isEqualTo("2026-2027");
        assertThat(CurriculumController.canonicalYear("2026-2027")).isEqualTo("2026-2027");
        assertThat(CurriculumController.canonicalYear(null)).isNull();
    }
}
