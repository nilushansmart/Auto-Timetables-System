package me.nilushan.timetables_be.security;

import me.nilushan.timetables_be.config.SecurityConfig;
import me.nilushan.timetables_be.controller.PlatformAdminController;
import me.nilushan.timetables_be.controller.SchoolAccountController;
import me.nilushan.timetables_be.controller.TeacherController;
import me.nilushan.timetables_be.controller.TimetableController;
import me.nilushan.timetables_be.dto.platform.PlatformSchoolResponse;
import me.nilushan.timetables_be.exception.GlobalExceptionHandler;
import me.nilushan.timetables_be.exception.SubscriptionExpiredException;
import me.nilushan.timetables_be.model.enums.SchoolType;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.service.*;
import me.nilushan.timetables_be.solver.controller.SolverController;
import me.nilushan.timetables_be.solver.service.SolveJobService;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {
        PlatformAdminController.class,
        SchoolAccountController.class,
        TeacherController.class,
        SolverController.class,
        TimetableController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PlatformAdminSecurityTest {

    @Autowired private MockMvc mockMvc;

    @MockBean private JwtTokenProvider jwtTokenProvider;
    @MockBean private CustomUserDetailsService customUserDetailsService;
    @MockBean private PlatformAdminService platformAdminService;
    @MockBean private SubscriptionService subscriptionService;
    @MockBean private SchoolDataLifecycleService lifecycleService;
    @MockBean private SchoolUserService schoolUserService;
    @MockBean private ZonalOfficerAdminService zonalOfficerAdminService;
    @MockBean private TeacherService teacherService;
    @MockBean private SolveJobService solveJobService;
    @MockBean private TimetableSolverService timetableSolverService;
    @MockBean private TimetableService timetableService;

    @Test
    void platformEndpoints_requirePlatformAdminRole_andExposeZeroTenantPii() throws Exception {
        PlatformSchoolResponse summary = new PlatformSchoolResponse(
                1L, "C001", "Royal College", SchoolType.GOV_1AB,
                "Western", "Colombo", "Colombo", "Asia/Colombo",
                true, null, null, null, OffsetDateTime.now(),
                45L, 20L, OffsetDateTime.now().minusHours(2), OffsetDateTime.now().minusDays(1),
                null
        );
        when(platformAdminService.listSchools(anyBoolean(), any())).thenReturn(new PageImpl<>(List.of(summary)));

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/platform/schools"))
                .andExpect(status().isUnauthorized());

        // SCHOOL_ADMIN / COORDINATOR / TEACHER -> 403 on platform admin routes
        mockMvc.perform(get("/api/v1/platform/schools").with(user("admin@school.lk").roles("SCHOOL_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/platform/schools").with(user("coord@school.lk").roles("COORDINATOR")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/platform/schools").with(user("teacher@school.lk").roles("TEACHER")))
                .andExpect(status().isForbidden());

        // PLATFORM_ADMIN -> 200 with aggregate stats only (no PII fields)
        mockMvc.perform(get("/api/v1/platform/schools").with(user("platform@smarttimetables.lk").roles("PLATFORM_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].teacherCount").value(45))
                .andExpect(jsonPath("$.content[0].classCount").value(20))
                .andExpect(content().string(not(containsString("staffNo"))))
                .andExpect(content().string(not(containsString("phone"))))
                .andExpect(content().string(not(containsString("passwordHash"))));
    }

    @Test
    void platformAdmin_cannotAccessTenantPersonalOrTimetableEndpoints() throws Exception {
        var platformPrincipal = user(CustomUserDetails.builder()
                .id(1L).schoolId(null).email("platform@smarttimetables.lk")
                .password("x").fullName("Platform Admin").role(UserRole.PLATFORM_ADMIN).active(true)
                .build());

        mockMvc.perform(get("/api/v1/school/data-export").with(platformPrincipal))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/teachers").with(platformPrincipal))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/timetable-versions").with(platformPrincipal))
                .andExpect(status().isForbidden());
    }

    @Test
    void schoolExport_requiresSchoolAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/school/data-export").with(user("teacher@school.lk").roles("TEACHER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/school/data-export").with(user("coord@school.lk").roles("COORDINATOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void expiredSubscription_blocksGenerationWith402_whileKeepingTimetableViewingOpen() throws Exception {
        when(solveJobService.submitJob(10L, 30))
                .thenThrow(new SubscriptionExpiredException("Subscription expired on 2026-11-01"));
        when(timetableService.getVersions(any())).thenReturn(Page.empty());

        mockMvc.perform(post("/api/solver/jobs")
                        .param("termId", "10")
                        .param("timeLimitSeconds", "30")
                        .with(user("admin@school.lk").roles("SCHOOL_ADMIN")))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("SUBSCRIPTION_EXPIRED"));

        mockMvc.perform(get("/api/v1/timetable-versions")
                        .with(user("admin@school.lk").roles("SCHOOL_ADMIN")))
                .andExpect(status().isOk());
    }
}
