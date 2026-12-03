package me.nilushan.timetables_be.export;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping({"/api/export/timetables", "/api/v1/export/timetables"})
@RequiredArgsConstructor
@Tag(name = "Exports", description = "Localized PDF and Excel timetable exports (Sinhala, Tamil, English)")
public class TimetableExportController {

    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final TimetableExportService exportService;

    @GetMapping("/{versionId}/classes/{id}.pdf")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export single class timetable to PDF")
    public ResponseEntity<byte[]> exportClassPdf(
            @PathVariable Long versionId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "en") String lang) {
        return pdfResponse(exportService.exportClassPdf(versionId, id, lang),
                "class-" + id + "-" + LocalizationHelper.normalizeLang(lang) + ".pdf");
    }

    @GetMapping("/{versionId}/classes.pdf")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export all classes timetable bundle to PDF (one class per page)")
    public ResponseEntity<byte[]> exportAllClassesPdf(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return pdfResponse(exportService.exportAllClassesPdf(versionId, lang),
                "classes-all-" + LocalizationHelper.normalizeLang(lang) + ".pdf");
    }

    @GetMapping("/{versionId}/teachers/{id}.pdf")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export single teacher timetable to PDF")
    public ResponseEntity<byte[]> exportTeacherPdf(
            @PathVariable Long versionId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "en") String lang) {
        return pdfResponse(exportService.exportTeacherPdf(versionId, id, lang),
                "teacher-" + id + "-" + LocalizationHelper.normalizeLang(lang) + ".pdf");
    }

    @GetMapping("/{versionId}/teachers.pdf")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export all teachers timetable bundle to PDF (one teacher per page)")
    public ResponseEntity<byte[]> exportAllTeachersPdf(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return pdfResponse(exportService.exportAllTeachersPdf(versionId, lang),
                "teachers-all-" + LocalizationHelper.normalizeLang(lang) + ".pdf");
    }

    @GetMapping("/{versionId}/rooms/{id}.pdf")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export single room timetable to PDF")
    public ResponseEntity<byte[]> exportRoomPdf(
            @PathVariable Long versionId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "en") String lang) {
        return pdfResponse(exportService.exportRoomPdf(versionId, id, lang),
                "room-" + id + "-" + LocalizationHelper.normalizeLang(lang) + ".pdf");
    }

    @GetMapping("/{versionId}/rooms.pdf")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export all rooms timetable bundle to PDF (one room per page)")
    public ResponseEntity<byte[]> exportAllRoomsPdf(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return pdfResponse(exportService.exportAllRoomsPdf(versionId, lang),
                "rooms-all-" + LocalizationHelper.normalizeLang(lang) + ".pdf");
    }

    @GetMapping("/{versionId}/master.pdf")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export whole-school master timetable to landscape PDF")
    public ResponseEntity<byte[]> exportMasterPdf(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return pdfResponse(exportService.exportMasterPdf(versionId, lang),
                "master-timetable-" + LocalizationHelper.normalizeLang(lang) + ".pdf");
    }

    // Excel endpoints
    @GetMapping("/{versionId}/classes/{id}.xlsx")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    public ResponseEntity<byte[]> exportClassExcel(
            @PathVariable Long versionId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "en") String lang) {
        return excelResponse(exportService.exportClassExcel(versionId, id, lang),
                "class-" + id + "-" + LocalizationHelper.normalizeLang(lang) + ".xlsx");
    }

    @GetMapping("/{versionId}/classes.xlsx")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    public ResponseEntity<byte[]> exportAllClassesExcel(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return excelResponse(exportService.exportAllClassesExcel(versionId, lang),
                "classes-all-" + LocalizationHelper.normalizeLang(lang) + ".xlsx");
    }

    @GetMapping("/{versionId}/teachers/{id}.xlsx")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    public ResponseEntity<byte[]> exportTeacherExcel(
            @PathVariable Long versionId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "en") String lang) {
        return excelResponse(exportService.exportTeacherExcel(versionId, id, lang),
                "teacher-" + id + "-" + LocalizationHelper.normalizeLang(lang) + ".xlsx");
    }

    @GetMapping("/{versionId}/teachers.xlsx")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    public ResponseEntity<byte[]> exportAllTeachersExcel(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return excelResponse(exportService.exportAllTeachersExcel(versionId, lang),
                "teachers-all-" + LocalizationHelper.normalizeLang(lang) + ".xlsx");
    }

    @GetMapping("/{versionId}/rooms/{id}.xlsx")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    public ResponseEntity<byte[]> exportRoomExcel(
            @PathVariable Long versionId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "en") String lang) {
        return excelResponse(exportService.exportRoomExcel(versionId, id, lang),
                "room-" + id + "-" + LocalizationHelper.normalizeLang(lang) + ".xlsx");
    }

    @GetMapping("/{versionId}/rooms.xlsx")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    public ResponseEntity<byte[]> exportAllRoomsExcel(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return excelResponse(exportService.exportAllRoomsExcel(versionId, lang),
                "rooms-all-" + LocalizationHelper.normalizeLang(lang) + ".xlsx");
    }

    @GetMapping("/{versionId}/master.xlsx")
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    public ResponseEntity<byte[]> exportMasterExcel(
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "en") String lang) {
        return excelResponse(exportService.exportMasterExcel(versionId, lang),
                "master-timetable-" + LocalizationHelper.normalizeLang(lang) + ".xlsx");
    }

    private ResponseEntity<byte[]> pdfResponse(byte[] bytes, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    private ResponseEntity<byte[]> excelResponse(byte[] bytes, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_MEDIA_TYPE);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }
}
