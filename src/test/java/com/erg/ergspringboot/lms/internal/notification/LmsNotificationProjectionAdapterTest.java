package com.erg.ergspringboot.lms.internal.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.LmsNotificationProjection.HandIn;
import com.erg.ergspringboot.lms.persistence.AssignmentProgressCountRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipientRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.lms.persistence.projection.AssignmentCountProjection;
import java.util.List;
import org.junit.jupiter.api.Test;

class LmsNotificationProjectionAdapterTest {

    private final AssignmentProgressCountRepository counts = mock(AssignmentProgressCountRepository.class);
    private final LmsNotificationProjectionAdapter adapter = new LmsNotificationProjectionAdapter(
            mock(AssignmentRepository.class), mock(AssignmentRecipientRepository.class), mock(StudentRepository.class), counts);

    @Test
    void savedRecipientsWinOverTheClassRosterAndEmptyAssignmentsAreLeftOut() {
        List<String> ids = List.of("picked", "whole-class", "nobody");
        // "picked" has saved recipient rows (3 of a 40-student class); "whole-class" has none so the roster counts.
        when(counts.countClassRosterRecipients(eq("erg"), any())).thenReturn(List.of(
                new AssignmentCountProjection("whole-class", 40L)));
        when(counts.countSavedRecipients(eq("erg"), any())).thenReturn(List.of(
                new AssignmentCountProjection("picked", 3L), new AssignmentCountProjection("nobody", 0L)));
        when(counts.countSubmittedRecipients("erg", ids)).thenReturn(List.of(
                new AssignmentCountProjection("picked", 1L), new AssignmentCountProjection("whole-class", 38L)));

        var handIns = adapter.handIns("erg", ids);

        assertThat(handIns).containsOnlyKeys("picked", "whole-class");
        assertThat(handIns.get("picked")).isEqualTo(new HandIn(3, 1));
        assertThat(handIns.get("picked").missing()).isEqualTo(2);
        assertThat(handIns.get("whole-class").missing()).isEqualTo(2);
    }
}
