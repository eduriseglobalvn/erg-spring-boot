package com.erg.ergspringboot.lms.internal.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.erg.ergspringboot.lms.persistence.Attempt;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class AttemptActivityStoreTest {

    @Test
    void selfStudyAttemptWithoutAssignmentIsSkippedWithoutTouchingTheDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AttemptActivityStore store = new AttemptActivityStore(jdbc, null, new ObjectMapper());
        Attempt attempt = new Attempt();
        attempt.setId("att-1");
        attempt.setTenantId("tenant-1");
        attempt.setStudentId("stu-1");

        assertThat(store.record(attempt, a -> a.opens++)).isEmpty();
        verifyNoInteractions(jdbc);
    }
}
