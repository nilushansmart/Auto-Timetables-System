package me.nilushan.timetables_be.export;

import me.nilushan.timetables_be.export.dto.ExcelImportResult;
import me.nilushan.timetables_be.model.entity.AcademicYear;
import me.nilushan.timetables_be.model.entity.ClassGroup;
import me.nilushan.timetables_be.model.entity.Grade;
import me.nilushan.timetables_be.model.entity.Lesson;
import me.nilushan.timetables_be.model.entity.Medium;
import me.nilushan.timetables_be.model.entity.Room;
import me.nilushan.timetables_be.model.entity.Subject;
import me.nilushan.timetables_be.model.entity.Teacher;
import me.nilushan.timetables_be.model.enums.GradeLevel;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MasterExcelServiceTest {

    @Mock private SubjectRepository subjectRepository;
    @Mock private TeacherRepository teacherRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private GradeRepository gradeRepository;
    @Mock private MediumRepository mediumRepository;
    @Mock private ClassGroupRepository classGroupRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonClassRepository lessonClassRepository;
    @Mock private LessonGroupRepository lessonGroupRepository;

    private MasterExcelServiceImpl excelService;

    @BeforeEach
    void setUp() {
        excelService = new MasterExcelServiceImpl(
                subjectRepository, teacherRepository, roomRepository,
                academicYearRepository, gradeRepository, mediumRepository,
                classGroupRepository, lessonRepository, lessonClassRepository,
                lessonGroupRepository
        );
        TenantContext.setSchoolId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void downloadTemplate_containsAllExpectedSheets() throws Exception {
        byte[] bytes = excelService.downloadTemplate();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertThat(wb.getSheet("Instructions")).isNotNull();
            assertThat(wb.getSheet("Subjects")).isNotNull();
            assertThat(wb.getSheet("Teachers")).isNotNull();
            assertThat(wb.getSheet("Rooms")).isNotNull();
            assertThat(wb.getSheet("Classes")).isNotNull();
            assertThat(wb.getSheet("Lessons")).isNotNull();
        }
    }

    @Test
    void importMasterData_withInvalidRow_savesNothingAndReportsRowErrors() throws Exception {
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(1L)).thenReturn(List.of());
        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(1L)).thenReturn(List.of());
        when(academicYearRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(classGroupRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(mediumRepository.findAll()).thenReturn(List.of(Medium.builder().id((short) 3).code("EN").name("English").build()));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sub = wb.createSheet("Subjects");
            Row h = sub.createRow(0);
            h.createCell(0).setCellValue("code");
            Row badRow = sub.createRow(1);
            badRow.createCell(0).setCellValue("SCI");
            // missing name_en!

            Sheet rooms = wb.createSheet("Rooms");
            rooms.createRow(0).createCell(0).setCellValue("name");
            Row badRoom = rooms.createRow(1);
            badRoom.createCell(0).setCellValue("Lab A");
            badRoom.createCell(1).setCellValue("INVALID_TYPE");
            badRoom.createCell(2).setCellValue("30");

            wb.write(out);
        }

        MockMultipartFile file = new MockMultipartFile(
                "file", "bad.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                out.toByteArray()
        );

        ExcelImportResult result = excelService.importMasterData(file);

        assertThat(result.valid()).isFalse();
        assertThat(result.errors()).hasSize(2);
        assertThat(result.errors().get(0).sheet()).isEqualTo("Subjects");
        assertThat(result.errors().get(0).rowNumber()).isEqualTo(2);
        assertThat(result.errors().get(1).sheet()).isEqualTo("Rooms");
        assertThat(result.errors().get(1).rowNumber()).isEqualTo(2);

        verify(subjectRepository, never()).save(any());
        verify(roomRepository, never()).save(any());
        verify(lessonRepository, never()).save(any());
    }

    @Test
    void importMasterData_validTemplate_persistsInDependencyOrder() throws Exception {
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(1L)).thenReturn(List.of());
        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(1L)).thenReturn(List.of());
        when(academicYearRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(classGroupRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(gradeRepository.findBySchoolIdOrderByGradeNoAsc(1L)).thenReturn(List.of());
        when(mediumRepository.findAll()).thenReturn(List.of(Medium.builder().id((short) 3).code("EN").name("English").build()));

        when(subjectRepository.save(any())).thenAnswer(inv -> {
            Subject s = inv.getArgument(0);
            s.setId(1L);
            return s;
        });
        when(teacherRepository.save(any())).thenAnswer(inv -> {
            Teacher t = inv.getArgument(0);
            t.setId(2L);
            return t;
        });
        when(roomRepository.save(any())).thenAnswer(inv -> {
            Room r = inv.getArgument(0);
            r.setId(3L);
            return r;
        });
        when(academicYearRepository.save(any())).thenAnswer(inv -> {
            AcademicYear ay = inv.getArgument(0);
            ay.setId(4L);
            return ay;
        });
        when(gradeRepository.save(any())).thenAnswer(inv -> {
            Grade g = inv.getArgument(0);
            g.setId(5L);
            return g;
        });
        when(classGroupRepository.save(any())).thenAnswer(inv -> {
            ClassGroup c = inv.getArgument(0);
            c.setId(6L);
            return c;
        });
        when(lessonRepository.save(any())).thenAnswer(inv -> {
            Lesson l = inv.getArgument(0);
            l.setId(7L);
            return l;
        });

        byte[] template = excelService.downloadTemplate();
        MockMultipartFile file = new MockMultipartFile(
                "file", "template.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                template
        );

        ExcelImportResult result = excelService.importMasterData(file);

        assertThat(result.valid()).isTrue();
        assertThat(result.errors()).isEmpty();
        assertThat(result.subjectsImported()).isEqualTo(1);
        assertThat(result.teachersImported()).isEqualTo(1);
        assertThat(result.roomsImported()).isEqualTo(1);
        assertThat(result.classesImported()).isEqualTo(1);
        assertThat(result.lessonsImported()).isEqualTo(1);
    }
}
