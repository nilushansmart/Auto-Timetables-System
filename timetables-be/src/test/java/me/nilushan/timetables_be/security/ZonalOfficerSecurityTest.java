package me.nilushan.timetables_be.security;

import me.nilushan.timetables_be.config.SecurityConfig;
import me.nilushan.timetables_be.controller.*;
import me.nilushan.timetables_be.dto.zonal.ZonalDashboardResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalOfficerResponse;
import me.nilushan.timetables_be.exception.GlobalExceptionHandler;
import me.nilushan.timetables_be.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {
        ZonalReportingController.class,
        PlatformAdminController.class,
        TeacherController.class,
        AbsenceController.class,
        TimetableController.class,
        MeController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ZonalOfficerSecurityTest {

    @Autowired private MockMvc mockMvc;

    @MockBean private JwtTokenProvider jwtTokenProvider;
    @MockBean private CustomUserDetailsService customUserDetailsService;
    @MockBean private ZonalReportingService zonalReportingService;
    @MockBean private ZonalOfficerAdminService zonalOfficerAdminService;
    @MockBean private PlatformAdminService platformAdminService;
    @MockBean private SubscriptionService subscriptionService;
    @MockBean private SchoolDataLifecycleService lifecycleService;
    @MockBean private TeacherService teacherService;
    @MockBean private SubstitutionService substitutionService;
    @MockBean private TimetableService timetableService;
    @MockBean private TeacherSelfService teacherSelfService;

    @Test
    void zonalEndpoints_allowOnlyZonalOfficerReadOnly_andDenyUnassignedAndAllWrites() throws Exception {
        ZonalDashboardResponse dashboard = new ZonalDashboardResponse(
                2L, 1L, 1L, 0L, 45L, 20L, 18.5, 25, 2L, 1L, 3L,
                OffsetDateTime.now(), List.of(), List.of()
        );
        when(zonalReportingService.getDashboard()).thenReturn(dashboard);
        when(zonalReportingService.getSchoolDetail(999L))
                .thenThrow(new AccessDeniedException("You do not have access to school 999"));
        when(zonalReportingService.exportSchoolsCsv(any(), any(), any(), any()))
                .thenReturn("schoolId,censusNo,schoolName\n".getBytes());

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/zonal/dashboard"))
                .andExpect(status().isUnauthorized());

        // Non-officer roles -> 403
        mockMvc.perform(get("/api/v1/zonal/dashboard").with(user("admin@school.lk").roles("SCHOOL_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/zonal/dashboard").with(user("platform@smarttimetables.lk").roles("PLATFORM_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/zonal/dashboard").with(user("teacher@school.lk").roles("TEACHER")))
                .andExpect(status().isForbidden());

        // ZONAL_OFFICER GET endpoints -> 200
        var officer = user("officer@moe.lk").roles("ZONAL_OFFICER");
        mockMvc.perform(get("/api/v1/zonal/dashboard").with(officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSchools").value(2))
                .andExpect(jsonPath("$.teacherCount").doesNotExist());

        mockMvc.perform(get("/api/v1/zonal/export.csv").with(officer))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"));

        // Out-of-scope school -> 403
        mockMvc.perform(get("/api/v1/zonal/schools/999").with(officer))
                .andExpect(status().isForbidden());

        // Strict read-only: ZONAL_OFFICER cannot mutate ANY resource
        mockMvc.perform(post("/api/v1/zonal/schools").with(officer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/zonal/dashboard").with(officer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/zonal/schools/1").with(officer))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/teachers").with(officer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/absences").with(officer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/timetable-versions").with(officer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/platform/schools").with(officer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/teachers").with(officer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/me/today").with(officer))
                .andExpect(status().isForbidden());
    }

    @Test
    void platformAdmin_canProvisionZonalOfficers_schoolAdminCannot() throws Exception {
        ZonalOfficerResponse created = new ZonalOfficerResponse(
                88L, "zonal.west@moe.lk", "Western Officer", true,
                List.of(1L), List.of(new ZonalOfficerResponse.RegionScopeResponse(10L, "Western", "Colombo")),
                "tok-abc", OffsetDateTime.now().plusHours(48), OffsetDateTime.now()
        );
        when(zonalOfficerAdminService.createOfficer(any())).thenReturn(created);

        String body = """
                {
                  "email":"zonal.west@moe.lk",
                  "fullName":"Western Officer",
                  "schoolIds":[1],
                  "regions":[{"province":"Western","zone":"Colombo"}]
                }
                """;

        mockMvc.perform(post("/api/v1/platform/officers")
                        .with(user("admin@school.lk").roles("SCHOOL_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/platform/officers")
                        .with(user("platform@smarttimetables.lk").roles("PLATFORM_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("zonal.west@moe.lk"));
    }
}
