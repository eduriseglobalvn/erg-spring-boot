package com.erg.ergspringboot.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

class LmsAssignmentReminderNotifierAdapterTest {

    @Test
    void theReminderLandsInTheInboxTheStudentClientReads() {
        NotificationCommandService commands = mock(NotificationCommandService.class);
        new LmsAssignmentReminderNotifierAdapter(commands, mock(PlatformTransactionManager.class))
                .remind("tenant-1", "teacher-1", "key-1", "assign-1", "stu-1", "Title", "Body");

        ArgumentCaptor<NotificationCommand> sent = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(commands).enqueue(sent.capture());
        assertThat(sent.getValue().portal()).isEqualTo("elearning");
        assertThat(sent.getValue().userIds()).isEqualTo(List.of("stu-1"));
    }
}
