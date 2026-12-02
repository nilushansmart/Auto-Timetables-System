package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.timetable.PublicTimetableResponse;
import me.nilushan.timetables_be.dto.timetable.ShareLinkResponse;
import me.nilushan.timetables_be.service.TimetableShareService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Tag(name = "Timetable Sharing", description = "Revocable read-only share links for published timetables")
public class TimetableShareController {

    private final TimetableShareService shareService;

    @PostMapping("/api/v1/timetable-versions/{versionId}/share")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Create or retrieve an active public share link for a published timetable version")
    public ResponseEntity<ShareLinkResponse> createShareLink(@PathVariable Long versionId) {
        return ResponseEntity.ok(shareService.createOrGetShareLink(versionId));
    }

    @GetMapping("/api/v1/timetable-versions/{versionId}/share")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Inspect the active share link for a timetable version")
    public ResponseEntity<ShareLinkResponse> getActiveShareLink(@PathVariable Long versionId) {
        ShareLinkResponse res = shareService.getActiveShareLink(versionId);
        return res != null ? ResponseEntity.ok(res) : ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/v1/timetable-versions/{versionId}/share")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Revoke all active share links for a timetable version")
    public ResponseEntity<Void> revokeShareLink(@PathVariable Long versionId) {
        shareService.revokeShareLink(versionId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping({"/api/public/timetables/{token}", "/api/v1/public/timetables/{token}"})
    @Operation(summary = "Public read-only published timetable view by random token (no authentication required)")
    public ResponseEntity<PublicTimetableResponse> getPublicTimetable(@PathVariable String token) {
        return ResponseEntity.ok(shareService.getPublicTimetable(token));
    }
}
