package me.nilushan.timetables_be.export;

import com.lowagie.text.pdf.PRStream;
import com.lowagie.text.pdf.PdfName;
import com.lowagie.text.pdf.PdfReader;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.RoomType;
import me.nilushan.timetables_be.model.enums.SlotType;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.io.ByteArrayInputStream;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimetableExportServiceTest {

    @Mock private SchoolRepository schoolRepository;
    @Mock private TimetableVersionRepository versionRepository;
    @Mock private TimetableEntryRepository entryRepository;
    @Mock private TermRepository termRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private TimeSlotRepository timeSlotRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonClassRepository lessonClassRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private TeacherRepository teacherRepository;
    @Mock private ClassGroupRepository classGroupRepository;
    @Mock private RoomRepository roomRepository;

    private TimetableExportServiceImpl exportService;

    @BeforeEach
    void setUp() {
        NotoPdfFontManager fontManager = new NotoPdfFontManager();
        exportService = new TimetableExportServiceImpl(
                schoolRepository, versionRepository, entryRepository, termRepository,
                academicYearRepository, timeSlotRepository, lessonRepository, lessonClassRepository,
                subjectRepository, teacherRepository, classGroupRepository, roomRepository, fontManager
        );

        TenantContext.setSchoolId(1L);

        when(schoolRepository.findById(1L)).thenReturn(Optional.of(
                School.builder().id(1L).name("Demo Central College").censusNo("CEN-01").timezone("Asia/Colombo").build()));
        when(versionRepository.findBySchoolIdAndId(1L, 10L)).thenReturn(Optional.of(
                TimetableVersion.builder().id(10L).schoolId(1L).termId(5L).name("Term 1 Draft").status(VersionStatus.PUBLISHED).build()));
        when(termRepository.findBySchoolIdAndId(1L, 5L)).thenReturn(Optional.of(
                Term.builder().id(5L).schoolId(1L).academicYearId(2L).termNo((short) 1).build()));
        when(academicYearRepository.findBySchoolIdAndId(1L, 2L)).thenReturn(Optional.of(
                AcademicYear.builder().id(2L).schoolId(1L).year((short) 2026).build()));

        when(timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(1L)).thenReturn(List.of(
                TimeSlot.builder().id(100L).schoolId(1L).dayOfWeek((short) 1).periodNo((short) 1)
                        .startTime(LocalTime.of(7, 50)).endTime(LocalTime.of(8, 30)).slotType(SlotType.TEACHING).build(),
                TimeSlot.builder().id(101L).schoolId(1L).dayOfWeek((short) 1).periodNo((short) 2)
                        .startTime(LocalTime.of(8, 30)).endTime(LocalTime.of(8, 50)).slotType(SlotType.INTERVAL).build()
        ));

        Subject math = Subject.builder()
                .id(30L).schoolId(1L).code("MATH")
                .nameEn("Mathematics")
                .nameSi("ගණිතය ශ්‍රී")
                .nameTa("கணிதம் தமிழ்")
                .build();
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(1L)).thenReturn(List.of(math));

        Teacher teacher = Teacher.builder().id(40L).schoolId(1L).fullName("Nimal Perera").shortCode("NP").build();
        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(teacher)));

        Room room = Room.builder().id(50L).schoolId(1L).name("Room 101").type(RoomType.CLASSROOM).capacity((short) 40).build();
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(1L)).thenReturn(List.of(room));

        ClassGroup cls = ClassGroup.builder().id(60L).schoolId(1L).academicYearId(2L).gradeId(1L).mediumId((short) 1).name("10-A").classTeacherId(40L).build();
        when(classGroupRepository.findBySchoolIdAndAcademicYearId(1L, 2L)).thenReturn(List.of(cls));

        Lesson lesson = Lesson.builder().id(70L).schoolId(1L).academicYearId(2L).subjectId(30L).teacherId(40L).periodsPerWeek((short) 5).build();
        when(lessonRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(lesson)));
        when(lessonClassRepository.findByIdLessonId(70L)).thenReturn(List.of(
                LessonClass.builder().id(new LessonClassId(70L, 60L)).studentCount((short) 35).build()
        ));

        when(entryRepository.findByVersionId(10L)).thenReturn(List.of(
                TimetableEntry.builder().id(80L).schoolId(1L).versionId(10L).lessonId(70L).timeSlotId(100L).roomId(50L).isPinned(false).build()
        ));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void exportClassPdf_embedsSinhalaTamilAndLatinNotoFontsInAllLanguages() throws Exception {
        for (String lang : List.of("en", "si", "ta")) {
            byte[] pdfBytes = exportService.exportClassPdf(10L, 60L, lang);
            assertThat(pdfBytes).isNotEmpty();
            assertThat(new String(pdfBytes, 0, 5)).isEqualTo("%PDF-");

            try (PdfReader reader = new PdfReader(pdfBytes)) {
                assertThat(reader.getNumberOfPages()).isEqualTo(1);
                StringBuilder embeddedFontNames = new StringBuilder();
                for (int i = 1; i <= reader.getXrefSize(); i++) {
                    var obj = reader.getPdfObject(i);
                    if (obj != null && obj.isDictionary()) {
                        var dict = (com.lowagie.text.pdf.PdfDictionary) obj;
                        if (PdfName.FONT.equals(dict.getAsName(PdfName.TYPE))) {
                            var baseFont = dict.getAsName(PdfName.BASEFONT);
                            if (baseFont != null) embeddedFontNames.append(baseFont).append(' ');
                        }
                    } else if (obj instanceof PRStream) {
                        // stream checked implicitly by valid PdfReader
                    }
                }
                String fonts = embeddedFontNames.toString();
                assertThat(fonts).contains("NotoSans");
                if ("si".equals(lang)) {
                    assertThat(fonts).contains("NotoSansSinhala");
                }
                if ("ta".equals(lang)) {
                    assertThat(fonts).contains("NotoSansTamil");
                }
            }
        }
    }

    @Test
    void exportBulkAndMasterPdfAndExcel_produceValidWorkbooksAndPdfs() throws Exception {
        byte[] classesPdf = exportService.exportAllClassesPdf(10L, "si");
        byte[] teachersPdf = exportService.exportAllTeachersPdf(10L, "ta");
        byte[] roomsPdf = exportService.exportAllRoomsPdf(10L, "en");
        byte[] masterPdf = exportService.exportMasterPdf(10L, "si");

        for (byte[] pdf : List.of(classesPdf, teachersPdf, roomsPdf, masterPdf)) {
            assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
            try (PdfReader reader = new PdfReader(pdf)) {
                assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            }
        }

        byte[] masterXlsx = exportService.exportMasterExcel(10L, "si");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(masterXlsx))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(1);
            assertThat(wb.getSheetAt(0).getRow(3).getCell(1).getStringCellValue()).contains("ගණිතය");
        }
    }
}
