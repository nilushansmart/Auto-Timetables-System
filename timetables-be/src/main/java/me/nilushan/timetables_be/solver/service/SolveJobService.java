package me.nilushan.timetables_be.solver.service;

import me.nilushan.timetables_be.solver.dto.SolveJobResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface SolveJobService {

    SolveJobResponse submitJob(Long termId, Integer timeLimitSeconds);

    SolveJobResponse getJob(Long jobId);

    Page<SolveJobResponse> listJobs(Long termId, Pageable pageable);

    SolveJobResponse cancelJob(Long jobId);

    SseEmitter subscribeToJobEvents(Long jobId);
}
