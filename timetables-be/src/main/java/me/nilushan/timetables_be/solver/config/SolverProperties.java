package me.nilushan.timetables_be.solver.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "app.solver")
public class SolverProperties {
    private int timeLimitSeconds = 30;
    private int maxTimeLimitSeconds = 300;
    private int unimprovedTimeLimitSeconds = 10;
    private String queueKey = "solver:jobs:queue";
    private String cancelChannel = "solver:jobs:cancel";
    private String eventChannelPrefix = "solver:job:";
    private long heartbeatTtlSeconds = 10;
    private long pollTimeoutSeconds = 2;

    public String eventChannel(Long jobId) {
        return eventChannelPrefix + jobId + ":events";
    }

    public String cancelKey(Long jobId) {
        return eventChannelPrefix + jobId + ":cancel";
    }

    public String aliveKey(Long jobId) {
        return eventChannelPrefix + jobId + ":alive";
    }
}
