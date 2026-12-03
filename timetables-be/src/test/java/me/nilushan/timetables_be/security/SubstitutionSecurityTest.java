package me.nilushan.timetables_be.security;

import me.nilushan.timetables_be.config.SecurityConfig;
import me.nilushan.timetables_be.controller.*;
import me.nilushan.timetables_be.dto.substitution.MeDayScheduleResponse;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.GlobalExceptionHandler;
import me.nilushan.timetables_be.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        AbsenceController.class,
        NotificationController.class,
        MeController.class,
        SubstitutionReportController.class,
        SchoolAccountController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class SubstitutionSecurityTest {

    @Autowired private MockMvc mockMvc;

    @MockBean private JwtTokenProvider jwtTokenProvider;
    @MockBean private CustomUserDetailsService customUserDetailsService;
    @MockBean private SubstitutionService substitutionService;
    @MockBean private NotificationService notificationService;
    @MockBean private TeacherSelfService teacherSelfService;
    @MockBean private SubstitutionReportService reportService;
    @MockBean private SubscriptionService subscriptionService;
    @MockBean private SchoolDataLifecycleService lifecycleService;
    @MockBean private SchoolUserService schoolUserService;

    @Test
    void coordinatorAndAdmin_canAccessAbsencesAndReports_teacherCannot() throws Exception {
        when(substitutionService.listAbsences(any(), any(), any())).thenReturn(List.of());
        when(reportService.getMonthlyReport(any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/absences"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/absences").with(user("teacher@school.lk").roles("TEACHER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/substitutions/reports/monthly").with(user("teacher@school.lk").roles("TEACHER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/absences").with(user("coord@school.lk").roles("COORDINATOR")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/substitutions/reports/monthly").with(user("admin@school.lk").roles("SCHOOL_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void teacher_canAccessMeTodayWeekAndNotifications_platformAdminBlocked() throws Exception {
        MeDayScheduleResponse dayResp = new MeDayScheduleResponse(
                2L, "Nimali Perera", LocalDate.of(2026, 12, 8), (short) 2, "Tuesday",
                false, false, null, List.of()
        );
        when(teacherSelfService.getMyToday(any(), any())).thenReturn(dayResp);
        when(notificationService.getMyNotifications(eq(false), any())).thenReturn(Page.empty());

        mockMvc.perform(get("/api/me/today").with(user("teacher@school.lk").roles("TEACHER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teacherFullName").value("Nimali Perera"));

        mockMvc.perform(get("/api/v1/notifications").with(user("teacher@school.lk").roles("TEACHER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/me/today").with(user("platform@smarttimetables.lk").roles("PLATFORM_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/absences").with(user("platform@smarttimetables.lk").roles("PLATFORM_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/notifications").with(user("platform@smarttimetables.lk").roles("PLATFORM_ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void doubleBookingConflict_returns409Conflict() throws Exception {
        when(substitutionService.assignSubstitution(eq(100L), eq(500L), any()))
                .thenThrow(new ConflictException("Teacher 2 already has a scheduled class in period 3"));

        mockMvc.perform(put("/api/v1/absences/100/entries/500/substitution")
                        .with(user("coord@school.lk").roles("COORDINATOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"ASSIGNED\",\"substituteTeacherId\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Teacher 2 already has a scheduled class in period 3"));
    }
}
