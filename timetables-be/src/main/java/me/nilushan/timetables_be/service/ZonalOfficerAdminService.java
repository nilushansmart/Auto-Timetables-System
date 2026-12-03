package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.zonal.CreateZonalOfficerRequest;
import me.nilushan.timetables_be.dto.zonal.UpdateOfficerAssignmentsRequest;
import me.nilushan.timetables_be.dto.zonal.ZonalOfficerResponse;

import java.util.List;

public interface ZonalOfficerAdminService {
    ZonalOfficerResponse createOfficer(CreateZonalOfficerRequest request);
    List<ZonalOfficerResponse> listOfficers();
    ZonalOfficerResponse updateAssignments(Long userId, UpdateOfficerAssignmentsRequest request);
}
