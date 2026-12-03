package me.nilushan.timetables_be.export;

import me.nilushan.timetables_be.export.dto.ExcelImportResult;
import org.springframework.web.multipart.MultipartFile;

public interface MasterExcelService {

    byte[] downloadTemplate();

    byte[] exportMasterData();

    ExcelImportResult importMasterData(MultipartFile file);
}
