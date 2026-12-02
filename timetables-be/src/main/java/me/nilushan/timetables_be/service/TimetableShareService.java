package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.timetable.PublicTimetableResponse;
import me.nilushan.timetables_be.dto.timetable.ShareLinkResponse;

public interface TimetableShareService {

    ShareLinkResponse createOrGetShareLink(Long versionId);

    ShareLinkResponse getActiveShareLink(Long versionId);

    void revokeShareLink(Long versionId);

    PublicTimetableResponse getPublicTimetable(String token);
}
