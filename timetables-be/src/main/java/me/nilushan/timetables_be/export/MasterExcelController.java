package me.nilushan.timetables_be.export;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.export.dto.ExcelImportResult;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

@RestController
@RequiredArgsConstructor
@Tag(name = "Excel Master Data", description = "Downloadable Excel templates, master data exports, and row-validated atomic import")
public class MasterExcelController {

    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final MasterExcelService masterExcelService;

    @GetMapping({"/api/export/master-data/template.xlsx", "/api/v1/excel/template"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Download multi-sheet Excel import template")
    public ResponseEntity<byte[]> downloadTemplate() {
        return excelResponse(masterExcelService.downloadTemplate(), "timetable-master-template.xlsx");
    }

    @GetMapping({"/api/export/master-data.xlsx", "/api/v1/excel/export"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Export all school master data (subjects, teachers, rooms, classes, lessons) to Excel")
    public ResponseEntity<byte[]> exportMasterData() {
        return excelResponse(masterExcelService.exportMasterData(), "school-master-data.xlsx");
    }

    @PostMapping(value = {"/api/v1/excel/import", "/api/excel/import"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Validate and atomically import school master data from Excel (.xlsx)")
    public ResponseEntity<ExcelImportResult> importMasterData(@RequestPart("file") MultipartFile file) {
        ExcelImportResult result = masterExcelService.importMasterData(file);
        if (!result.valid()) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(result);
        }
        return ResponseEntity.ok(result);
    }

    private ResponseEntity<byte[]> excelResponse(byte[] bytes, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_MEDIA_TYPE);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }
}
