package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import org.junit.jupiter.api.Test;

class LmsAttemptServiceLimitTest {

    private final AttemptRepository repository = mock(AttemptRepository.class);
    private final LmsAttemptService service = new LmsAttemptService(repository);

    private void used(long count) {
        when(repository.countByStatusInForStudentAssignmentQuiz(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(count);
    }

    @Test
    void noLimitNeverCountsAnything() {
        assertThat(service.limitReached("t", "a", "q", "s", null)).isFalse();
        verify(repository, never()).countByStatusInForStudentAssignmentQuiz(any(), any(), any(), any(), any());
    }

    @Test
    void underTheLimitTheGrantsAreNotRead() {
        used(0);
        assertThat(service.limitReached("t", "a", "q", "s", 1)).isFalse();
        verify(repository, never()).countRetakeGrants(any(), any(), any());
    }

    @Test
    void eachGrantAllowsOneMoreHandIn() {
        used(1);
        when(repository.countRetakeGrants("t", "a", "s")).thenReturn(1L);
        assertThat(service.limitReached("t", "a", "q", "s", 1)).isFalse();
        used(2);
        assertThat(service.limitReached("t", "a", "q", "s", 1)).isTrue();
    }

    @Test
    void theLimitHoldsWithoutAGrant() {
        used(1);
        assertThat(service.limitReached("t", "a", "q", "s", 1)).isTrue();
    }
}
