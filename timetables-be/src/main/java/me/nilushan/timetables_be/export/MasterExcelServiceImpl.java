package me.nilushan.timetables_be.export;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.export.dto.ExcelImportResult;
import me.nilushan.timetables_be.export.dto.ExcelRowError;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.GradeLevel;
import me.nilushan.timetables_be.model.enums.GroupType;
import me.nilushan.timetables_be.model.enums.RoomType;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MasterExcelServiceImpl implements MasterExcelService {

    private static final long MAX_IMPORT_BYTES = 5L * 1024 * 1024;
    private static final DataFormatter DATA_FORMATTER = new DataFormatter();

    private final SubjectRepository subjectRepository;
    private final TeacherRepository teacherRepository;
    private final RoomRepository roomRepository;
    private final AcademicYearRepository academicYearRepository;
    private final GradeRepository gradeRepository;
    private final MediumRepository mediumRepository;
    private final ClassGroupRepository classGroupRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final LessonGroupRepository lessonGroupRepository;

    private record ParsedSubject(int rowNum, String code, String nameEn, String nameSi, String nameTa, boolean isReligion, boolean isPractical) {}
    private record ParsedTeacher(int rowNum, String staffNo, String fullName, String shortCode, String email, String phone, Short maxWeek, Short maxDay, boolean active) {}
    private record ParsedRoom(int rowNum, String name, RoomType type, Short capacity) {}
    private record ParsedClass(int rowNum, Short year, Short gradeNo, GradeLevel level, String mediumCode, String name, String classTeacherShortCode, Short studentCount) {}
    private record ParsedLesson(int rowNum, Short year, String subjectCode, String teacherShortCode, List<String> classNames, Short periodsPerWeek, Short blockSize, Short maxPerDay, RoomType requiredRoomType, String fixedRoomName, String lessonGroupName, GroupType groupType) {}

    private Long requireSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) throw new UnauthorizedException("Tenant context required");
        return schoolId;
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] downloadTemplate() {
        return buildWorkbook(false, null);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportMasterData() {
        return buildWorkbook(true, requireSchoolId());
    }

    private byte[] buildWorkbook(boolean includeLiveData, Long schoolId) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle hdrStyle = wb.createCellStyle();
            Font f = wb.createFont();
            f.setBold(true);
            f.setColor(IndexedColors.WHITE.getIndex());
            hdrStyle.setFont(f);
            hdrStyle.setFillForegroundColor(IndexedColors.INDIGO.getIndex());
            hdrStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Instructions Sheet
            Sheet info = wb.createSheet("Instructions");
            writeRow(info, 0, hdrStyle, "Sheet", "Required Columns", "Notes");
            writeRow(info, 1, null, "Subjects", "code, name_en", "Optional: name_si, name_ta, is_religion (true/false), is_practical (true/false)");
            writeRow(info, 2, null, "Teachers", "staff_no, full_name, short_code", "Optional: email, phone, max_periods_week (1-50), max_periods_day (1-12), active");
            writeRow(info, 3, null, "Rooms", "name, type, capacity", "Room types: CLASSROOM, SCIENCE_LAB, ICT_LAB, HALL, GROUND, LIBRARY, ART_ROOM, OTHER");
            writeRow(info, 4, null, "Classes", "academic_year, grade_no, grade_level, medium_code, class_name", "grade_level: PRIMARY, JUNIOR_SECONDARY, OL, AL; medium_code: SI, TA, EN");
            writeRow(info, 5, null, "Lessons", "academic_year, subject_code, teacher_short_code, class_names, periods_per_week", "Optional: block_size (1..4), max_per_day, required_room_type, fixed_room_name, lesson_group, group_type (RELIGION/BASKET/STREAM_ELECTIVE/COMBINED)");
            autoSize(info, 3);

            // Subjects
            Sheet subSheet = wb.createSheet("Subjects");
            writeRow(subSheet, 0, hdrStyle, "code", "name_en", "name_si", "name_ta", "is_religion", "is_practical");
            if (includeLiveData) {
                int r = 1;
                for (Subject s : subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId)) {
                    writeRow(subSheet, r++, null, s.getCode(), s.getNameEn(), safe(s.getNameSi()), safe(s.getNameTa()),
                            String.valueOf(Boolean.TRUE.equals(s.getIsReligion())),
                            String.valueOf(Boolean.TRUE.equals(s.getIsPractical())));
                }
            } else {
                writeRow(subSheet, 1, null, "MATH", "Mathematics", "ගණිතය", "கணிதம்", "false", "false");
            }
            autoSize(subSheet, 6);

            // Teachers
            Sheet teachSheet = wb.createSheet("Teachers");
            writeRow(teachSheet, 0, hdrStyle, "staff_no", "full_name", "short_code", "email", "phone", "max_periods_week", "max_periods_day", "active");
            if (includeLiveData) {
                int r = 1;
                for (Teacher t : teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()) {
                    writeRow(teachSheet, r++, null, safe(t.getStaffNo()), t.getFullName(), safe(t.getShortCode()),
                            safe(t.getEmail()), safe(t.getPhone()),
                            t.getMaxPeriodsWeek() != null ? String.valueOf(t.getMaxPeriodsWeek()) : "30",
                            t.getMaxPeriodsDay() != null ? String.valueOf(t.getMaxPeriodsDay()) : "6",
                            String.valueOf(Boolean.TRUE.equals(t.getActive())));
                }
            } else {
                writeRow(teachSheet, 1, null, "STF-001", "Nimal Perera", "NP", "nimal@school.lk", "0771234567", "30", "6", "true");
            }
            autoSize(teachSheet, 8);

            // Rooms
            Sheet roomSheet = wb.createSheet("Rooms");
            writeRow(roomSheet, 0, hdrStyle, "name", "type", "capacity");
            if (includeLiveData) {
                int r = 1;
                for (Room rm : roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId)) {
                    writeRow(roomSheet, r++, null, rm.getName(), rm.getType().name(),
                            rm.getCapacity() != null ? String.valueOf(rm.getCapacity()) : "40");
                }
            } else {
                writeRow(roomSheet, 1, null, "Room 101", "CLASSROOM", "40");
            }
            autoSize(roomSheet, 3);

            // Classes
            Sheet clsSheet = wb.createSheet("Classes");
            writeRow(clsSheet, 0, hdrStyle, "academic_year", "grade_no", "grade_level", "medium_code", "class_name", "class_teacher_short_code", "student_count");
            if (includeLiveData) {
                Map<Long, AcademicYear> ayMap = academicYearRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                        .stream().collect(Collectors.toMap(AcademicYear::getId, Function.identity()));
                Map<Long, Grade> gradeMap = gradeRepository.findBySchoolIdOrderByGradeNoAsc(schoolId)
                        .stream().collect(Collectors.toMap(Grade::getId, Function.identity()));
                Map<Short, Medium> medMap = mediumRepository.findAll()
                        .stream().collect(Collectors.toMap(Medium::getId, Function.identity()));
                Map<Long, Teacher> teachMap = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                        .stream().collect(Collectors.toMap(Teacher::getId, Function.identity()));

                int r = 1;
                for (ClassGroup c : classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()) {
                    AcademicYear ay = ayMap.get(c.getAcademicYearId());
                    Grade g = gradeMap.get(c.getGradeId());
                    Medium m = medMap.get(c.getMediumId());
                    Teacher ct = c.getClassTeacherId() != null ? teachMap.get(c.getClassTeacherId()) : null;
                    writeRow(clsSheet, r++, null,
                            ay != null ? String.valueOf(ay.getYear()) : "2026",
                            g != null ? String.valueOf(g.getGradeNo()) : "6",
                            g != null ? g.getLevel().name() : "JUNIOR_SECONDARY",
                            m != null ? m.getCode() : "EN",
                            c.getName(),
                            ct != null ? safe(ct.getShortCode()) : "",
                            c.getStudentCount() != null ? String.valueOf(c.getStudentCount()) : "35");
                }
            } else {
                writeRow(clsSheet, 1, null, "2026", "10", "OL", "EN", "10-A", "NP", "35");
            }
            autoSize(clsSheet, 7);

            // Lessons
            Sheet lessonSheet = wb.createSheet("Lessons");
            writeRow(lessonSheet, 0, hdrStyle, "academic_year", "subject_code", "teacher_short_code", "class_names", "periods_per_week", "block_size", "max_per_day", "required_room_type", "fixed_room_name", "lesson_group", "group_type");
            if (includeLiveData) {
                Map<Long, AcademicYear> ayMap = academicYearRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                        .stream().collect(Collectors.toMap(AcademicYear::getId, Function.identity()));
                Map<Long, Subject> subMap = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId)
                        .stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
                Map<Long, Teacher> teachMap = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                        .stream().collect(Collectors.toMap(Teacher::getId, Function.identity()));
                Map<Long, Room> roomMap = roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId)
                        .stream().collect(Collectors.toMap(Room::getId, Function.identity()));
                Map<Long, ClassGroup> clsMap = classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                        .stream().collect(Collectors.toMap(ClassGroup::getId, Function.identity()));
                Map<Long, LessonGroup> groupMap = lessonGroupRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                        .stream().collect(Collectors.toMap(LessonGroup::getId, Function.identity()));

                int r = 1;
                for (Lesson l : lessonRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()) {
                    AcademicYear ay = ayMap.get(l.getAcademicYearId());
                    Subject sub = subMap.get(l.getSubjectId());
                    Teacher t = teachMap.get(l.getTeacherId());
                    Room fixed = l.getFixedRoomId() != null ? roomMap.get(l.getFixedRoomId()) : null;
                    LessonGroup lg = l.getLessonGroupId() != null ? groupMap.get(l.getLessonGroupId()) : null;
                    String clsJoined = lessonClassRepository.findByIdLessonId(l.getId()).stream()
                            .map(lc -> clsMap.get(lc.getId().getClassGroupId()))
                            .filter(Objects::nonNull)
                            .map(ClassGroup::getName)
                            .collect(Collectors.joining(","));

                    writeRow(lessonSheet, r++, null,
                            ay != null ? String.valueOf(ay.getYear()) : "2026",
                            sub != null ? sub.getCode() : "",
                            t != null ? safe(t.getShortCode()) : "",
                            clsJoined,
                            String.valueOf(l.getPeriodsPerWeek()),
                            String.valueOf(l.getBlockSize()),
                            String.valueOf(l.getMaxPerDay()),
                            l.getRequiredRoomType() != null ? l.getRequiredRoomType().name() : "",
                            fixed != null ? fixed.getName() : "",
                            lg != null ? safe(lg.getName()) : "",
                            lg != null && lg.getType() != null ? lg.getType().name() : "");
                }
            } else {
                writeRow(lessonSheet, 1, null, "2026", "MATH", "NP", "10-A", "5", "1", "2", "", "Room 101", "", "");
            }
            autoSize(lessonSheet, 11);

            wb.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate Excel workbook", ex);
        }
    }

    @Override
    @Transactional
    public ExcelImportResult importMasterData(MultipartFile file) {
        Long schoolId = requireSchoolId();
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Uploaded Excel file is empty");
        }
        if (file.getSize() > MAX_IMPORT_BYTES) {
            throw new BadRequestException("Uploaded file exceeds 5 MB limit");
        }

        List<ExcelRowError> errors = new ArrayList<>();
        List<ParsedSubject> parsedSubjects = new ArrayList<>();
        List<ParsedTeacher> parsedTeachers = new ArrayList<>();
        List<ParsedRoom> parsedRooms = new ArrayList<>();
        List<ParsedClass> parsedClasses = new ArrayList<>();
        List<ParsedLesson> parsedLessons = new ArrayList<>();

        Map<String, Subject> existingSubjectsByCode = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId).stream()
                .collect(Collectors.toMap(s -> s.getCode().toUpperCase(Locale.ROOT), Function.identity(), (a, b) -> a));
        Map<String, Teacher> existingTeachersByCode = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent().stream()
                .filter(t -> t.getShortCode() != null && !t.getShortCode().isBlank())
                .collect(Collectors.toMap(t -> t.getShortCode().toUpperCase(Locale.ROOT), Function.identity(), (a, b) -> a));
        Map<String, Room> existingRoomsByName = roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId).stream()
                .collect(Collectors.toMap(r -> r.getName().toUpperCase(Locale.ROOT), Function.identity(), (a, b) -> a));
        Map<Long, AcademicYear> existingYearsById = academicYearRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent().stream()
                .collect(Collectors.toMap(AcademicYear::getId, Function.identity()));
        Map<String, ClassGroup> existingClassesByYearAndName = classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent().stream()
                .collect(Collectors.toMap(c -> {
                    AcademicYear ay = existingYearsById.get(c.getAcademicYearId());
                    short yr = ay != null ? ay.getYear() : 0;
                    return yr + ":" + c.getName().toUpperCase(Locale.ROOT);
                }, Function.identity(), (a, b) -> a));
        Map<String, Medium> mediumsByCode = mediumRepository.findAll().stream()
                .collect(Collectors.toMap(m -> m.getCode().toUpperCase(Locale.ROOT), Function.identity()));

        Set<String> availableSubjectCodes = new HashSet<>(existingSubjectsByCode.keySet());
        Set<String> availableTeacherCodes = new HashSet<>(existingTeachersByCode.keySet());
        Set<String> availableRoomNames = new HashSet<>(existingRoomsByName.keySet());
        Set<String> availableClassKeys = new HashSet<>(existingClassesByYearAndName.keySet());

        try (InputStream is = file.getInputStream(); Workbook wb = WorkbookFactory.create(is)) {
            if (wb.getSheet("Subjects") == null && wb.getSheet("Teachers") == null
                    && wb.getSheet("Rooms") == null && wb.getSheet("Classes") == null
                    && wb.getSheet("Lessons") == null) {
                errors.add(new ExcelRowError("Workbook", 1, "sheets", "",
                        "No recognized sheets found. Expected at least one of: Subjects, Teachers, Rooms, Classes, Lessons"));
            }

            // 1. Subjects
            Sheet subSheet = wb.getSheet("Subjects");
            if (subSheet != null) {
                Set<String> seenCodes = new HashSet<>();
                for (int r = 1; r <= subSheet.getLastRowNum(); r++) {
                    Row row = subSheet.getRow(r);
                    if (isRowBlank(row, 6)) continue;
                    int excelRow = r + 1;
                    String code = cellStr(row, 0).toUpperCase(Locale.ROOT);
                    String nameEn = cellStr(row, 1);
                    String nameSi = blankToNull(cellStr(row, 2));
                    String nameTa = blankToNull(cellStr(row, 3));
                    Boolean isReligion = parseBoolean(cellStr(row, 4), false, "Subjects", excelRow, "is_religion", errors);
                    Boolean isPractical = parseBoolean(cellStr(row, 5), false, "Subjects", excelRow, "is_practical", errors);

                    if (code.isBlank()) {
                        errors.add(new ExcelRowError("Subjects", excelRow, "code", "", "Subject code is required"));
                    } else if (!seenCodes.add(code)) {
                        errors.add(new ExcelRowError("Subjects", excelRow, "code", code, "Duplicate subject code in workbook"));
                    }
                    if (nameEn.isBlank()) {
                        errors.add(new ExcelRowError("Subjects", excelRow, "name_en", "", "English subject name is required"));
                    }
                    if (!code.isBlank() && !nameEn.isBlank()) {
                        parsedSubjects.add(new ParsedSubject(excelRow, code, nameEn, nameSi, nameTa, Boolean.TRUE.equals(isReligion), Boolean.TRUE.equals(isPractical)));
                        availableSubjectCodes.add(code);
                    }
                }
            }

            // 2. Teachers
            Sheet teachSheet = wb.getSheet("Teachers");
            if (teachSheet != null) {
                Set<String> seenShortCodes = new HashSet<>();
                Set<String> seenStaffNos = new HashSet<>();
                for (int r = 1; r <= teachSheet.getLastRowNum(); r++) {
                    Row row = teachSheet.getRow(r);
                    if (isRowBlank(row, 8)) continue;
                    int excelRow = r + 1;
                    String staffNo = cellStr(row, 0);
                    String fullName = cellStr(row, 1);
                    String shortCode = cellStr(row, 2).toUpperCase(Locale.ROOT);
                    String email = blankToNull(cellStr(row, 3));
                    String phone = blankToNull(cellStr(row, 4));
                    Short maxWeek = parseShortRange(cellStr(row, 5), (short) 30, 1, 60, "Teachers", excelRow, "max_periods_week", errors);
                    Short maxDay = parseShortRange(cellStr(row, 6), (short) 6, 1, 12, "Teachers", excelRow, "max_periods_day", errors);
                    Boolean active = parseBoolean(cellStr(row, 7), true, "Teachers", excelRow, "active", errors);

                    if (staffNo.isBlank()) {
                        errors.add(new ExcelRowError("Teachers", excelRow, "staff_no", "", "Staff number is required"));
                    } else if (!seenStaffNos.add(staffNo.toUpperCase(Locale.ROOT))) {
                        errors.add(new ExcelRowError("Teachers", excelRow, "staff_no", staffNo, "Duplicate staff number in workbook"));
                    }
                    if (fullName.isBlank()) {
                        errors.add(new ExcelRowError("Teachers", excelRow, "full_name", "", "Teacher full name is required"));
                    }
                    if (shortCode.isBlank()) {
                        errors.add(new ExcelRowError("Teachers", excelRow, "short_code", "", "Teacher short code is required"));
                    } else if (!seenShortCodes.add(shortCode)) {
                        errors.add(new ExcelRowError("Teachers", excelRow, "short_code", shortCode, "Duplicate teacher short code in workbook"));
                    }

                    if (!staffNo.isBlank() && !fullName.isBlank() && !shortCode.isBlank() && maxWeek != null && maxDay != null) {
                        parsedTeachers.add(new ParsedTeacher(excelRow, staffNo, fullName, shortCode, email, phone, maxWeek, maxDay, Boolean.TRUE.equals(active)));
                        availableTeacherCodes.add(shortCode);
                    }
                }
            }

            // 3. Rooms
            Sheet roomSheet = wb.getSheet("Rooms");
            if (roomSheet != null) {
                Set<String> seenRooms = new HashSet<>();
                for (int r = 1; r <= roomSheet.getLastRowNum(); r++) {
                    Row row = roomSheet.getRow(r);
                    if (isRowBlank(row, 3)) continue;
                    int excelRow = r + 1;
                    String name = cellStr(row, 0);
                    RoomType roomType = parseEnum(RoomType.class, cellStr(row, 1), null, "Rooms", excelRow, "type", errors);
                    Short capacity = parseShortRange(cellStr(row, 2), (short) 40, 1, 1000, "Rooms", excelRow, "capacity", errors);

                    if (name.isBlank()) {
                        errors.add(new ExcelRowError("Rooms", excelRow, "name", "", "Room name is required"));
                    } else if (!seenRooms.add(name.toUpperCase(Locale.ROOT))) {
                        errors.add(new ExcelRowError("Rooms", excelRow, "name", name, "Duplicate room name in workbook"));
                    }
                    if (roomType == null && cellStr(row, 1).isBlank()) {
                        errors.add(new ExcelRowError("Rooms", excelRow, "type", "", "Room type is required"));
                    }

                    if (!name.isBlank() && roomType != null && capacity != null) {
                        parsedRooms.add(new ParsedRoom(excelRow, name, roomType, capacity));
                        availableRoomNames.add(name.toUpperCase(Locale.ROOT));
                    }
                }
            }

            // 4. Classes
            Sheet clsSheet = wb.getSheet("Classes");
            if (clsSheet != null) {
                Set<String> seenClassKeys = new HashSet<>();
                for (int r = 1; r <= clsSheet.getLastRowNum(); r++) {
                    Row row = clsSheet.getRow(r);
                    if (isRowBlank(row, 7)) continue;
                    int excelRow = r + 1;
                    Short year = parseShortRange(cellStr(row, 0), null, 2000, 2100, "Classes", excelRow, "academic_year", errors);
                    Short gradeNo = parseShortRange(cellStr(row, 1), null, 1, 13, "Classes", excelRow, "grade_no", errors);
                    GradeLevel level = parseEnum(GradeLevel.class, cellStr(row, 2), null, "Classes", excelRow, "grade_level", errors);
                    String medCode = cellStr(row, 3).toUpperCase(Locale.ROOT);
                    String className = cellStr(row, 4);
                    String ctShort = cellStr(row, 5).toUpperCase(Locale.ROOT);
                    Short studentCount = parseShortRange(cellStr(row, 6), (short) 35, 1, 500, "Classes", excelRow, "student_count", errors);

                    if (medCode.isBlank() || !mediumsByCode.containsKey(medCode)) {
                        errors.add(new ExcelRowError("Classes", excelRow, "medium_code", medCode, "Medium code must be SI, TA, or EN"));
                    }
                    if (level == null && cellStr(row, 2).isBlank()) {
                        errors.add(new ExcelRowError("Classes", excelRow, "grade_level", "", "Grade level is required (PRIMARY, JUNIOR_SECONDARY, OL, AL)"));
                    }
                    if (className.isBlank()) {
                        errors.add(new ExcelRowError("Classes", excelRow, "class_name", "", "Class name is required"));
                    }
                    if (!ctShort.isBlank() && !availableTeacherCodes.contains(ctShort)) {
                        errors.add(new ExcelRowError("Classes", excelRow, "class_teacher_short_code", ctShort, "Teacher short code not found in Teachers sheet or school"));
                    }
                    if (year != null && !className.isBlank()) {
                        String key = year + ":" + className.toUpperCase(Locale.ROOT);
                        if (!seenClassKeys.add(key)) {
                            errors.add(new ExcelRowError("Classes", excelRow, "class_name", className, "Duplicate class name for academic year " + year));
                        }
                        availableClassKeys.add(key);
                    }

                    if (year != null && gradeNo != null && level != null && mediumsByCode.containsKey(medCode) && !className.isBlank() && studentCount != null) {
                        parsedClasses.add(new ParsedClass(excelRow, year, gradeNo, level, medCode, className, ctShort.isBlank() ? null : ctShort, studentCount));
                    }
                }
            }

            // 5. Lessons
            Sheet lessonSheet = wb.getSheet("Lessons");
            if (lessonSheet != null) {
                for (int r = 1; r <= lessonSheet.getLastRowNum(); r++) {
                    Row row = lessonSheet.getRow(r);
                    if (isRowBlank(row, 11)) continue;
                    int excelRow = r + 1;
                    Short year = parseShortRange(cellStr(row, 0), null, 2000, 2100, "Lessons", excelRow, "academic_year", errors);
                    String subCode = cellStr(row, 1).toUpperCase(Locale.ROOT);
                    String teachCode = cellStr(row, 2).toUpperCase(Locale.ROOT);
                    String classNamesRaw = cellStr(row, 3);
                    Short periods = parseShortRange(cellStr(row, 4), null, 1, 50, "Lessons", excelRow, "periods_per_week", errors);
                    Short blockSize = parseShortRange(cellStr(row, 5), (short) 1, 1, 4, "Lessons", excelRow, "block_size", errors);
                    Short maxPerDay = parseShortRange(cellStr(row, 6), (short) 2, 1, 10, "Lessons", excelRow, "max_per_day", errors);
                    String reqRoomRaw = cellStr(row, 7);
                    RoomType reqRoomType = reqRoomRaw.isBlank() ? null : parseEnum(RoomType.class, reqRoomRaw, null, "Lessons", excelRow, "required_room_type", errors);
                    String fixedRoom = blankToNull(cellStr(row, 8));
                    String lessonGroupName = blankToNull(cellStr(row, 9));
                    String groupTypeRaw = cellStr(row, 10);
                    GroupType groupType = null;
                    if (lessonGroupName != null) {
                        GroupType inferred = lessonGroupName.toUpperCase(Locale.ROOT).startsWith("REL")
                                ? GroupType.RELIGION : GroupType.BASKET;
                        groupType = groupTypeRaw.isBlank()
                                ? inferred
                                : parseEnum(GroupType.class, groupTypeRaw, inferred, "Lessons", excelRow, "group_type", errors);
                    }

                    if (subCode.isBlank() || !availableSubjectCodes.contains(subCode)) {
                        errors.add(new ExcelRowError("Lessons", excelRow, "subject_code", subCode, "Unknown subject code (not in Subjects sheet or database)"));
                    }
                    if (teachCode.isBlank() || !availableTeacherCodes.contains(teachCode)) {
                        errors.add(new ExcelRowError("Lessons", excelRow, "teacher_short_code", teachCode, "Unknown teacher short code (not in Teachers sheet or database)"));
                    }
                    List<String> clsNames = Arrays.stream(classNamesRaw.split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .toList();
                    if (clsNames.isEmpty()) {
                        errors.add(new ExcelRowError("Lessons", excelRow, "class_names", "", "At least one class name is required"));
                    } else if (year != null) {
                        for (String cn : clsNames) {
                            if (!availableClassKeys.contains(year + ":" + cn.toUpperCase(Locale.ROOT))) {
                                errors.add(new ExcelRowError("Lessons", excelRow, "class_names", cn, "Class '" + cn + "' not found for year " + year));
                            }
                        }
                    }
                    if (fixedRoom != null && !availableRoomNames.contains(fixedRoom.toUpperCase(Locale.ROOT))) {
                        errors.add(new ExcelRowError("Lessons", excelRow, "fixed_room_name", fixedRoom, "Fixed room not found in Rooms sheet or database"));
                    }

                    if (year != null && !subCode.isBlank() && !teachCode.isBlank() && !clsNames.isEmpty() && periods != null && blockSize != null && maxPerDay != null) {
                        parsedLessons.add(new ParsedLesson(excelRow, year, subCode, teachCode, clsNames, periods, blockSize, maxPerDay, reqRoomType, fixedRoom, lessonGroupName, groupType));
                    }
                }
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException("Could not parse Excel workbook: " + ex.getMessage());
        }

        // Atomic validation guarantee: nothing saved if any validation error occurred
        if (!errors.isEmpty()) {
            return new ExcelImportResult(false, 0, 0, 0, 0, 0, errors);
        }

        // Persist valid entities in dependency order
        int subCount = 0;
        for (ParsedSubject ps : parsedSubjects) {
            Subject entity = existingSubjectsByCode.get(ps.code());
            if (entity == null) {
                entity = subjectRepository.save(Subject.builder()
                        .schoolId(schoolId)
                        .code(ps.code())
                        .nameEn(ps.nameEn())
                        .nameSi(ps.nameSi())
                        .nameTa(ps.nameTa())
                        .isReligion(ps.isReligion())
                        .isPractical(ps.isPractical())
                        .build());
                existingSubjectsByCode.put(ps.code(), entity);
                subCount++;
            } else {
                entity.setNameEn(ps.nameEn());
                entity.setNameSi(ps.nameSi());
                entity.setNameTa(ps.nameTa());
                entity.setIsReligion(ps.isReligion());
                entity.setIsPractical(ps.isPractical());
                subjectRepository.save(entity);
            }
        }

        int teachCount = 0;
        for (ParsedTeacher pt : parsedTeachers) {
            Teacher entity = existingTeachersByCode.get(pt.shortCode());
            if (entity == null) {
                entity = teacherRepository.save(Teacher.builder()
                        .schoolId(schoolId)
                        .staffNo(pt.staffNo())
                        .fullName(pt.fullName())
                        .shortCode(pt.shortCode())
                        .email(pt.email())
                        .phone(pt.phone())
                        .maxPeriodsWeek(pt.maxWeek())
                        .maxPeriodsDay(pt.maxDay())
                        .active(pt.active())
                        .build());
                existingTeachersByCode.put(pt.shortCode(), entity);
                teachCount++;
            }
        }

        int roomCount = 0;
        for (ParsedRoom pr : parsedRooms) {
            String key = pr.name().toUpperCase(Locale.ROOT);
            if (!existingRoomsByName.containsKey(key)) {
                Room entity = roomRepository.save(Room.builder()
                        .schoolId(schoolId)
                        .name(pr.name())
                        .type(pr.type())
                        .capacity(pr.capacity())
                        .build());
                existingRoomsByName.put(key, entity);
                roomCount++;
            }
        }

        Map<Short, AcademicYear> ayByYear = academicYearRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent().stream()
                .collect(Collectors.toMap(AcademicYear::getYear, Function.identity(), (a, b) -> a));
        Map<Short, Grade> gradeByNo = gradeRepository.findBySchoolIdOrderByGradeNoAsc(schoolId).stream()
                .collect(Collectors.toMap(Grade::getGradeNo, Function.identity(), (a, b) -> a));

        int classCount = 0;
        for (ParsedClass pc : parsedClasses) {
            AcademicYear ay = ayByYear.computeIfAbsent(pc.year(), y ->
                    academicYearRepository.save(AcademicYear.builder().schoolId(schoolId).year(y).build()));
            Grade grade = gradeByNo.computeIfAbsent(pc.gradeNo(), g ->
                    gradeRepository.save(Grade.builder().schoolId(schoolId).gradeNo(g).level(pc.level()).build()));
            String key = pc.year() + ":" + pc.name().toUpperCase(Locale.ROOT);
            if (!existingClassesByYearAndName.containsKey(key)) {
                Teacher ct = pc.classTeacherShortCode() != null ? existingTeachersByCode.get(pc.classTeacherShortCode()) : null;
                ClassGroup cls = classGroupRepository.save(ClassGroup.builder()
                        .schoolId(schoolId)
                        .academicYearId(ay.getId())
                        .gradeId(grade.getId())
                        .mediumId(mediumsByCode.get(pc.mediumCode()).getId())
                        .name(pc.name())
                        .classTeacherId(ct != null ? ct.getId() : null)
                        .studentCount(pc.studentCount())
                        .build());
                existingClassesByYearAndName.put(key, cls);
                classCount++;
            }
        }

        Map<String, LessonGroup> groupByYearAndName = new HashMap<>();
        boolean needsGroups = parsedLessons.stream().anyMatch(pl -> pl.lessonGroupName() != null);
        if (needsGroups) {
            var groupPage = lessonGroupRepository.findBySchoolId(schoolId, Pageable.unpaged());
            if (groupPage != null) {
                groupPage.getContent().forEach(g ->
                        groupByYearAndName.putIfAbsent(g.getAcademicYearId() + ":" + g.getName().toUpperCase(Locale.ROOT), g));
            }
        }

        int lessonCount = 0;
        for (ParsedLesson pl : parsedLessons) {
            AcademicYear ay = ayByYear.computeIfAbsent(pl.year(), y ->
                    academicYearRepository.save(AcademicYear.builder().schoolId(schoolId).year(y).build()));
            Subject sub = existingSubjectsByCode.get(pl.subjectCode());
            Teacher t = existingTeachersByCode.get(pl.teacherShortCode());
            Room fixedRoom = pl.fixedRoomName() != null ? existingRoomsByName.get(pl.fixedRoomName().toUpperCase(Locale.ROOT)) : null;

            Long lessonGroupId = null;
            if (pl.lessonGroupName() != null) {
                String gKey = ay.getId() + ":" + pl.lessonGroupName().toUpperCase(Locale.ROOT);
                LessonGroup lg = groupByYearAndName.computeIfAbsent(gKey, k ->
                        lessonGroupRepository.save(LessonGroup.builder()
                                .schoolId(schoolId)
                                .academicYearId(ay.getId())
                                .name(pl.lessonGroupName())
                                .type(pl.groupType() != null ? pl.groupType() : GroupType.BASKET)
                                .build()));
                lessonGroupId = lg.getId();
            }

            Lesson savedLesson = lessonRepository.save(Lesson.builder()
                    .schoolId(schoolId)
                    .academicYearId(ay.getId())
                    .subjectId(sub.getId())
                    .teacherId(t.getId())
                    .lessonGroupId(lessonGroupId)
                    .periodsPerWeek(pl.periodsPerWeek())
                    .blockSize(pl.blockSize())
                    .maxPerDay(pl.maxPerDay())
                    .requiredRoomType(pl.requiredRoomType())
                    .fixedRoomId(fixedRoom != null ? fixedRoom.getId() : null)
                    .build());

            for (String cn : pl.classNames()) {
                ClassGroup cls = existingClassesByYearAndName.get(pl.year() + ":" + cn.toUpperCase(Locale.ROOT));
                if (cls != null) {
                    lessonClassRepository.save(LessonClass.builder()
                            .id(new LessonClassId(savedLesson.getId(), cls.getId()))
                            .studentCount(cls.getStudentCount())
                            .build());
                }
            }
            lessonCount++;
        }

        return new ExcelImportResult(true, subCount, teachCount, classCount, roomCount, lessonCount, List.of());
    }

    private static void writeRow(Sheet sheet, int rowIdx, CellStyle style, String... values) {
        Row row = sheet.createRow(rowIdx);
        for (int i = 0; i < values.length; i++) {
            Cell c = row.createCell(i);
            c.setCellValue(values[i] != null ? values[i] : "");
            if (style != null) c.setCellStyle(style);
        }
    }

    private static void autoSize(Sheet sheet, int cols) {
        for (int i = 0; i < cols; i++) {
            sheet.setColumnWidth(i, 4800);
        }
    }

    private static String cellStr(Row row, int col) {
        if (row == null) return "";
        Cell cell = row.getCell(col);
        if (cell == null) return "";
        return DATA_FORMATTER.formatCellValue(cell).trim();
    }

    private static boolean isRowBlank(Row row, int cols) {
        if (row == null) return true;
        for (int i = 0; i < cols; i++) {
            if (!cellStr(row, i).isBlank()) return false;
        }
        return true;
    }

    private static String safe(String v) {
        return v == null ? "" : v;
    }

    private static String blankToNull(String v) {
        return (v == null || v.isBlank()) ? null : v;
    }

    private static Short parseShortRange(String raw, Short defaultVal, int min, int max, String sheet, int row, String field, List<ExcelRowError> errors) {
        if (raw == null || raw.isBlank()) {
            if (defaultVal != null) return defaultVal;
            errors.add(new ExcelRowError(sheet, row, field, "", "Value is required"));
            return null;
        }
        try {
            int val = (int) Double.parseDouble(raw);
            if (val < min || val > max) {
                errors.add(new ExcelRowError(sheet, row, field, raw, "Value must be between " + min + " and " + max));
                return null;
            }
            return (short) val;
        } catch (NumberFormatException ex) {
            errors.add(new ExcelRowError(sheet, row, field, raw, "Invalid integer value"));
            return null;
        }
    }

    private static Boolean parseBoolean(String raw, boolean defaultVal, String sheet, int row, String field, List<ExcelRowError> errors) {
        if (raw == null || raw.isBlank()) return defaultVal;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(lower) || "1".equals(lower) || "yes".equals(lower)) return true;
        if ("false".equals(lower) || "0".equals(lower) || "no".equals(lower)) return false;
        errors.add(new ExcelRowError(sheet, row, field, raw, "Must be true or false"));
        return defaultVal;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, E defaultVal, String sheet, int row, String field, List<ExcelRowError> errors) {
        if (raw == null || raw.isBlank()) return defaultVal;
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            errors.add(new ExcelRowError(sheet, row, field, raw, "Allowed values: " + Arrays.toString(enumType.getEnumConstants())));
            return null;
        }
    }
}
