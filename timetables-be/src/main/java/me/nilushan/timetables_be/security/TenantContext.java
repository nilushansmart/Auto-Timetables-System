package me.nilushan.timetables_be.security;

public final class TenantContext {

    private static final ThreadLocal<Long> CURRENT_SCHOOL_ID = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> PLATFORM_ADMIN = new ThreadLocal<>();

    private TenantContext() {}

    public static void setSchoolId(Long schoolId) {
        CURRENT_SCHOOL_ID.set(schoolId);
    }

    public static Long getSchoolId() {
        return CURRENT_SCHOOL_ID.get();
    }

    public static void setPlatformAdmin(boolean platformAdmin) {
        if (platformAdmin) {
            PLATFORM_ADMIN.set(Boolean.TRUE);
        } else {
            PLATFORM_ADMIN.remove();
        }
    }

    public static boolean isPlatformAdmin() {
        return Boolean.TRUE.equals(PLATFORM_ADMIN.get());
    }

    public static void clear() {
        CURRENT_SCHOOL_ID.remove();
        PLATFORM_ADMIN.remove();
    }
}
