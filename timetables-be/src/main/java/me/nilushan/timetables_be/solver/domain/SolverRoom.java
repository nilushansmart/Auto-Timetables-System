package me.nilushan.timetables_be.solver.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.nilushan.timetables_be.model.enums.RoomType;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class SolverRoom {
    private Long id;
    private String name;
    @Builder.Default
    private RoomType type = RoomType.CLASSROOM;
    private Short capacity;

    @Override
    public String toString() {
        return name != null ? name : "Room#" + id;
    }
}
