package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.platform.*;
import me.nilushan.timetables_be.dto.zonal.CreateZonalOfficerRequest;
import me.nilushan.timetables_be.dto.zonal.UpdateOfficerAssignmentsRequest;
import me.nilushan.timetables_be.dto.zonal.ZonalOfficerResponse;
import me.nilushan.timetables_be.model.enums.InvoiceStatus;
import me.nilushan.timetables_be.service.PlatformAdminService;
import me.nilushan.timetables_be.service.SchoolDataLifecycleService;
import me.nilushan.timetables_be.service.SubscriptionService;
import me.nilushan.timetables_be.service.ZonalOfficerAdminService;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/platform")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Platform Administration", description = "Multi-school onboarding, subscriptions, invoicing and lifecycle endpoints (PLATFORM_ADMIN only; zero tenant PII)")
public class PlatformAdminController {

    private final PlatformAdminService platformAdminService;
    private final SubscriptionService subscriptionService;
    private final SchoolDataLifecycleService lifecycleService;
    private final ZonalOfficerAdminService zonalOfficerAdminService;

    @GetMapping("/schools")
    @Operation(summary = "List schools with aggregate usage statistics (optionally including pending-deletion schools)")
    public ResponseEntity<Page<PlatformSchoolResponse>> listSchools(
            @RequestParam(defaultValue = "false") boolean includeDeleted,
            Pageable pageable) {
        return ResponseEntity.ok(platformAdminService.listSchools(includeDeleted, pageable));
    }

    @GetMapping("/schools/{id}")
    @Operation(summary = "Get a school summary with aggregate usage statistics and subscription")
    public ResponseEntity<PlatformSchoolResponse> getSchool(@PathVariable Long id) {
        return ResponseEntity.ok(platformAdminService.getSchool(id));
    }

    @GetMapping("/schools/{id}/users")
    @Operation(summary = "List non-PII operational status of user accounts for a school")
    public ResponseEntity<List<PlatformSchoolUserSummaryResponse>> listSchoolUsers(@PathVariable Long id) {
        return ResponseEntity.ok(platformAdminService.listSchoolUsers(id));
    }

    @GetMapping("/schools/{id}/data-export")
    @Operation(summary = "Download a school's PDPA data archive (JSON or CSV ZIP) audited for platform administration")
    public ResponseEntity<byte[]> exportSchoolData(
            @PathVariable Long id,
            @RequestParam(defaultValue = "json") String format) {
        byte[] zipBytes = lifecycleService.exportSchoolDataZip(id, format);
        String filename = "school-" + id + "-pdpa-export-" + format.toLowerCase() + ".zip";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(zipBytes);
    }

    @PostMapping("/schools")
    @Operation(summary = "Onboard a new school from a setup template and issue a one-time password setup link for its initial SCHOOL_ADMIN")
    public ResponseEntity<CreateSchoolResponse> createSchool(@Valid @RequestBody CreateSchoolRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(platformAdminService.createSchool(request));
    }

    @PutMapping("/schools/{id}")
    @Operation(summary = "Update school metadata")
    public ResponseEntity<PlatformSchoolResponse> updateSchool(
            @PathVariable Long id,
            @Valid @RequestBody UpdateSchoolRequest request) {
        return ResponseEntity.ok(platformAdminService.updateSchool(id, request));
    }

    @PostMapping("/schools/{id}/activate")
    @Operation(summary = "Activate a school")
    public ResponseEntity<PlatformSchoolResponse> activateSchool(@PathVariable Long id) {
        return ResponseEntity.ok(platformAdminService.activateSchool(id));
    }

    @PostMapping("/schools/{id}/deactivate")
    @Operation(summary = "Deactivate a school and revoke active public share links")
    public ResponseEntity<PlatformSchoolResponse> deactivateSchool(@PathVariable Long id) {
        return ResponseEntity.ok(platformAdminService.deactivateSchool(id));
    }

    @DeleteMapping("/schools/{id}")
    @Operation(summary = "Schedule a school for PDPA deletion (soft delete with retention period)")
    public ResponseEntity<PlatformSchoolResponse> softDeleteSchool(
            @PathVariable Long id,
            @RequestParam(required = false) String reason) {
        return ResponseEntity.ok(lifecycleService.softDeleteSchool(id, reason));
    }

    @PostMapping("/schools/{id}/restore")
    @Operation(summary = "Restore a soft-deleted school before its retention deadline")
    public ResponseEntity<PlatformSchoolResponse> restoreSchool(@PathVariable Long id) {
        return ResponseEntity.ok(lifecycleService.restoreSchool(id));
    }

