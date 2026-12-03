package me.nilushan.timetables_be.export;

import me.nilushan.timetables_be.model.entity.Subject;
import me.nilushan.timetables_be.model.enums.SlotType;

import java.util.Locale;

public final class LocalizationHelper {

    private LocalizationHelper() {}

    public static String normalizeLang(String lang) {
        if (lang == null || lang.isBlank()) {
            return "en";
        }
        String lower = lang.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("si")) return "si";
        if (lower.startsWith("ta")) return "ta";
        return "en";
    }

    public static String subjectName(Subject subject, String lang) {
        if (subject == null) return "";
        String norm = normalizeLang(lang);
        if ("si".equals(norm) && subject.getNameSi() != null && !subject.getNameSi().isBlank()) {
            return subject.getNameSi();
        }
        if ("ta".equals(norm) && subject.getNameTa() != null && !subject.getNameTa().isBlank()) {
            return subject.getNameTa();
        }
        return subject.getNameEn() != null ? subject.getNameEn() : subject.getCode();
    }

    public static String dayName(int dayOfWeek, String lang) {
        String norm = normalizeLang(lang);
        return switch (norm) {
            case "si" -> switch (dayOfWeek) {
                case 1 -> "සඳුදා";
                case 2 -> "අඟහරුවාදා";
                case 3 -> "බදාදා";
                case 4 -> "බ්‍රහස්පතින්දා";
                case 5 -> "සිකුරාදා";
                case 6 -> "සෙනසුරාදා";
                case 7 -> "ඉරිදා";
                default -> "දිනය " + dayOfWeek;
            };
            case "ta" -> switch (dayOfWeek) {
                case 1 -> "திங்கள்";
                case 2 -> "செவ்வாய்";
                case 3 -> "புதன்";
                case 4 -> "வியாழன்";
                case 5 -> "வெள்ளி";
                case 6 -> "சனி";
                case 7 -> "ஞாயிறு";
                default -> "நாள் " + dayOfWeek;
            };
            default -> switch (dayOfWeek) {
                case 1 -> "Monday";
                case 2 -> "Tuesday";
                case 3 -> "Wednesday";
                case 4 -> "Thursday";
                case 5 -> "Friday";
                case 6 -> "Saturday";
                case 7 -> "Sunday";
                default -> "Day " + dayOfWeek;
            };
        };
    }

    public static String slotTypeLabel(SlotType type, String lang) {
        if (type == null) return "";
        String norm = normalizeLang(lang);
        return switch (norm) {
            case "si" -> switch (type) {
                case INTERVAL -> "විවේකය";
                case ASSEMBLY -> "රැස්වීම";
                case TEACHING -> "ඉගැන්වීම";
                case OTHER -> "වෙනත්";
            };
            case "ta" -> switch (type) {
                case INTERVAL -> "இடைவேளை";
                case ASSEMBLY -> "கூட்டம்";
                case TEACHING -> "கற்பித்தல்";
                case OTHER -> "மற்றவை";
            };
            default -> switch (type) {
                case INTERVAL -> "Interval";
                case ASSEMBLY -> "Assembly";
                case TEACHING -> "Teaching";
                case OTHER -> "Other";
            };
        };
    }

    public static String label(String key, String lang) {
        String norm = normalizeLang(lang);
        return switch (norm) {
            case "si" -> switch (key) {
                case "class_timetable" -> "පන්ති කාලසටහන";
                case "teacher_timetable" -> "ගුරු කාලසටහන";
                case "room_timetable" -> "කාමර කාලසටහන";
                case "master_timetable" -> "පාසල් ප්‍රධාන කාලසටහන";
                case "day" -> "දිනය";
                case "period" -> "කාලච්ඡේදය";
                case "class" -> "පන්තිය";
                case "teacher" -> "ගුරුවරයා";
                case "room" -> "කාමරය";
                case "term" -> "වාරය";
                case "version" -> "අනුවාදය";
                default -> key;
            };
            case "ta" -> switch (key) {
                case "class_timetable" -> "வகுப்பு நேர அட்டவணை";
                case "teacher_timetable" -> "ஆசிரியர் நேர அட்டவணை";
                case "room_timetable" -> "அறை நேர அட்டவணை";
                case "master_timetable" -> "பள்ளி முதன்மை நேர அட்டவணை";
                case "day" -> "நாள்";
                case "period" -> "பாடவேளை";
                case "class" -> "வகுப்பு";
                case "teacher" -> "ஆசிரியர்";
                case "room" -> "அறை";
                case "term" -> "தவணை";
                case "version" -> "பதிப்பு";
                default -> key;
            };
            default -> switch (key) {
                case "class_timetable" -> "Class Timetable";
                case "teacher_timetable" -> "Teacher Timetable";
                case "room_timetable" -> "Room Timetable";
                case "master_timetable" -> "Whole-School Master Timetable";
                case "day" -> "Day";
                case "period" -> "Period";
                case "class" -> "Class";
                case "teacher" -> "Teacher";
                case "room" -> "Room";
                case "term" -> "Term";
                case "version" -> "Version";
                default -> key;
            };
        };
    }
}
