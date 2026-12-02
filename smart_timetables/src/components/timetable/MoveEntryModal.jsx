import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import Modal from '../common/Modal';
import Select from '../common/Select';
import Button from '../common/Button';
import { getLocalizedSubjectName } from '../../i18n';

export const MoveEntryModal = ({
  isOpen,
  onClose,
  entry,
  timeSlots = [],
  rooms = [],
  onConfirmMove,
  isLoading = false,
}) => {
  const { t, i18n } = useTranslation();
  const [targetSlotId, setTargetSlotId] = useState(
    entry?.timeSlot?.id ? String(entry.timeSlot.id) : ''
  );
  const [targetRoomId, setTargetRoomId] = useState(
    entry?.room?.id ? String(entry.room.id) : ''
  );

  const slotOptions = timeSlots
    .filter((s) => s.slotType === 'TEACHING')
    .map((s) => ({
      value: String(s.id),
      label: `${t(`common.days.${s.dayOfWeek}`)} - ${t('common.period')} ${s.periodNo} (${s.startTime?.substring(0, 5)} - ${s.endTime?.substring(0, 5)})`,
    }));

  const roomOptions = [
    { value: '', label: t('timetable.targetRoom') },
    ...rooms.map((r) => ({
      value: String(r.id),
      label: `${r.name} (${r.type})`,
    })),
  ];

  const subjectDisplay = getLocalizedSubjectName(entry, i18n.language) || 'lesson';

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!targetSlotId) return;
    onConfirmMove(
      entry,
      Number(targetSlotId),
      targetRoomId ? Number(targetRoomId) : null
    );
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={t('timetable.moveModalTitle')}
      description={t('timetable.moveModalDesc', { subject: subjectDisplay })}
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <Select
          id="move-target-slot"
          label={t('timetable.targetSlot')}
          options={slotOptions}
          value={targetSlotId}
          onChange={(e) => setTargetSlotId(e.target.value)}
          required
          placeholder={t('timetable.targetSlot')}
        />

        <Select
          id="move-target-room"
          label={t('timetable.targetRoom')}
          options={roomOptions}
          value={targetRoomId}
          onChange={(e) => setTargetRoomId(e.target.value)}
          placeholder={t('timetable.targetRoom')}
        />

        <div className="flex justify-end gap-3 pt-4 border-t border-slate-100">
          <Button variant="outline" onClick={onClose} disabled={isLoading}>
            {t('common.cancel')}
          </Button>
          <Button
            type="submit"
            variant="primary"
            disabled={!targetSlotId}
            isLoading={isLoading}
          >
            {t('timetable.confirmMove')}
          </Button>
        </div>
      </form>
    </Modal>
  );
};

export default MoveEntryModal;
