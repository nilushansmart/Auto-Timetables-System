package me.nilushan.timetables_be.solver.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Represents a TEACHING time slot in the weekly school grid.
 * teachingPeriodIndexOnDay is 0-based and contiguous across TEACHING slots on a day,
 * so non-teaching INTERVAL/ASSEMBLY periods do not create false teacher gaps.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class SolverTimeSlot {
    private Long id;
    private short dayOfWeek;
    private short periodNo;
    private boolean firstPeriodOfDay;
    private boolean lastPeriodOfDay;
    private int teachingPeriodIndexOnDay;

    /**
     * Checks whether this slot immediately follows {@code previous} on the same day
     * with no intervening INTERVAL/ASSEMBLY/OTHER period.
     */
    public boolean isConsecutiveTeachingSlotAfter(SolverTimeSlot previous) {
        return previous != null
                && this.dayOfWeek == previous.dayOfWeek
                && this.periodNo == previous.periodNo + 1
                && this.teachingPeriodIndexOnDay == previous.teachingPeriodIndexOnDay + 1;
    }

    @Override
    public String toString() {
        return "Day" + dayOfWeek + "-P" + periodNo;
    }
}
