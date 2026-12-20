package com.erg.ergspringboot.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.erg.ergspringboot.elearning.ElearningNotice;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ElearningNoticeConsumerTest {

    @Test
    void sourceIdTravelsAsTheCommandFieldNotAsReservedData() {
        NotificationCommandService commands = mock(NotificationCommandService.class);
        new ElearningNoticeConsumer(commands).on(new ElearningNotice("evt-1", "tenant-1", "discussion.reply", "discussion",
                "src-1", "Title", "Preview", "actor-1", List.of("user-1"), null, null));

        ArgumentCaptor<NotificationCommand> sent = ArgumentCaptor.forClass(NotificationCommand.class);
        verify(commands).enqueue(sent.capture());
        assertThat(sent.getValue().sourceId()).isEqualTo("src-1");
        assertThat(sent.getValue().data()).doesNotContainKey("sourceId");
    }
}
