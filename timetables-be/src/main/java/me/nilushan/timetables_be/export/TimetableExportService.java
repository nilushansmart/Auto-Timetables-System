package me.nilushan.timetables_be.export;

public interface TimetableExportService {

    byte[] exportClassPdf(Long versionId, Long classGroupId, String lang);

    byte[] exportAllClassesPdf(Long versionId, String lang);

    byte[] exportTeacherPdf(Long versionId, Long teacherId, String lang);

    byte[] exportAllTeachersPdf(Long versionId, String lang);

    byte[] exportRoomPdf(Long versionId, Long roomId, String lang);

    byte[] exportAllRoomsPdf(Long versionId, String lang);

    byte[] exportMasterPdf(Long versionId, String lang);

    byte[] exportClassExcel(Long versionId, Long classGroupId, String lang);

    byte[] exportAllClassesExcel(Long versionId, String lang);

    byte[] exportTeacherExcel(Long versionId, Long teacherId, String lang);

    byte[] exportAllTeachersExcel(Long versionId, String lang);

    byte[] exportRoomExcel(Long versionId, Long roomId, String lang);

    byte[] exportAllRoomsExcel(Long versionId, String lang);

    byte[] exportMasterExcel(Long versionId, String lang);
}
