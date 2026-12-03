package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.substitution.MeDayScheduleResponse;
import me.nilushan.timetables_be.dto.substitution.MeWeekScheduleResponse;
import me.nilushan.timetables_be.service.TeacherSelfService;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@Profile("!worker")
@PreAuthorize("hasAnyRole('TEACHER', 'COORDINATOR', 'SCHOOL_ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Teacher Self-Service", description = "Merged daily and weekly published timetable + substitution duties for the logged-in teacher")
public class MeController {

    private final TeacherSelfService teacherSelfService;

    @GetMapping({"/api/me/today", "/api/v1/me/today"})
    @Operation(summary = "Get my daily schedule (published lessons + substitution duties) for today or a specified date")
    public ResponseEntity<MeDayScheduleResponse> today(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long teacherId) {
        return ResponseEntity.ok(teacherSelfService.getMyToday(date, teacherId));
    }

    @GetMapping({"/api/me/week", "/api/v1/me/week"})
    @Operation(summary = "Get my weekly schedule (published lessons + substitution duties) for the current or specified week")
    public ResponseEntity<MeWeekScheduleResponse> week(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart,
            @RequestParam(required = false) Long teacherId) {
        return ResponseEntity.ok(teacherSelfService.getMyWeek(weekStart, teacherId));
    }
}
