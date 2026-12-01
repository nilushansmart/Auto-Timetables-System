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
    private int unimprovedTimeLimitSeconds = 10;
}
