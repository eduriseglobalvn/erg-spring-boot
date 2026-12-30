package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RankFactsScopeTest {

    @Test
    void oneStudentFiltersByPlainEqualitySoAGenericPlanKeepsTheStudentIndex() {
        for (String facts : new String[] {RankFacts.FACTS, RankFacts.REDOS, RankFacts.PRACTICES, RankFacts.WALLET_PRACTICES}) {
            String sql = RankFacts.of(facts, "student-1");
            assertThat(sql).doesNotContain("cast(:studentId as varchar) is null")
                    .contains("a.student_id = cast(:studentId as varchar)");
        }
        assertThat(RankFacts.of(RankFacts.FACTS, "student-1"))
                .contains("r.student_id = cast(:studentId as varchar)").contains("s.id = cast(:studentId as varchar)");
    }

    @Test
    void theWholeTenantStatementHasNoStudentParameter() {
        for (String facts : new String[] {RankFacts.FACTS, RankFacts.REDOS, RankFacts.PRACTICES, RankFacts.WALLET_PRACTICES}) {
            assertThat(RankFacts.of(facts, null)).doesNotContain(":studentId");
        }
    }
}
