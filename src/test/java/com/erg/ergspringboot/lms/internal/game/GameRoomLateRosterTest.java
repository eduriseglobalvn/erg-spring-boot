package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuizRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionQuestionRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository;
import com.erg.ergspringboot.lms.internal.game.GameDtos.JoinRequest;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizRuntimePackageService;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

/** The class list is read when the room opens; a student added to the class or given a login after that still gets in. */
class GameRoomLateRosterTest {

    private final StudentRepository students = mock(StudentRepository.class);
    private final GameRoomManager manager = new GameRoomManager(new GradingEngine(), new GameBalance(), new ObjectMapper(),
            mock(GameSnapshotStore.class), mock(GameResultWriter.class));
    private final GameRoomService service = new GameRoomService(mock(QuizVersionRepository.class),
            mock(QuizVersionQuestionRepository.class), mock(QuizRepository.class),
            mock(QuizRuntimePackageService.class), mock(ClassroomRepository.class), students,
            manager, mock(GameResultWriter.class), mock(GamePractice.class), mock(JdbcTemplate.class), new ObjectMapper());

    private static UserAccessContext user(String id) {
        UserAccessContext access = mock(UserAccessContext.class);
        when(access.tenantId()).thenReturn("t1");
        when(access.userId()).thenReturn(id);
        return access;
    }

    private Room room() {
        Room room = new Room();
        room.id = "r1";
        room.tenantId = "t1";
        room.gameType = "HACK";
        room.classId = "c1";
        room.hostUserId = "host";
        room.rules = new Rules(false, false, true, true, true, "RANDOM");
        room.roster.put("early", "Early");
        return manager.register(room);
    }

    @Test
    void aStudentAddedToTheClassAfterTheRoomOpenedGetsIn() {
        Room room = room();
        Student late = new Student();
        late.setAuthUserId("late");
        late.setFullName("Late");
        when(students.findAudienceStudentsInClassesAmong("t1", List.of("c1"), List.of("late"))).thenReturn(List.of(late));

        assertThat(service.join(user("late"), new JoinRequest(room.code)).roomId()).isEqualTo("r1");
        assertThat(room.roster).containsEntry("late", "Late").containsEntry("early", "Early");
        assertThat(service.get(user("late"), "r1").id()).isEqualTo("r1");
    }

    @Test
    void aStudentOfAnotherClassStaysOut() {
        Room room = room();
        assertThatThrownBy(() -> service.join(user("stranger"), new JoinRequest(room.code))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.get(user("stranger"), "r1")).isInstanceOf(ForbiddenException.class);
        assertThat(room.roster).containsOnlyKeys("early");
    }
}
