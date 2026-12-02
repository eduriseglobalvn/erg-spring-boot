package com.erg.ergspringboot.controller.lms;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The live progress reads carry answer keys. Runs without PostgreSQL (the refusal happens before any query), so
 * it guards every build; the PostgreSQL contract test adds the allowed teacher read on seeded data.
 */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class LmsLiveProgressAuthorizationTest {

    private static final List<String> PATHS = List.of(
            "/api/v1/lms/assignments/asg_ba_math_g6_001/progress/questions",
            "/api/v1/lms/assignments/asg_ba_math_g6_001/progress/students/usr_stu_ba_0001",
            "/api/v1/lms/assignments/asg_ba_math_g6_001/progress/reminders");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void aStudentTokenNeverGetsTheAnswerKeys() throws Exception {
        for (String path : PATHS) {
            mockMvc.perform(get(path)
                            .header("X-Tenant-ID", "erg")
                            .header("X-User-ID", "usr_stu_ba_0001")
                            .header("X-Roles", "student")
                            .header("X-Permissions", "lms.assignment.read_self")
                            .header("X-Managed-EducationUnit-IDs", "sch_binh_an")
                            .header("X-Managed-Class-IDs", "cls_ba_2025_6a1"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void aTeacherWhoMayOnlyReadClassesIsRefusedToo() throws Exception {
        for (String path : PATHS) {
            mockMvc.perform(get(path)
                            .header("X-Tenant-ID", "erg")
                            .header("X-User-ID", "teacher")
                            .header("X-Permissions", "lms.class.read")
                            .header("X-Managed-EducationUnit-IDs", "sch_binh_an")
                            .header("X-Managed-Class-IDs", "cls_ba_2025_6a1"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void aStudentCanNeitherRemindNorGrantARetake() throws Exception {
        mockMvc.perform(post("/api/v1/lms/assignments/asg_ba_math_g6_001/progress/reminders")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"studentIds\":[\"usr_stu_ba_0002\"]}")
                        .header("X-Tenant-ID", "erg")
                        .header("X-User-ID", "usr_stu_ba_0001")
                        .header("X-Roles", "student")
                        .header("X-Permissions", "lms.assignment.read_self"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/lms/assignments/asg_ba_math_g6_001/progress/students/usr_stu_ba_0001/retake")
                        .header("X-Tenant-ID", "erg")
                        .header("X-User-ID", "usr_stu_ba_0001")
                        .header("X-Roles", "student")
                        .header("X-Permissions", "lms.assignment.read_self"))
                .andExpect(status().isForbidden());
    }

    @Test
    void readingTheProgressDoesNotAllowRemindingOrGrantingARetake() throws Exception {
        mockMvc.perform(post("/api/v1/lms/assignments/asg_ba_math_g6_001/progress/reminders")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"studentIds\":[\"usr_stu_ba_0002\"]}")
                        .header("X-Tenant-ID", "erg")
                        .header("X-User-ID", "teacher")
                        .header("X-Permissions", "lms.assignment.progress.read")
                        .header("X-Managed-EducationUnit-IDs", "sch_binh_an")
                        .header("X-Managed-Class-IDs", "cls_ba_2025_6a1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/lms/assignments/asg_ba_math_g6_001/progress/students/usr_stu_ba_0001/retake")
                        .header("X-Tenant-ID", "erg")
                        .header("X-User-ID", "teacher")
                        .header("X-Permissions", "lms.assignment.progress.read")
                        .header("X-Managed-EducationUnit-IDs", "sch_binh_an")
                        .header("X-Managed-Class-IDs", "cls_ba_2025_6a1"))
                .andExpect(status().isForbidden());
    }
}
