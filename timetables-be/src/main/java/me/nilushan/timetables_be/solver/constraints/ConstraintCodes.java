package me.nilushan.timetables_be.solver.constraints;

import java.util.Set;

/**
 * Canonical constraint_code keys stored in the constraint_config table.
 */
public final class ConstraintCodes {

    private ConstraintCodes() {}

    // Hard constraints
    public static final String TEACHER_CONFLICT = "TEACHER_CONFLICT";
    public static final String CLASS_CONFLICT = "CLASS_CONFLICT";
    public static final String TEACHER_UNAVAILABLE = "TEACHER_UNAVAILABLE";
    public static final String TEACHER_MAX_PERIODS_DAY = "TEACHER_MAX_PERIODS_DAY";
    public static final String PARALLEL_GROUP_SYNC = "PARALLEL_GROUP_SYNC";
    public static final String DOUBLE_PERIOD = "DOUBLE_PERIOD";
    public static final String ROOM_CONFLICT = "ROOM_CONFLICT";
    public static final String ROOM_REQUIREMENT = "ROOM_REQUIREMENT";
    public static final String ROOM_CAPACITY = "ROOM_CAPACITY";

    // Soft constraints
    public static final String SUBJECT_MAX_PER_DAY = "SUBJECT_MAX_PER_DAY";
    public static final String HEAVY_SUBJECT_LAST_PERIOD = "HEAVY_SUBJECT_LAST_PERIOD";
    public static final String TEACHER_MINIMIZE_GAPS = "TEACHER_MINIMIZE_GAPS";
    public static final String TEACHER_BALANCE_LOAD = "TEACHER_BALANCE_LOAD";
    public static final String TEACHER_PREFERRED_SLOT = "TEACHER_PREFERRED_SLOT";
    public static final String CLASS_TEACHER_FIRST_PERIOD = "CLASS_TEACHER_FIRST_PERIOD";
    public static final String AVOID_SAME_SUBJECT_TWICE_DAY = "AVOID_SAME_SUBJECT_TWICE_DAY";

    public static final int DEFAULT_SUBJECT_MAX_PER_DAY_WEIGHT = 10;
    public static final int DEFAULT_HEAVY_SUBJECT_LAST_PERIOD_WEIGHT = 5;
    public static final int DEFAULT_TEACHER_MINIMIZE_GAPS_WEIGHT = 3;
    public static final int DEFAULT_TEACHER_BALANCE_LOAD_WEIGHT = 2;
    public static final int DEFAULT_TEACHER_PREFERRED_SLOT_WEIGHT = 4;
    public static final int DEFAULT_CLASS_TEACHER_FIRST_PERIOD_WEIGHT = 5;
    public static final int DEFAULT_AVOID_SAME_SUBJECT_TWICE_DAY_WEIGHT = 8;

    public static final Set<String> DEFAULT_HEAVY_SUBJECT_CODES = Set.of(
            "MATH", "MATHS", "MAT", "SCI", "SCIENCE", "PHY", "PHYSICS",
            "CHEM", "CHEMISTRY", "BIO", "BIOLOGY", "COMB", "CMATH", "ICT", "ACC", "ECON"
    );

    public static final Set<String> DEFAULT_HEAVY_SUBJECT_KEYWORDS = Set.of(
            "math", "science", "physics", "chemistry", "biology", "accounting", "economics", "ict"
    );
}
