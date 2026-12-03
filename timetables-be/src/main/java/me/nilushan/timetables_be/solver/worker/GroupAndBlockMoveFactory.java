package me.nilushan.timetables_be.solver.worker;

import ai.timefold.solver.core.api.score.director.ScoreDirector;
import ai.timefold.solver.core.impl.heuristic.move.AbstractMove;
import ai.timefold.solver.core.impl.heuristic.move.Move;
import ai.timefold.solver.core.impl.heuristic.selector.move.factory.MoveListFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;
import me.nilushan.timetables_be.solver.domain.SolverTimeSlot;
import me.nilushan.timetables_be.solver.domain.TimetableSolution;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates compound Timefold moves so synchronized parallel groups (religion splits, O/L baskets)
 * and consecutive multi-period blocks (double periods) can relocate atomically in one Local Search step
 * without getting trapped in intermediate hard-constraint local minima.
 */
public class GroupAndBlockMoveFactory implements MoveListFactory<TimetableSolution> {

    @Override
    public List<? extends Move<TimetableSolution>> createMoveList(TimetableSolution solution) {
        List<LessonOccurrence> occurrences = solution.getLessonOccurrences();
        List<SolverTimeSlot> timeSlots = solution.getTimeSlots();
        if (occurrences == null || occurrences.isEmpty() || timeSlots == null || timeSlots.isEmpty()) {
            return List.of();
        }

        List<SolverTimeSlot> sortedSlots = timeSlots.stream()
                .sorted(Comparator.comparing(SolverTimeSlot::getDayOfWeek)
                        .thenComparing(SolverTimeSlot::getPeriodNo))
                .toList();

        List<Move<TimetableSolution>> moves = new ArrayList<>();

        // 1. Atomic Parallel Group slot relocations (all unpinned occurrences sharing (parallelGroupKey, timeSlot))
        Map<String, List<LessonOccurrence>> groupSlices = occurrences.stream()
                .filter(o -> !o.isPinned() && o.getParallelGroupKey() != null && o.getTimeSlot() != null)
                .collect(Collectors.groupingBy(
                        o -> o.getParallelGroupKey() + "@" + o.getTimeSlot().getId(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        for (List<LessonOccurrence> slice : groupSlices.values()) {
            if (slice.size() < 2) {
                continue;
            }
            SolverTimeSlot currentSlot = slice.get(0).getTimeSlot();
            for (SolverTimeSlot targetSlot : sortedSlots) {
                if (Objects.equals(currentSlot, targetSlot)) {
                    continue;
                }
                boolean allEligible = slice.stream()
                        .allMatch(o -> o.getEligibleTimeSlotRange().contains(targetSlot));
                if (!allEligible) {
                    continue;
                }
                List<SolverTimeSlot> targets = Collections.nCopies(slice.size(), targetSlot);
                moves.add(new MultiSlotChangeMove(slice, targets));
            }
        }

        // 2. Atomic Double/Multi-Period block relocations
        List<List<SolverTimeSlot>> consecutivePairs = new ArrayList<>();
        for (int i = 1; i < sortedSlots.size(); i++) {
            SolverTimeSlot a = sortedSlots.get(i - 1);
            SolverTimeSlot b = sortedSlots.get(i);
            if (b.isConsecutiveTeachingSlotAfter(a)) {
                consecutivePairs.add(List.of(a, b));
            }
        }

        Map<String, List<LessonOccurrence>> blockGroups = occurrences.stream()
                .filter(o -> !o.isPinned() && o.getBlockGroupKey() != null)
                .collect(Collectors.groupingBy(
                        LessonOccurrence::getBlockGroupKey,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        for (List<LessonOccurrence> block : blockGroups.values()) {
            if (block.size() != 2) {
                continue;
            }
            block.sort(Comparator.comparingInt(LessonOccurrence::getBlockInnerIndex));
            LessonOccurrence first = block.get(0);
            LessonOccurrence second = block.get(1);
            for (List<SolverTimeSlot> pair : consecutivePairs) {
                SolverTimeSlot s0 = pair.get(0);
                SolverTimeSlot s1 = pair.get(1);
                if (Objects.equals(first.getTimeSlot(), s0) && Objects.equals(second.getTimeSlot(), s1)) {
                    continue;
                }
                if (first.getEligibleTimeSlotRange().contains(s0) && second.getEligibleTimeSlotRange().contains(s1)) {
                    moves.add(new MultiSlotChangeMove(block, pair));
                }
            }
        }

        return moves;
    }

    static final class MultiSlotChangeMove extends AbstractMove<TimetableSolution> {

        private final List<LessonOccurrence> entities;
        private final List<SolverTimeSlot> toSlots;

        MultiSlotChangeMove(List<LessonOccurrence> entities, List<SolverTimeSlot> toSlots) {
            this.entities = List.copyOf(entities);
            this.toSlots = List.copyOf(toSlots);
        }

        @Override
        public boolean isMoveDoable(ScoreDirector<TimetableSolution> scoreDirector) {
            for (int i = 0; i < entities.size(); i++) {
                LessonOccurrence entity = entities.get(i);
                if (entity.isPinned()) {
                    return false;
                }
                if (!Objects.equals(entity.getTimeSlot(), toSlots.get(i))) {
                    return true;
                }
            }
            return false;
        }

        @Override
        protected void doMoveOnGenuineVariables(ScoreDirector<TimetableSolution> scoreDirector) {
            for (int i = 0; i < entities.size(); i++) {
                LessonOccurrence entity = entities.get(i);
                SolverTimeSlot target = toSlots.get(i);
                if (!Objects.equals(entity.getTimeSlot(), target)) {
                    scoreDirector.beforeVariableChanged(entity, "timeSlot");
                    entity.setTimeSlot(target);
                    scoreDirector.afterVariableChanged(entity, "timeSlot");
                }
            }
        }

        @Override
        public Move<TimetableSolution> rebase(ScoreDirector<TimetableSolution> destinationScoreDirector) {
            return new MultiSlotChangeMove(
                    rebaseList(entities, destinationScoreDirector),
                    rebaseList(toSlots, destinationScoreDirector)
            );
        }

        @Override
        public Collection<?> getPlanningEntities() {
            return entities;
        }

        @Override
        public Collection<?> getPlanningValues() {
            return toSlots;
        }

        @Override
        public String getSimpleMoveTypeDescription() {
            return "MultiSlotChangeMove(" + entities.size() + " occurrences)";
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MultiSlotChangeMove that)) return false;
            return Objects.equals(entities, that.entities) && Objects.equals(toSlots, that.toSlots);
        }

        @Override
        public int hashCode() {
            return Objects.hash(entities, toSlots);
        }
    }
}
