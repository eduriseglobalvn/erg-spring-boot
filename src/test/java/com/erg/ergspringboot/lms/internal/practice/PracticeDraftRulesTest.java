package com.erg.ergspringboot.lms.internal.practice;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftFile;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftProject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PracticeDraftRulesTest {

    @Test
    void answersDoNotCountAgainstWhatStudentsDownload() {
        List<PracticeDraftProject> projects = List.of(new PracticeDraftProject("p1", "Move Night", file("a", 14), null, List.of(), List.of(), List.of()));

        assertThat(PracticeDraftRules.place(projects, "p1", "answer", file("b", 14))).hasSize(1);
        assertThatThrownBy(() -> PracticeDraftRules.place(projects, "p1", "extra", file("c", 12)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("File gốc và file bổ trợ");
    }

    private static PracticeDraftFile file(String id, int megabytes) {
        return new PracticeDraftFile(id, id + ".pptx", megabytes << 20);
    }
}
