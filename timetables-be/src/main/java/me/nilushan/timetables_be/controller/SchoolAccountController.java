package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.auth.CreateSchoolUserRequest;
import me.nilushan.timetables_be.dto.auth.SchoolUserResponse;
import me.nilushan.timetables_be.dto.platform.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.SchoolDataLifecycleService;
import me.nilushan.timetables_be.service.SchoolUserService;
import me.nilushan.timetables_be.service.SubscriptionService;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/school")
@PreAuthorize("hasRole('SCHOOL_ADMIN')")
@RequiredArgsConstructor
@Tag(name = "School Account & PDPA", description = "School subscription view, user linking, PDPA full data export, audit trail, and deletion request (SCHOOL_ADMIN only)")
public class SchoolAccountController {

    private final SubscriptionService subscriptionService;
    private final SchoolDataLifecycleService lifecycleService;
    private final SchoolUserService schoolUserService;

    @PostMapping("/users")
    @Operation(summary = "Create a COORDINATOR or TEACHER login user in this school (linked to a teacherId)")
    public ResponseEntity<SchoolUserResponse> createUser(@Valid @RequestBody CreateSchoolUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(schoolUserService.createSchoolUser(request));
    }

    @GetMapping("/subscription")
    @Operation(summary = "Get this school's current subscription status")
    public ResponseEntity<SchoolSubscriptionResponse> getSubscription() {
        return ResponseEntity.ok(subscriptionService.getSchoolSubscription(TenantContext.getSchoolId()));
    }

    @GetMapping("/invoices")
    @Operation(summary = "List this school's invoices")
    public ResponseEntity<Page<InvoiceResponse>> listInvoices(Pageable pageable) {
        return ResponseEntity.ok(subscriptionService.listInvoices(TenantContext.getSchoolId(), pageable));
    }

    @GetMapping("/data-export")
    @Operation(summary = "Export all data belonging to this school as a ZIP archive (JSON or CSV) for PDPA portability")
    public ResponseEntity<byte[]> exportSchoolData(@RequestParam(defaultValue = "json") String format) {
        Long schoolId = TenantContext.getSchoolId();
        byte[] zipBytes = lifecycleService.exportSchoolDataZip(schoolId, format);
        String filename = "school-" + schoolId + "-pdpa-export-" + format.toLowerCase() + ".zip";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(zipBytes);
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "List audit log entries for this school")
    public ResponseEntity<Page<AuditLogResponse>> listAuditLogs(Pageable pageable) {
        return ResponseEntity.ok(lifecycleService.listSchoolAuditLogs(TenantContext.getSchoolId(), pageable));
    }

    @DeleteMapping
    @Operation(summary = "Request PDPA deletion of this school (soft delete with retention period)")
    public ResponseEntity<PlatformSchoolResponse> requestSchoolDeletion(
            @RequestBody(required = false) Map<String, String> body) {
        String reason = body != null ? body.get("reason") : null;
        return ResponseEntity.ok(lifecycleService.softDeleteSchool(TenantContext.getSchoolId(), reason));
    }
}
