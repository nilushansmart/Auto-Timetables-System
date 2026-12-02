import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Download, Printer } from 'lucide-react';
import Modal from '../common/Modal';
import Select from '../common/Select';
import Button from '../common/Button';
import { useToast } from '../../hooks/useToast';
import { getErrorMessage } from '../../api/client';
import exportService from '../../services/exportService';
import { normalizeLang } from '../../i18n';

export const ExportTimetableModal = ({
  isOpen,
  onClose,
  versionId,
  activeTab = 'class',
  selectedClassId,
  selectedTeacherId,
  selectedRoomId,
}) => {
  const { t, i18n } = useTranslation();
  const toast = useToast();

  const defaultScope =
    activeTab === 'teacher'
      ? selectedTeacherId
        ? 'currentTeacher'
        : 'allTeachers'
      : activeTab === 'room'
      ? selectedRoomId
        ? 'currentRoom'
        : 'allRooms'
      : selectedClassId
      ? 'currentClass'
      : 'allClasses';

  const [scope, setScope] = useState(defaultScope);
  const [format, setFormat] = useState('pdf');
  const [lang, setLang] = useState(normalizeLang(i18n.language));
  const [downloading, setDownloading] = useState(false);

  const scopeOptions = [
    { value: 'currentClass', label: t('exportModal.scopes.currentClass') },
    { value: 'allClasses', label: t('exportModal.scopes.allClasses') },
    { value: 'currentTeacher', label: t('exportModal.scopes.currentTeacher') },
    { value: 'allTeachers', label: t('exportModal.scopes.allTeachers') },
    { value: 'currentRoom', label: t('exportModal.scopes.currentRoom') },
    { value: 'allRooms', label: t('exportModal.scopes.allRooms') },
    { value: 'master', label: t('exportModal.scopes.master') },
  ];

  const formatOptions = [
    { value: 'pdf', label: t('exportModal.formats.pdf') },
    { value: 'xlsx', label: t('exportModal.formats.xlsx') },
    { value: 'print', label: t('exportModal.formats.print') },
  ];

  const langOptions = [
    { value: 'en', label: 'English (EN)' },
    { value: 'si', label: 'සිංහල (Sinhala)' },
    { value: 'ta', label: 'தமிழ் (Tamil)' },
  ];

  const resolveTargetId = () => {
    if (scope === 'currentClass') return selectedClassId;
    if (scope === 'currentTeacher') return selectedTeacherId;
    if (scope === 'currentRoom') return selectedRoomId;
    return null;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (format === 'print') {
      onClose();
      setTimeout(() => window.print(), 150);
      return;
    }

    const needsTarget =
      scope === 'currentClass' || scope === 'currentTeacher' || scope === 'currentRoom';
    const targetId = resolveTargetId();
    if (needsTarget && !targetId) {
      toast.warning(t('exportModal.missingSelection'));
      return;
    }

    setDownloading(true);
    try {
      const filename = await exportService.downloadTimetable({
        versionId,
        scope,
        targetId,
        format,
        lang,
      });
      toast.success(t('exportModal.downloadSuccess', { filename }));
      onClose();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to export timetable'));
    } finally {
      setDownloading(false);
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={t('exportModal.title')}
      description={t('exportModal.description')}
      maxWidth="max-w-lg"
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <Select
          id="export-scope-select"
          label={t('exportModal.viewScope')}
          value={scope}
          onChange={(e) => setScope(e.target.value)}
          options={scopeOptions}
          disabled={format === 'print'}
        />

        <Select
          id="export-format-select"
          label={t('exportModal.format')}
          value={format}
          onChange={(e) => setFormat(e.target.value)}
          options={formatOptions}
        />

        <Select
          id="export-lang-select"
          label={t('exportModal.languageLabel')}
          value={lang}
          onChange={(e) => setLang(e.target.value)}
          options={langOptions}
          disabled={format === 'print'}
        />

        <div className="flex justify-end gap-2.5 pt-4 border-t border-slate-100">
          <Button variant="outline" onClick={onClose} disabled={downloading}>
            {t('common.cancel')}
          </Button>
          <Button
            type="submit"
            variant="primary"
            icon={format === 'print' ? Printer : Download}
            isLoading={downloading}
          >
            {format === 'print' ? t('exportModal.printBtn') : t('exportModal.downloadBtn')}
          </Button>
        </div>
      </form>
    </Modal>
  );
};

export default ExportTimetableModal;
