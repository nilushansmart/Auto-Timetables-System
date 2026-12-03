package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.platform.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface PlatformAdminService {
    Page<PlatformSchoolResponse> listSchools(Pageable pageable);
    PlatformSchoolResponse getSchool(Long schoolId);
    CreateSchoolResponse createSchool(CreateSchoolRequest request);
    PlatformSchoolResponse updateSchool(Long schoolId, UpdateSchoolRequest request);
    PlatformSchoolResponse activateSchool(Long schoolId);
    PlatformSchoolResponse deactivateSchool(Long schoolId);
    List<SchoolTemplateResponse> listTemplates();
}