    @GetMapping("/templates")
    @Operation(summary = "List available school onboarding templates (1AB, 1C, Type 2, Type 3, Private)")
    public ResponseEntity<List<SchoolTemplateResponse>> listTemplates() {
        return ResponseEntity.ok(platformAdminService.listTemplates());
    }

    @GetMapping("/plans")
    @Operation(summary = "List active subscription plans")
    public ResponseEntity<List<SubscriptionPlanResponse>> listPlans() {
        return ResponseEntity.ok(subscriptionService.listPlans());
    }

    @GetMapping("/schools/{id}/subscription")
    @Operation(summary = "Get current subscription for a school")
    public ResponseEntity<SchoolSubscriptionResponse> getSubscription(@PathVariable Long id) {
        return ResponseEntity.ok(subscriptionService.getSchoolSubscription(id));
    }

    @PutMapping("/schools/{id}/subscription")
    @Operation(summary = "Assign or change a school's subscription plan and status")
    public ResponseEntity<SchoolSubscriptionResponse> assignSubscription(
            @PathVariable Long id,
            @Valid @RequestBody AssignSubscriptionRequest request) {
        return ResponseEntity.ok(subscriptionService.assignSubscription(id, request));
    }

    @GetMapping("/invoices")
    @Operation(summary = "List invoices across all schools with optional schoolId and status filters")
    public ResponseEntity<Page<InvoiceResponse>> listAllInvoices(
            @RequestParam(required = false) Long schoolId,
            @RequestParam(required = false) InvoiceStatus status,
            Pageable pageable) {
        return ResponseEntity.ok(subscriptionService.listAllInvoices(schoolId, status, pageable));
    }

    @GetMapping("/schools/{id}/invoices")
    @Operation(summary = "List invoices for a school")
    public ResponseEntity<Page<InvoiceResponse>> listInvoices(@PathVariable Long id, Pageable pageable) {
        return ResponseEntity.ok(subscriptionService.listInvoices(id, pageable));
    }

    @PostMapping("/schools/{id}/invoices")
    @Operation(summary = "Generate an invoice for a school billing period")
    public ResponseEntity<InvoiceResponse> generateInvoice(
            @PathVariable Long id,
            @Valid @RequestBody GenerateInvoiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(subscriptionService.generateInvoice(id, request));
    }

    @PostMapping("/invoices/{invoiceId}/mark-paid")
    @Operation(summary = "Manually mark an invoice as paid and extend the school's subscription")
    public ResponseEntity<InvoiceResponse> markInvoicePaid(
            @PathVariable Long invoiceId,
            @RequestBody(required = false) MarkInvoicePaidRequest request) {
        return ResponseEntity.ok(subscriptionService.markInvoicePaid(
                invoiceId,
                request != null ? request : new MarkInvoicePaidRequest(null, null, null)
        ));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "List platform and lifecycle audit logs (optionally filtered by schoolId)")
    public ResponseEntity<Page<AuditLogResponse>> listAuditLogs(
            @RequestParam(required = false) Long schoolId,
            Pageable pageable) {
        return ResponseEntity.ok(lifecycleService.listPlatformAuditLogs(schoolId, pageable));
    }

    @PostMapping("/maintenance/purge-expired")
    @Operation(summary = "Run PDPA permanent purge immediately for soft-deleted schools past their retention deadline")
    public ResponseEntity<Map<String, Integer>> purgeExpiredSchools() {
        int purged = lifecycleService.purgeExpiredSchools();
        return ResponseEntity.ok(Map.of("purgedSchools", purged));
    }

    @PostMapping("/officers")
    @Operation(summary = "Create a read-only ZONAL_OFFICER user with school, zone, or province scope assignments")
    public ResponseEntity<ZonalOfficerResponse> createOfficer(@Valid @RequestBody CreateZonalOfficerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(zonalOfficerAdminService.createOfficer(request));
    }

    @GetMapping("/officers")
    @Operation(summary = "List ZONAL_OFFICER accounts and their assigned schools, zones, and provinces")
    public ResponseEntity<List<ZonalOfficerResponse>> listOfficers() {
        return ResponseEntity.ok(zonalOfficerAdminService.listOfficers());
    }

    @PutMapping("/officers/{userId}/assignments")
    @Operation(summary = "Replace school, zone, or province scope assignments for a ZONAL_OFFICER")
    public ResponseEntity<ZonalOfficerResponse> updateOfficerAssignments(
            @PathVariable Long userId,
            @Valid @RequestBody UpdateOfficerAssignmentsRequest request) {
        return ResponseEntity.ok(zonalOfficerAdminService.updateAssignments(userId, request));
    }
}
