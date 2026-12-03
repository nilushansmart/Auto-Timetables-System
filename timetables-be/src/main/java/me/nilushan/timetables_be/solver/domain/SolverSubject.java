package me.nilushan.timetables_be.solver.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class SolverSubject {
    private Long id;
    private String code;
    private String nameEn;
    private boolean heavy;
    private boolean religion;
    private boolean practical;
}
