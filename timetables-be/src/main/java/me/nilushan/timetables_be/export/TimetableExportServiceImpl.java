package me.nilushan.timetables_be.export;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SlotType;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TimetableExportServiceImpl implements TimetableExportService {

    private static final Color INDIGO_DARK = new Color(30, 27, 75);
    private static final Color HEADER_BG = new Color(238, 242, 255);
    private static final Color INTERVAL_BG = new Color(241, 245, 249);
    private static final Color CELL_BORDER = new Color(203, 213, 225);
    private static final Color TEXT_DARK = new Color(15, 23, 42);
    private static final Color TEXT_MUTED = new Color(71, 85, 105);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final SchoolRepository schoolRepository;
    private final TimetableVersionRepository versionRepository;
    private final TimetableEntryRepository entryRepository;
    private final TermRepository termRepository;
    private final AcademicYearRepository academicYearRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final SubjectRepository subjectRepository;
    private final TeacherRepository teacherRepository;
    private final ClassGroupRepository classGroupRepository;
    private final RoomRepository roomRepository;
    private final NotoPdfFontManager pdfFonts;

    private enum CellPerspective {
        CLASS,
        TEACHER,
        ROOM,
        MASTER
    }

    private record ExportContext(
            School school,
            TimetableVersion version,
            Term term,
            AcademicYear academicYear,
            List<TimeSlot> timeSlots,
            List<Short> days,
            List<Short> periods,
            Map<String, TimeSlot> slotByDayPeriod,
            List<TimetableEntry> entries,
            Map<Long, Lesson> lessons,
            Map<Long, Subject> subjects,
            Map<Long, Teacher> teachers,
            Map<Long, Room> rooms,
            List<ClassGroup> allClasses,
            List<Teacher> allTeachers,
            List<Room> allRooms,
            Map<Long, List<ClassGroup>> classesByLesson) {
    }

    private Long requireSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required");
        }
        return schoolId;
    }

    private ExportContext loadContext(Long versionId) {
        Long schoolId = requireSchoolId();
        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
        TimetableVersion version = versionRepository.findBySchoolIdAndId(schoolId, versionId)
                .orElseThrow(() -> new ResourceNotFoundException("TimetableVersion", versionId));
        Term term = termRepository.findBySchoolIdAndId(schoolId, version.getTermId()).orElse(null);
        AcademicYear ay = term != null
                ? academicYearRepository.findBySchoolIdAndId(schoolId, term.getAcademicYearId()).orElse(null)
                : null;

        List<TimeSlot> slots = timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId);
        List<Short> days = slots.stream().map(TimeSlot::getDayOfWeek).distinct().sorted().toList();
        if (days.isEmpty()) {
            days = List.of((short) 1, (short) 2, (short) 3, (short) 4, (short) 5);
        }
        List<Short> periods = slots.stream().map(TimeSlot::getPeriodNo).distinct().sorted().toList();
        Map<String, TimeSlot> slotByDayPeriod = slots.stream()
                .collect(Collectors.toMap(s -> s.getDayOfWeek() + "-" + s.getPeriodNo(), Function.identity(),
                        (a, b) -> a));

        List<TimetableEntry> entries = entryRepository.findByVersionId(versionId);
        Map<Long, Lesson> lessons = lessonRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent().stream()
                .collect(Collectors.toMap(Lesson::getId, Function.identity()));
        Map<Long, Subject> subjects = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId).stream()
                .collect(Collectors.toMap(Subject::getId, Function.identity()));
        List<Teacher> teacherList = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent().stream()
                .sorted(Comparator.comparing(Teacher::getFullName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        Map<Long, Teacher> teachers = teacherList.stream()
                .collect(Collectors.toMap(Teacher::getId, Function.identity()));
        List<Room> roomList = roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId).stream()
                .sorted(Comparator.comparing(Room::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        Map<Long, Room> rooms = roomList.stream().collect(Collectors.toMap(Room::getId, Function.identity()));
        List<ClassGroup> classList = (term != null
                ? classGroupRepository.findBySchoolIdAndAcademicYearId(schoolId, term.getAcademicYearId())
                : classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent())
                .stream()
                .sorted(Comparator.comparing(ClassGroup::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        Map<Long, ClassGroup> classMap = classList.stream()
                .collect(Collectors.toMap(ClassGroup::getId, Function.identity()));

        Map<Long, List<ClassGroup>> classesByLesson = new HashMap<>();
        for (Lesson lesson : lessons.values()) {
            List<ClassGroup> linked = lessonClassRepository.findByIdLessonId(lesson.getId()).stream()
                    .map(lc -> classMap.get(lc.getId().getClassGroupId()))
                    .filter(Objects::nonNull)
                    .toList();
            classesByLesson.put(lesson.getId(), linked);
        }

        return new ExportContext(
                school, version, term, ay, slots, days, periods, slotByDayPeriod,
                entries, lessons, subjects, teachers, rooms, classList, teacherList, roomList, classesByLesson);
    }

    // ====================== PDF EXPORTS ======================

    @Override
    @Transactional(readOnly = true)
    public byte[] exportClassPdf(Long versionId, Long classGroupId, String lang) {
        ExportContext ctx = loadContext(versionId);
        ClassGroup cls = ctx.allClasses().stream()
                .filter(c -> c.getId().equals(classGroupId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ClassGroup", classGroupId));
        return renderPdfPages(doc -> appendClassPage(doc, ctx, cls, LocalizationHelper.normalizeLang(lang)));
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAllClassesPdf(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderPdfPages(doc -> {
            List<ClassGroup> targets = ctx.allClasses();
            if (targets.isEmpty()) {
                addEmptyNotice(doc, ctx, LocalizationHelper.label("class_timetable", normLang), normLang);
                return;
            }
            for (int i = 0; i < targets.size(); i++) {
                if (i > 0)
                    doc.newPage();
                appendClassPage(doc, ctx, targets.get(i), normLang);
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportTeacherPdf(Long versionId, Long teacherId, String lang) {
        ExportContext ctx = loadContext(versionId);
        Teacher teacher = ctx.teachers().get(teacherId);
        if (teacher == null) {
            throw new ResourceNotFoundException("Teacher", teacherId);
        }
        return renderPdfPages(doc -> appendTeacherPage(doc, ctx, teacher, LocalizationHelper.normalizeLang(lang)));
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAllTeachersPdf(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderPdfPages(doc -> {
            List<Teacher> targets = ctx.allTeachers();
            if (targets.isEmpty()) {
                addEmptyNotice(doc, ctx, LocalizationHelper.label("teacher_timetable", normLang), normLang);
                return;
            }
            for (int i = 0; i < targets.size(); i++) {
                if (i > 0)
                    doc.newPage();
                appendTeacherPage(doc, ctx, targets.get(i), normLang);
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportRoomPdf(Long versionId, Long roomId, String lang) {
        ExportContext ctx = loadContext(versionId);
        Room room = ctx.rooms().get(roomId);
        if (room == null) {
            throw new ResourceNotFoundException("Room", roomId);
        }
        return renderPdfPages(doc -> appendRoomPage(doc, ctx, room, LocalizationHelper.normalizeLang(lang)));
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAllRoomsPdf(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderPdfPages(doc -> {
            List<Room> targets = ctx.allRooms();
            if (targets.isEmpty()) {
                addEmptyNotice(doc, ctx, LocalizationHelper.label("room_timetable", normLang), normLang);
                return;
            }
            for (int i = 0; i < targets.size(); i++) {
                if (i > 0)
                    doc.newPage();
                appendRoomPage(doc, ctx, targets.get(i), normLang);
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportMasterPdf(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderPdfPages(doc -> appendMasterPages(doc, ctx, normLang));
    }

    // ====================== EXCEL EXPORTS ======================

    @Override
    @Transactional(readOnly = true)
    public byte[] exportClassExcel(Long versionId, Long classGroupId, String lang) {
        ExportContext ctx = loadContext(versionId);
        ClassGroup cls = ctx.allClasses().stream()
                .filter(c -> c.getId().equals(classGroupId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ClassGroup", classGroupId));
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderWorkbook(wb -> {
            Set<String> used = new HashSet<>();
            Sheet sheet = wb.createSheet(sanitizeSheetName(cls.getName(), used));
            writeGridSheet(wb, sheet, ctx,
                    LocalizationHelper.label("class_timetable", normLang) + " - " + cls.getName(),
                    entriesForClass(ctx, cls.getId()), CellPerspective.CLASS, normLang);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAllClassesExcel(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderWorkbook(wb -> {
            Set<String> used = new HashSet<>();
            for (ClassGroup cls : ctx.allClasses()) {
                Sheet sheet = wb.createSheet(sanitizeSheetName(cls.getName(), used));
                writeGridSheet(wb, sheet, ctx,
                        LocalizationHelper.label("class_timetable", normLang) + " - " + cls.getName(),
                        entriesForClass(ctx, cls.getId()), CellPerspective.CLASS, normLang);
            }
            if (wb.getNumberOfSheets() == 0) {
                wb.createSheet("Classes");
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportTeacherExcel(Long versionId, Long teacherId, String lang) {
        ExportContext ctx = loadContext(versionId);
        Teacher teacher = ctx.teachers().get(teacherId);
        if (teacher == null)
            throw new ResourceNotFoundException("Teacher", teacherId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderWorkbook(wb -> {
            Set<String> used = new HashSet<>();
            Sheet sheet = wb.createSheet(sanitizeSheetName(teacher.getFullName(), used));
            writeGridSheet(wb, sheet, ctx,
                    LocalizationHelper.label("teacher_timetable", normLang) + " - " + teacher.getFullName(),
                    entriesForTeacher(ctx, teacher.getId()), CellPerspective.TEACHER, normLang);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAllTeachersExcel(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderWorkbook(wb -> {
            Set<String> used = new HashSet<>();
            for (Teacher t : ctx.allTeachers()) {
                Sheet sheet = wb.createSheet(sanitizeSheetName(t.getFullName(), used));
                writeGridSheet(wb, sheet, ctx,
                        LocalizationHelper.label("teacher_timetable", normLang) + " - " + t.getFullName(),
                        entriesForTeacher(ctx, t.getId()), CellPerspective.TEACHER, normLang);
            }
            if (wb.getNumberOfSheets() == 0) {
                wb.createSheet("Teachers");
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportRoomExcel(Long versionId, Long roomId, String lang) {
        ExportContext ctx = loadContext(versionId);
        Room room = ctx.rooms().get(roomId);
        if (room == null)
            throw new ResourceNotFoundException("Room", roomId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderWorkbook(wb -> {
            Set<String> used = new HashSet<>();
            Sheet sheet = wb.createSheet(sanitizeSheetName(room.getName(), used));
            writeGridSheet(wb, sheet, ctx,
                    LocalizationHelper.label("room_timetable", normLang) + " - " + room.getName(),
                    entriesForRoom(ctx, room.getId()), CellPerspective.ROOM, normLang);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAllRoomsExcel(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderWorkbook(wb -> {
            Set<String> used = new HashSet<>();
            for (Room r : ctx.allRooms()) {
                Sheet sheet = wb.createSheet(sanitizeSheetName(r.getName(), used));
                writeGridSheet(wb, sheet, ctx,
                        LocalizationHelper.label("room_timetable", normLang) + " - " + r.getName(),
                        entriesForRoom(ctx, r.getId()), CellPerspective.ROOM, normLang);
            }
            if (wb.getNumberOfSheets() == 0) {
                wb.createSheet("Rooms");
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportMasterExcel(Long versionId, String lang) {
        ExportContext ctx = loadContext(versionId);
        String normLang = LocalizationHelper.normalizeLang(lang);
        return renderWorkbook(wb -> {
            Set<String> used = new HashSet<>();
            for (Short day : ctx.days()) {
                String dayTitle = LocalizationHelper.dayName(day, normLang);
                Sheet sheet = wb.createSheet(sanitizeSheetName(dayTitle, used));
                writeMasterDaySheet(wb, sheet, ctx, day, dayTitle, normLang);
            }
        });
    }

    // ====================== FILTER HELPERS ======================

    private List<TimetableEntry> entriesForClass(ExportContext ctx, Long classId) {
        return ctx.entries().stream()
                .filter(e -> ctx.classesByLesson().getOrDefault(e.getLessonId(), List.of())
                        .stream().anyMatch(c -> c.getId().equals(classId)))
                .toList();
    }

    private List<TimetableEntry> entriesForTeacher(ExportContext ctx, Long teacherId) {
        return ctx.entries().stream()
                .filter(e -> {
                    Lesson l = ctx.lessons().get(e.getLessonId());
                    return l != null && teacherId.equals(l.getTeacherId());
                })
                .toList();
    }

    private List<TimetableEntry> entriesForRoom(ExportContext ctx, Long roomId) {
        return ctx.entries().stream()
                .filter(e -> roomId.equals(e.getRoomId()))
                .toList();
    }

    private String formatEntryText(ExportContext ctx, TimetableEntry entry, CellPerspective perspective, String lang) {
        Lesson lesson = ctx.lessons().get(entry.getLessonId());
        Subject sub = lesson != null ? ctx.subjects().get(lesson.getSubjectId()) : null;
        Teacher teacher = lesson != null ? ctx.teachers().get(lesson.getTeacherId()) : null;
        Room room = entry.getRoomId() != null ? ctx.rooms().get(entry.getRoomId()) : null;
        List<ClassGroup> classes = ctx.classesByLesson().getOrDefault(entry.getLessonId(), List.of());

        String subName = sub != null ? LocalizationHelper.subjectName(sub, lang) : ("Lesson #" + entry.getLessonId());
        String subCode = sub != null && sub.getCode() != null ? sub.getCode() : "";
        String subjectLine = subName.equals(subCode) || subCode.isBlank() ? subName : (subName + " (" + subCode + ")");

        List<String> lines = new ArrayList<>();
        lines.add(subjectLine);

        if (perspective != CellPerspective.TEACHER && teacher != null) {
            lines.add(teacher.getFullName());
        }
        if (perspective != CellPerspective.CLASS && !classes.isEmpty()) {
            lines.add(classes.stream().map(ClassGroup::getName).collect(Collectors.joining(", ")));
        }
        if (perspective != CellPerspective.ROOM && room != null) {
            lines.add(room.getName());
        }
        return String.join("\n", lines);
    }

    // ====================== OPENPDF HELPERS ======================

    @FunctionalInterface
    private interface PdfBuilderCallback {
        void build(Document document) throws Exception;
    }

    private byte[] renderPdfPages(PdfBuilderCallback callback) {
        pdfFonts.ensureInitialized();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 24f, 24f, 24f, 24f);
            PdfWriter.getInstance(doc, out);
            doc.open();
            callback.build(doc);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to render PDF export", ex);
        }
    }

    private void appendClassPage(Document doc, ExportContext ctx, ClassGroup cls, String lang) throws Exception {
        Teacher ct = cls.getClassTeacherId() != null ? ctx.teachers().get(cls.getClassTeacherId()) : null;
        String title = LocalizationHelper.label("class_timetable", lang) + " — " + cls.getName();
        String sub = ct != null ? LocalizationHelper.label("teacher", lang) + ": " + ct.getFullName() : "";
        appendGridPage(doc, ctx, title, sub, entriesForClass(ctx, cls.getId()), CellPerspective.CLASS, lang);
    }

    private void appendTeacherPage(Document doc, ExportContext ctx, Teacher teacher, String lang) throws Exception {
        String title = LocalizationHelper.label("teacher_timetable", lang) + " — " + teacher.getFullName();
        String sub = teacher.getShortCode() != null ? "[" + teacher.getShortCode() + "]" : "";
        appendGridPage(doc, ctx, title, sub, entriesForTeacher(ctx, teacher.getId()), CellPerspective.TEACHER, lang);
    }

    private void appendRoomPage(Document doc, ExportContext ctx, Room room, String lang) throws Exception {
        String title = LocalizationHelper.label("room_timetable", lang) + " — " + room.getName();
        String sub = room.getType() != null ? room.getType().name() + " (Cap " + room.getCapacity() + ")" : "";
        appendGridPage(doc, ctx, title, sub, entriesForRoom(ctx, room.getId()), CellPerspective.ROOM, lang);
    }

    private void addEmptyNotice(Document doc, ExportContext ctx, String heading, String lang) throws Exception {
        addPageHeader(doc, ctx, heading, "", lang);
        Paragraph p = new Paragraph(pdfFonts.buildPhrase("No entries available.", 10f, false, TEXT_MUTED));
        doc.add(p);
    }

    private void addPageHeader(Document doc, ExportContext ctx, String mainTitle, String rightSubtitle, String lang)
            throws Exception {
        Paragraph schoolLine = new Paragraph(pdfFonts.buildPhrase(ctx.school().getName(), 11f, true, INDIGO_DARK));
        schoolLine.setSpacingAfter(2f);
        doc.add(schoolLine);

        String termLabel = ctx.academicYear() != null && ctx.term() != null
                ? ctx.academicYear().getYear() + " — " + LocalizationHelper.label("term", lang) + " "
                        + ctx.term().getTermNo()
                : "";
        String versionLabel = LocalizationHelper.label("version", lang) + ": " + ctx.version().getName()
                + " (" + ctx.version().getStatus().name() + ")";

        PdfPTable headerBar = new PdfPTable(new float[] { 2.2f, 1.5f });
        headerBar.setWidthPercentage(100f);
        headerBar.setSpacingAfter(8f);

        PdfPCell leftCell = new PdfPCell(pdfFonts.buildPhrase(mainTitle, 13f, true, TEXT_DARK));
        leftCell.setBorder(PdfPCell.NO_BORDER);
        leftCell.setPadding(0f);

        String metaText = (termLabel.isBlank() ? "" : termLabel + "  |  ")
                + versionLabel
                + (rightSubtitle == null || rightSubtitle.isBlank() ? "" : "  |  " + rightSubtitle);
        PdfPCell rightCell = new PdfPCell(pdfFonts.buildPhrase(metaText, 8.5f, false, TEXT_MUTED));
        rightCell.setBorder(PdfPCell.NO_BORDER);
        rightCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rightCell.setVerticalAlignment(Element.ALIGN_BOTTOM);
        rightCell.setPadding(0f);

        headerBar.addCell(leftCell);
        headerBar.addCell(rightCell);
        doc.add(headerBar);
    }

    private void appendGridPage(
            Document doc,
            ExportContext ctx,
            String title,
            String subtitle,
            List<TimetableEntry> scopedEntries,
            CellPerspective perspective,
            String lang) throws Exception {
        addPageHeader(doc, ctx, title, subtitle, lang);

        List<Short> periods = ctx.periods();
        if (periods.isEmpty()) {
            doc.add(new Paragraph(pdfFonts.buildPhrase("No time slots configured.", 10f, false, TEXT_MUTED)));
            return;
        }

        int colCount = 1 + periods.size();
        float[] widths = new float[colCount];
        widths[0] = 1.75f;
        for (int i = 1; i < colCount; i++) {
            widths[i] = 1.55f;
        }

        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100f);
        table.setHeaderRows(1);

        // Header row
        table.addCell(styledHeaderCell(LocalizationHelper.label("day", lang), lang));
        for (Short p : periods) {
            TimeSlot sample = ctx.days().stream()
                    .map(d -> ctx.slotByDayPeriod().get(d + "-" + p))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
            String periodLabel = LocalizationHelper.label("period", lang) + " " + p;
            if (sample != null && sample.getStartTime() != null && sample.getEndTime() != null) {
                periodLabel += "\n" + sample.getStartTime().format(TIME_FMT) + "-"
                        + sample.getEndTime().format(TIME_FMT);
            }
            table.addCell(styledHeaderCell(periodLabel, lang));
        }

        Map<Long, List<TimetableEntry>> bySlot = scopedEntries.stream()
                .collect(Collectors.groupingBy(TimetableEntry::getTimeSlotId));

        for (Short day : ctx.days()) {
            PdfPCell dayCell = new PdfPCell(
                    pdfFonts.buildPhrase(LocalizationHelper.dayName(day, lang), 7.5f, true, INDIGO_DARK));
            dayCell.setBackgroundColor(new Color(248, 250, 252));
            dayCell.setBorderColor(CELL_BORDER);
            dayCell.setPadding(4.5f);
            dayCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            dayCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            table.addCell(dayCell);

            for (Short p : periods) {
                TimeSlot slot = ctx.slotByDayPeriod().get(day + "-" + p);
                if (slot == null) {
                    PdfPCell blank = new PdfPCell(new Phrase(""));
                    blank.setBorderColor(CELL_BORDER);
                    blank.setMinimumHeight(42f);
                    table.addCell(blank);
                    continue;
                }

                if (slot.getSlotType() != SlotType.TEACHING) {
                    PdfPCell breakCell = new PdfPCell(
                            pdfFonts.buildPhrase(LocalizationHelper.slotTypeLabel(slot.getSlotType(), lang), 8f, true,
                                    TEXT_MUTED));
                    breakCell.setBackgroundColor(INTERVAL_BG);
                    breakCell.setBorderColor(CELL_BORDER);
                    breakCell.setHorizontalAlignment(Element.ALIGN_CENTER);
                    breakCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                    breakCell.setMinimumHeight(42f);
                    table.addCell(breakCell);
                    continue;
                }

                List<TimetableEntry> cellEntries = bySlot.getOrDefault(slot.getId(), List.of());
                if (cellEntries.isEmpty()) {
                    PdfPCell empty = new PdfPCell(new Phrase(""));
                    empty.setBorderColor(CELL_BORDER);
                    empty.setMinimumHeight(42f);
                    table.addCell(empty);
                } else {
                    String body = cellEntries.stream()
                            .map(e -> formatEntryText(ctx, e, perspective, lang))
                            .collect(Collectors.joining("\n---\n"));
                    PdfPCell dataCell = new PdfPCell(pdfFonts.buildPhrase(body, 7.5f, false, TEXT_DARK));
                    dataCell.setBorderColor(CELL_BORDER);
                    dataCell.setPadding(4.5f);
                    dataCell.setMinimumHeight(42f);
                    dataCell.setVerticalAlignment(Element.ALIGN_TOP);
                    table.addCell(dataCell);
                }
            }
        }

        doc.add(table);
    }

    private void appendMasterPages(Document doc, ExportContext ctx, String lang) throws Exception {
        List<Short> days = ctx.days();
        List<Short> periods = ctx.periods();
        List<ClassGroup> classes = ctx.allClasses();

        if (classes.isEmpty() || periods.isEmpty()) {
            addEmptyNotice(doc, ctx, LocalizationHelper.label("master_timetable", lang), lang);
            return;
        }

        Map<Long, List<TimetableEntry>> bySlot = ctx.entries().stream()
                .collect(Collectors.groupingBy(TimetableEntry::getTimeSlotId));

        for (int di = 0; di < days.size(); di++) {
            if (di > 0)
                doc.newPage();
            Short day = days.get(di);
            String title = LocalizationHelper.label("master_timetable", lang)
                    + " — " + LocalizationHelper.dayName(day, lang);
            addPageHeader(doc, ctx, title, "", lang);

            float[] widths = new float[1 + periods.size()];
            widths[0] = 1.15f;
            for (int i = 1; i < widths.length; i++) {
                widths[i] = 1.55f;
            }

            PdfPTable table = new PdfPTable(widths);
            table.setWidthPercentage(100f);
            table.setHeaderRows(1);

            table.addCell(styledHeaderCell(LocalizationHelper.label("class", lang), lang));
            for (Short p : periods) {
                table.addCell(styledHeaderCell(LocalizationHelper.label("period", lang) + " " + p, lang));
            }

            for (ClassGroup cls : classes) {
                PdfPCell cCell = new PdfPCell(pdfFonts.buildPhrase(cls.getName(), 8f, true, INDIGO_DARK));
                cCell.setBackgroundColor(new Color(248, 250, 252));
                cCell.setBorderColor(CELL_BORDER);
                cCell.setPadding(4f);
                cCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                table.addCell(cCell);

                for (Short p : periods) {
                    TimeSlot slot = ctx.slotByDayPeriod().get(day + "-" + p);
                    if (slot == null) {
                        PdfPCell blank = new PdfPCell(new Phrase(""));
                        blank.setBorderColor(CELL_BORDER);
                        table.addCell(blank);
                        continue;
                    }
                    if (slot.getSlotType() != SlotType.TEACHING) {
                        PdfPCell brk = new PdfPCell(pdfFonts.buildPhrase(
                                LocalizationHelper.slotTypeLabel(slot.getSlotType(), lang), 7f, true, TEXT_MUTED));
                        brk.setBackgroundColor(INTERVAL_BG);
                        brk.setBorderColor(CELL_BORDER);
                        brk.setHorizontalAlignment(Element.ALIGN_CENTER);
                        brk.setVerticalAlignment(Element.ALIGN_MIDDLE);
                        table.addCell(brk);
                        continue;
                    }

                    List<TimetableEntry> matching = bySlot.getOrDefault(slot.getId(), List.of()).stream()
                            .filter(e -> ctx.classesByLesson().getOrDefault(e.getLessonId(), List.of())
                                    .stream().anyMatch(c -> c.getId().equals(cls.getId())))
                            .toList();

                    if (matching.isEmpty()) {
                        PdfPCell empty = new PdfPCell(new Phrase(""));
                        empty.setBorderColor(CELL_BORDER);
                        table.addCell(empty);
                    } else {
                        String text = matching.stream()
                                .map(e -> formatEntryText(ctx, e, CellPerspective.CLASS, lang))
                                .collect(Collectors.joining("\n---\n"));
                        PdfPCell cell = new PdfPCell(pdfFonts.buildPhrase(text, 7f, false, TEXT_DARK));
                        cell.setBorderColor(CELL_BORDER);
                        cell.setPadding(3.5f);
                        table.addCell(cell);
                    }
                }
            }

            doc.add(table);
        }
    }

    private PdfPCell styledHeaderCell(String text, String lang) {
        PdfPCell cell = new PdfPCell(pdfFonts.buildPhrase(text, 8.5f, true, INDIGO_DARK));
        cell.setBackgroundColor(HEADER_BG);
        cell.setBorderColor(CELL_BORDER);
        cell.setPadding(5.5f);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    // ====================== EXCEL HELPERS ======================

    @FunctionalInterface
    private interface WorkbookCallback {
        void build(Workbook workbook) throws Exception;
    }

    private byte[] renderWorkbook(WorkbookCallback callback) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            callback.build(wb);
            wb.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate Excel export", ex);
        }
    }

    private String sanitizeSheetName(String raw, Set<String> usedNames) {
        String cleaned = (raw == null || raw.isBlank() ? "Sheet" : raw)
                .replaceAll("[\\\\/?*\\[\\]:]", " ")
                .trim();
        if (cleaned.isEmpty())
            cleaned = "Sheet";
        if (cleaned.length() > 28)
            cleaned = cleaned.substring(0, 28).trim();

        String candidate = cleaned;
        int counter = 2;
        while (usedNames.contains(candidate.toLowerCase(Locale.ROOT))) {
            String suffix = "-" + counter++;
            int maxBase = Math.max(1, 31 - suffix.length());
            candidate = cleaned.substring(0, Math.min(cleaned.length(), maxBase)) + suffix;
        }
        usedNames.add(candidate.toLowerCase(Locale.ROOT));
        return candidate;
    }

    private void writeGridSheet(
            Workbook wb,
            Sheet sheet,
            ExportContext ctx,
            String title,
            List<TimetableEntry> scopedEntries,
            CellPerspective perspective,
            String lang) {
        List<Short> periods = ctx.periods();
        int colCount = 1 + periods.size();

        CellStyle titleStyle = createExcelStyle(wb, true, (short) 13, IndexedColors.INDIGO.getIndex(),
                IndexedColors.WHITE.getIndex(), HorizontalAlignment.LEFT);
        CellStyle headerStyle = createExcelStyle(wb, true, (short) 10, IndexedColors.GREY_25_PERCENT.getIndex(),
                IndexedColors.BLACK.getIndex(), HorizontalAlignment.CENTER);
        CellStyle dayStyle = createExcelStyle(wb, true, (short) 10, IndexedColors.GREY_25_PERCENT.getIndex(),
                IndexedColors.BLACK.getIndex(), HorizontalAlignment.CENTER);
        CellStyle breakStyle = createExcelStyle(wb, true, (short) 9, IndexedColors.LIGHT_YELLOW.getIndex(),
                IndexedColors.GREY_50_PERCENT.getIndex(), HorizontalAlignment.CENTER);
        CellStyle dataStyle = createExcelStyle(wb, false, (short) 9, IndexedColors.WHITE.getIndex(),
                IndexedColors.BLACK.getIndex(), HorizontalAlignment.LEFT);

        Row r0 = sheet.createRow(0);
        r0.setHeightInPoints(24f);
        Cell c0 = r0.createCell(0);
        c0.setCellValue(ctx.school().getName() + " — " + title);
        c0.setCellStyle(titleStyle);
        if (colCount > 1) {
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, colCount - 1));
        }

        Row headerRow = sheet.createRow(2);
        headerRow.setHeightInPoints(26f);
        Cell dayHdr = headerRow.createCell(0);
        dayHdr.setCellValue(LocalizationHelper.label("day", lang));
        dayHdr.setCellStyle(headerStyle);

        for (int pi = 0; pi < periods.size(); pi++) {
            Short p = periods.get(pi);
            TimeSlot sample = ctx.days().stream()
                    .map(d -> ctx.slotByDayPeriod().get(d + "-" + p))
                    .filter(Objects::nonNull)
                    .findFirst().orElse(null);
            String label = LocalizationHelper.label("period", lang) + " " + p;
            if (sample != null && sample.getStartTime() != null) {
                label += " (" + sample.getStartTime().format(TIME_FMT) + "-" + sample.getEndTime().format(TIME_FMT)
                        + ")";
            }
            Cell pCell = headerRow.createCell(pi + 1);
            pCell.setCellValue(label);
            pCell.setCellStyle(headerStyle);
        }

        Map<Long, List<TimetableEntry>> bySlot = scopedEntries.stream()
                .collect(Collectors.groupingBy(TimetableEntry::getTimeSlotId));

        int rowIdx = 3;
        for (Short day : ctx.days()) {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(52f);
            Cell dCell = row.createCell(0);
            dCell.setCellValue(LocalizationHelper.dayName(day, lang));
            dCell.setCellStyle(dayStyle);

            for (int pi = 0; pi < periods.size(); pi++) {
                Short p = periods.get(pi);
                TimeSlot slot = ctx.slotByDayPeriod().get(day + "-" + p);
                Cell cell = row.createCell(pi + 1);

                if (slot == null) {
                    cell.setCellStyle(dataStyle);
                    continue;
                }
                if (slot.getSlotType() != SlotType.TEACHING) {
                    cell.setCellValue(LocalizationHelper.slotTypeLabel(slot.getSlotType(), lang));
                    cell.setCellStyle(breakStyle);
                    continue;
                }

                List<TimetableEntry> entries = bySlot.getOrDefault(slot.getId(), List.of());
                if (!entries.isEmpty()) {
                    cell.setCellValue(entries.stream()
                            .map(e -> formatEntryText(ctx, e, perspective, lang))
                            .collect(Collectors.joining("\n---\n")));
                }
                cell.setCellStyle(dataStyle);
            }
        }

        sheet.setColumnWidth(0, 4200);
        for (int pi = 0; pi < periods.size(); pi++) {
            sheet.setColumnWidth(pi + 1, 6400);
        }
    }

    private void writeMasterDaySheet(Workbook wb, Sheet sheet, ExportContext ctx, Short day, String dayTitle,
            String lang) {
        List<Short> periods = ctx.periods();
        int colCount = 1 + periods.size();

        CellStyle titleStyle = createExcelStyle(wb, true, (short) 12, IndexedColors.INDIGO.getIndex(),
                IndexedColors.WHITE.getIndex(), HorizontalAlignment.LEFT);
        CellStyle headerStyle = createExcelStyle(wb, true, (short) 10, IndexedColors.GREY_25_PERCENT.getIndex(),
                IndexedColors.BLACK.getIndex(), HorizontalAlignment.CENTER);
        CellStyle breakStyle = createExcelStyle(wb, true, (short) 9, IndexedColors.LIGHT_YELLOW.getIndex(),
                IndexedColors.GREY_50_PERCENT.getIndex(), HorizontalAlignment.CENTER);
        CellStyle dataStyle = createExcelStyle(wb, false, (short) 9, IndexedColors.WHITE.getIndex(),
                IndexedColors.BLACK.getIndex(), HorizontalAlignment.LEFT);

        Row r0 = sheet.createRow(0);
        r0.setHeightInPoints(24f);
        Cell c0 = r0.createCell(0);
        c0.setCellValue(ctx.school().getName() + " — " + LocalizationHelper.label("master_timetable", lang) + " ("
                + dayTitle + ")");
        c0.setCellStyle(titleStyle);
        if (colCount > 1)
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, colCount - 1));

        Row header = sheet.createRow(2);
        header.setHeightInPoints(24f);
        Cell clsHdr = header.createCell(0);
        clsHdr.setCellValue(LocalizationHelper.label("class", lang));
        clsHdr.setCellStyle(headerStyle);
        for (int pi = 0; pi < periods.size(); pi++) {
            Cell pHdr = header.createCell(pi + 1);
            pHdr.setCellValue(LocalizationHelper.label("period", lang) + " " + periods.get(pi));
            pHdr.setCellStyle(headerStyle);
        }

        Map<Long, List<TimetableEntry>> bySlot = ctx.entries().stream()
                .collect(Collectors.groupingBy(TimetableEntry::getTimeSlotId));

        int rowIdx = 3;
        for (ClassGroup cls : ctx.allClasses()) {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(46f);
            Cell clsCell = row.createCell(0);
            clsCell.setCellValue(cls.getName());
            clsCell.setCellStyle(headerStyle);

            for (int pi = 0; pi < periods.size(); pi++) {
                TimeSlot slot = ctx.slotByDayPeriod().get(day + "-" + periods.get(pi));
                Cell cell = row.createCell(pi + 1);
                if (slot == null) {
                    cell.setCellStyle(dataStyle);
                    continue;
                }
                if (slot.getSlotType() != SlotType.TEACHING) {
                    cell.setCellValue(LocalizationHelper.slotTypeLabel(slot.getSlotType(), lang));
                    cell.setCellStyle(breakStyle);
                    continue;
                }
                List<TimetableEntry> matching = bySlot.getOrDefault(slot.getId(), List.of()).stream()
                        .filter(e -> ctx.classesByLesson().getOrDefault(e.getLessonId(), List.of())
                                .stream().anyMatch(c -> c.getId().equals(cls.getId())))
                        .toList();
                if (!matching.isEmpty()) {
                    cell.setCellValue(matching.stream()
                            .map(e -> formatEntryText(ctx, e, CellPerspective.CLASS, lang))
                            .collect(Collectors.joining("\n---\n")));
                }
                cell.setCellStyle(dataStyle);
            }
        }

        sheet.setColumnWidth(0, 3800);
        for (int pi = 0; pi < periods.size(); pi++) {
            sheet.setColumnWidth(pi + 1, 6000);
        }
    }

    private CellStyle createExcelStyle(
            Workbook wb,
            boolean bold,
            short fontSize,
            short bgColor,
            short fontColor,
            HorizontalAlignment align) {
        CellStyle style = wb.createCellStyle();
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setBold(bold);
        font.setFontHeightInPoints(fontSize);
        font.setColor(fontColor);
        style.setFont(font);
        style.setFillForegroundColor(bgColor);
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }
}
