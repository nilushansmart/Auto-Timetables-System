package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.auth.CreateSchoolUserRequest;
import me.nilushan.timetables_be.dto.auth.SchoolUserResponse;

public interface SchoolUserService {
    SchoolUserResponse createSchoolUser(CreateSchoolUserRequest request);
}
